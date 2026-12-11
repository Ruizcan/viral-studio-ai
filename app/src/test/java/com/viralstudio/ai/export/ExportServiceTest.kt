package com.viralstudio.ai.export

import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaCodecInfo
import android.media.MediaFormat
import androidx.test.core.app.ApplicationProvider
import com.viralstudio.ai.skills.SkillParams
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

/**
 * Pruebas del ciclo de vida del servicio de exportación con el framework de Android 15
 * (API 35) simulado por Robolectric. OpenGL ES y MediaCodec reales NO existen aquí: estas
 * pruebas cubren el arranque en primer plano, los caminos de error, la cancelación y la
 * selección de codificador, no la codificación de video.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExportServiceTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun reset() {
        ShadowMediaCodecList.reset()
        ExportController.acknowledge()
        ExportController.resetCancel()
    }

    @After fun cleanup() {
        ShadowMediaCodecList.reset()
    }

    private fun exportIntent(): Intent = Intent(context, ExportService::class.java)
        .putExtra(ExportService.EXTRA_SKILL, "earth-cinematic")
        .putExtra(ExportService.EXTRA_PARAMS, Json.encodeToString(SkillParams.serializer(), SkillParams(durationSeconds = 5)))
        .putExtra(ExportService.EXTRA_COUNT, 1)

    private fun awaitFinalState(timeoutMs: Long = 10_000): ExportState {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val s = ExportController.state.value
            if (s !is ExportState.Running && s !is ExportState.Idle) return s
            Thread.sleep(20)
        }
        error("La exportación no terminó: ${ExportController.state.value}")
    }

    @Test fun startsInForegroundAsMediaProcessingOnAndroid15() {
        val controller = Robolectric.buildService(ExportService::class.java, exportIntent()).create()
        controller.startCommand(0, 1)
        val shadow = shadowOf(controller.get())
        assertNotNull("Debe llamar a startForeground()", shadow.lastForegroundNotification)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, controller.get().foregroundServiceType)
        awaitFinalState()
    }

    @Test fun reportsRealFailureWhenDeviceHasNoH264Encoder() {
        val controller = Robolectric.buildService(ExportService::class.java, exportIntent()).create()
        controller.startCommand(0, 1)
        val state = awaitFinalState()
        assertTrue("Estado inesperado: $state", state is ExportState.Failed)
        assertTrue((state as ExportState.Failed).message.contains("codificador H.264"))
        assertTrue(state.completed.isEmpty())
    }

    @Test fun invalidStartStillCallsStartForegroundAndStops() {
        val controller = Robolectric.buildService(ExportService::class.java, Intent(context, ExportService::class.java)).create()
        controller.startCommand(0, 1)
        val shadow = shadowOf(controller.get())
        // Pasó por primer plano (obligatorio tras startForegroundService) y luego se retiró.
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
        assertTrue(ExportController.state.value is ExportState.Idle)
    }

    @Test fun cancelActionRequestsCancellation() {
        assertFalse(ExportController.cancelRequested)
        val controller = Robolectric.buildService(
            ExportService::class.java,
            Intent(context, ExportService::class.java).setAction(ExportService.ACTION_CANCEL),
        ).create()
        controller.startCommand(0, 1)
        assertTrue(ExportController.cancelRequested)
    }

    @Test fun foregroundTimeoutOnAndroid15CancelsAndStops() {
        val controller = Robolectric.buildService(ExportService::class.java, exportIntent()).create()
        controller.startCommand(0, 1)
        controller.get().onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        assertTrue(ExportController.cancelRequested)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        awaitFinalState()
    }

    private fun addAvcEncoder(name: String, maxW: Int, maxH: Int, hardware: Boolean) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, maxW, maxH)
        val caps = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(format)
            .setIsEncoder(true)
            .setColorFormats(intArrayOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface))
            .setProfileLevels(arrayOf(MediaCodecInfo.CodecProfileLevel().apply {
                profile = MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                level = MediaCodecInfo.CodecProfileLevel.AVCLevel42
            }))
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder()
                .setName(name)
                .setIsEncoder(true)
                .setIsHardwareAccelerated(hardware)
                .setCapabilities(caps)
                .build(),
        )
    }

    @Test fun prefersHardwareEncoderWithNativePortrait() {
        addAvcEncoder("c2.android.avc.encoder", 1920, 1920, hardware = false)
        addAvcEncoder("c2.vendor.avc.encoder", 1920, 1920, hardware = true)
        val choice = VideoExporter.findEncoder(1080, 1920, 30)
        assertEquals("c2.vendor.avc.encoder", choice.info.name)
        assertFalse(choice.rotated)
    }

    @Test fun fallsBackToLandscapePlusRotationWhenPortraitUnsupported() {
        // Codificador limitado a 1920×1088: no admite 1080×1920 pero sí 1920×1080.
        addAvcEncoder("c2.vendor.avc.encoder", 1920, 1088, hardware = true)
        val choice = VideoExporter.findEncoder(1080, 1920, 30)
        assertEquals("c2.vendor.avc.encoder", choice.info.name)
        assertTrue(choice.rotated)
    }

    @Test fun clearErrorWhenNoEncoderSupportsTheSize() {
        addAvcEncoder("c2.small.avc.encoder", 1280, 720, hardware = true)
        val e = runCatching { VideoExporter.findEncoder(1080, 1920, 30) }.exceptionOrNull()
        assertTrue(e is ExportException)
        assertTrue(e!!.message!!.contains("c2.small.avc.encoder"))
    }
}
