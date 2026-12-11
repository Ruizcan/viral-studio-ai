package com.viralstudio.ai.generator

import com.viralstudio.ai.voice.GeminiApi
import com.viralstudio.ai.voice.VoiceException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZonedDateTime

/** Catálogo de modelos, interpretación del 429, registro de uso y atribución guion/voz. */
class ModelQuotaTest {
    @get:Rule val tmp = TemporaryFolder()

    private val dayBody = """{"error":{"code":429,"message":"You exceeded your current quota. Quota exceeded for metric: generativelanguage.googleapis.com/generate_requests_per_model_per_day, limit: 100","status":"RESOURCE_EXHAUSTED",
        "details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaMetric":"generativelanguage.googleapis.com/generate_requests_per_model_per_day",
        "quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaDimensions":{"location":"global","model":"gemini-3.8-flash-tts"},"quotaValue":"100"}]},
        {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"41s"}]}}"""

    @Test fun catalogHasExactlyTheRequestedModels() {
        assertEquals(listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", AiModels.QWEN), AiModels.SCRIPT.map { it.id })
        assertEquals(listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts", AiModels.CHATTERBOX), AiModels.VOICE.map { it.id })
        assertEquals(AiModels.GEMINI_VOICE, GeminiApi.MODELS)
        // Nada próximo a retirarse se ofrece ni se usa
        assertTrue(AiModels.ALL.none { AiModels.isRetired(it.id) })
        assertTrue(GeminiText.SUGGESTED.none { AiModels.isRetired(it) })
        assertEquals("gemini-3.8-flash-tts", AiModels.migrate("gemini-2.5-flash-preview-tts", AiModels.Task.VOICE))
        assertEquals("gemini-3.8-flash-tts", AiModels.migrate("algo-raro", AiModels.Task.VOICE))
        assertNull(AiModels.migrate("gemini-3.8-flash-lite-tts", AiModels.Task.VOICE))
        assertEquals("gemini-3.5-flash-lite", AiModels.migrate("gemini-2.5-flash-lite", AiModels.Task.SCRIPT))
        assertNull(AiModels.migrate("gemini-3.8-flash", AiModels.Task.SCRIPT))
        // La lista del servicio no ofrece modelos retirados
        val listed = GeminiText.parseModels("""{"models":[{"name":"models/gemini-2.5-flash-lite","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]}]}""")
        assertEquals(listOf("gemini-3.8-flash"), listed.map { it.first })
    }

    @Test fun parsesStandardQuotaFailure() {
        val q = QuotaError.parse(429, dayBody)!!
        assertEquals(QuotaInfo.Scope.DAY, q.scope)
        assertEquals("GenerateRequestsPerDayPerProjectPerModel-FreeTier", q.quotaId)
        assertEquals(100L, q.limit)
        assertEquals("gemini-3.8-flash-tts", q.model)
        assertEquals(41.0, q.retryAfterSec!!, 0.01)

        val minute = QuotaError.parse(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"x","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
            "violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier","quotaValue":"10"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"12.5s"}]}}""")!!
        assertEquals(QuotaInfo.Scope.MINUTE, minute.scope)
        assertEquals(12.5, minute.retryAfterSec!!, 0.01)
        assertTrue(minute.transient)
        val tokens = QuotaError.parse(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"x","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
            "violations":[{"quotaId":"GenerateContentInputTokensPerModelPerMinute-FreeTier"}]}]}}""")!!
        assertEquals(QuotaInfo.Scope.TOKENS, tokens.scope)
    }

    @Test fun parsesInteractionsCodesAndPayment() {
        assertEquals(QuotaInfo.Scope.DAY, QuotaError.parse(429, """{"error":{"code":"quota_exceeded","message":"You have exceeded your daily quota"}}""")!!.scope)
        assertEquals(QuotaInfo.Scope.MINUTE, QuotaError.parse(429, """{"error":{"code":"rate_limit_exceeded","message":"slow down"}}""", "20")!!.let { assertEquals(20.0, it.retryAfterSec!!, 0.0); it.scope })
        assertEquals(QuotaInfo.Scope.UNKNOWN, QuotaError.parse(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Resource has been exhausted"}}""")!!.scope)
        val pay = QuotaError.parse(402, """{"error":{"code":"payment_required","message":"Prepay credit depleted"}}""")!!
        assertEquals(QuotaInfo.Scope.PAYMENT, pay.scope)
        assertTrue(pay.blocking)
        assertNull(pay.untilMs(0))
        assertEquals(QuotaInfo.Scope.FREE_TIER_BLOCKED, QuotaError.parse(403, """{"error":{"code":403,"status":"PERMISSION_DENIED","message":"FREE_TIER_VERIFICATION_REQUIRED"}}""")!!.scope)
        assertNull(QuotaError.parse(500, """{"error":{"code":500,"message":"internal"}}"""))
        assertNull(QuotaError.parse(400, """{"error":{"code":"invalid_request","message":"bad"}}"""))
    }

    @Test fun dailyResetIsPacificMidnightAcrossDst() {
        val pt = ZoneId.of("America/Los_Angeles")
        // 10 de diciembre 2026, 15:00 en Bogotá (UTC-5) = 12:00 del Pacífico
        val now = ZonedDateTime.of(2026, 12, 10, 15, 0, 0, 0, ZoneId.of("America/Bogota")).toInstant().toEpochMilli()
        val reset = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(QuotaError.nextPacificMidnight(now)), pt)
        assertEquals(11, reset.dayOfMonth); assertEquals(0, reset.hour)
        // en Bogotá eso son las 03:00
        assertEquals(3, ZonedDateTime.ofInstant(reset.toInstant(), ZoneId.of("America/Bogota")).hour)
        // día de cambio de horario (8 de marzo de 2026): sigue siendo la medianoche local del Pacífico
        val dst = ZonedDateTime.of(2026, 3, 8, 12, 0, 0, 0, pt).toInstant().toEpochMilli()
        val r2 = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(QuotaError.nextPacificMidnight(dst)), pt)
        assertEquals(9, r2.dayOfMonth); assertEquals(0, r2.hour)
    }

    /** El error de VOZ se identifica como voz y el de GUION como guion, con su modelo (punto 8). */
    @Test fun errorsNameTheirTaskAndModel() {
        val voice = GeminiApi.error(429, """{"error":{"code":"quota_exceeded","message":"daily quota"}}""", AiModels.Task.VOICE, "gemini-3.8-flash-tts", localTime = { "03:00" })
        assertEquals(VoiceException.Kind.QUOTA, voice.kind)
        assertTrue(voice.message!!, voice.message!!.startsWith("Voz · Gemini 3.8 Flash TTS: límite diario alcanzado"))
        // Google no dio RetryInfo: la hora es una ESTIMACIÓN y así se dice.
        assertTrue(voice.message!!, voice.message!!.contains("Estimación: disponible hacia las 03:00"))
        assertFalse(voice.message!!.contains("Guion"))
        assertTrue("mensaje corto", voice.message!!.length < 160)
        assertTrue(voice.diagnostic!!.contains("Cuerpo de la respuesta"))
        val script = GeminiApi.error(429, dayBody.replace("gemini-3.8-flash-tts", "gemini-3.8-flash"), AiModels.Task.SCRIPT, "gemini-3.8-flash", localTime = { "03:00" })
        assertTrue(script.message!!, script.message!!.startsWith("Guion · Gemini 3.8 Flash: límite diario alcanzado (100 al día)."))
        // Con RetryInfo la hora es la que indicó Google.
        assertTrue(script.message!!, script.message!!.contains("Google indica reintentar a las 03:00"))
        assertEquals(VoiceException.Kind.AUTH, GeminiApi.error(402, """{"error":{"code":"payment_required","message":"x"}}""").kind)
        assertEquals(404, GeminiApi.error(404, """{"error":{"code":404,"status":"NOT_FOUND","message":"no"}}""").http)
    }

    /** Punto 1–3: RESOURCE_EXHAUSTED sin QuotaFailure = límite DESCONOCIDO, sin hora y sin suponer un minuto. */
    @Test fun resourceExhaustedWithoutDetailsIsUnknownAndHasNoInventedTime() {
        val body = """{"error":{"code":429,"message":"Resource has been exhausted (e.g. check quota).","status":"RESOURCE_EXHAUSTED"}}"""
        val q = QuotaError.parse(429, body, headers = mapOf("Content-Type" to "application/json", "Set-Cookie" to "secreto", "X-Goog-Api-Key" to "AIzaSyABCDEFGHIJKLMNOP"))!!
        assertEquals(QuotaInfo.Scope.UNKNOWN, q.scope)
        assertEquals(QuotaInfo.ScopeSource.NONE, q.scopeSource)
        assertEquals(QuotaInfo.RetrySource.NONE, q.retrySource)
        assertNull(q.retryAfterSec)
        val r = q.recovery(1_000_000)
        assertNull("no se inventa una hora", r.atMs)
        assertFalse(r.confirmed)
        assertFalse("un límite desconocido no se trata como por minuto", q.transient)
        // Las cabeceras peligrosas no se guardan
        assertEquals(setOf("content-type"), q.headers.keys)
        val d = q.diagnostic("Guion", "gemini-3.5-flash-lite", 1_000_000) { "12:00" }
        listOf("QuotaFailure: no viene", "RetryInfo: no viene", "ErrorInfo: no viene", "límite desconocido", "RESOURCE_EXHAUSTED").forEach { assertTrue("$it en\n$d", it in d) }
        assertFalse(d.contains("AIza")); assertFalse(d.contains("secreto"))
        // El registro: estado «desconocido», no usable, sin hora; vuelve a estar disponible al día siguiente o tras probar.
        var now = ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, ZoneId.of("America/Los_Angeles")).toInstant().toEpochMilli()
        val l = UsageLedger(tmp.newFolder("u2"), { now })
        l.markQuota("gemini-3.5-flash-lite", q, "x", d)
        val st = l.status("gemini-3.5-flash-lite") { "09:00" }
        assertTrue(st is UsageLedger.Status.Unknown)
        assertFalse(st.usable)
        assertTrue(st.label, st.label.contains("Límite desconocido"))
        assertFalse(st.label.contains("minuto"))
        assertTrue(l.state("gemini-3.5-flash-lite").diagnostic.contains("RESOURCE_EXHAUSTED"))
        l.markProbe("gemini-3.5-flash-lite", true, "ok")
        assertTrue(l.status("gemini-3.5-flash-lite").usable)
        l.markQuota("gemini-3.5-flash-lite", q, "x", d)
        now = QuotaError.nextPacificMidnight(now) + 1000
        assertTrue(l.status("gemini-3.5-flash-lite").usable)
    }

    /** Punto 1: se leen TODAS las infracciones, ErrorInfo, Help y las cabeceras; Retry-After cuenta como indicación de Google. */
    @Test fun fullErrorPayloadIsParsed() {
        val body = """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded for metric x","details":[
            {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[
              {"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier","quotaDimensions":{"model":"gemini-3.5-flash-lite","location":"global"},"quotaValue":"15"},
              {"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaDimensions":{"model":"gemini-3.5-flash-lite"},"quotaValue":"1000"}]},
            {"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"RATE_LIMIT_EXCEEDED","domain":"googleapis.com","metadata":{"service":"generativelanguage.googleapis.com"}},
            {"@type":"type.googleapis.com/google.rpc.Help","links":[{"description":"Learn more","url":"https://ai.google.dev/gemini-api/docs/rate-limits"}]}]}}"""
        val q = QuotaError.parse(429, body, headers = mapOf("Retry-After" to "30", "x-ratelimit-remaining" to "0"))!!
        assertEquals(2, q.violations.size)
        assertEquals(QuotaInfo.Scope.DAY, q.scope) // la más restrictiva
        assertEquals(1000L, q.limit)
        assertEquals("RATE_LIMIT_EXCEEDED", q.errorReason)
        assertEquals("generativelanguage.googleapis.com", q.errorMetadata["service"])
        assertEquals(1, q.help.size)
        assertEquals(QuotaInfo.RetrySource.RETRY_AFTER, q.retrySource)
        assertTrue(q.recovery(0).confirmed)
        assertEquals("0", q.headers["x-ratelimit-remaining"])
        val d = q.diagnostic("Guion", "gemini-3.5-flash-lite", 0) { "00:00" }
        assertTrue(d, d.contains("2 infracción(es)") && d.contains("PerDay") && d.contains("PerMinute") && d.contains("x-ratelimit-remaining: 0"))
        // Por minuto sin RetryInfo: la hora es estimada.
        val m = QuotaError.parse(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"x","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}]}}""")!!
        assertFalse(m.recovery(0).confirmed)
        val l = UsageLedger(tmp.newFolder("u3"), { 0L })
        l.markQuota("gemini-3.8-flash", m, "m")
        val st = l.status("gemini-3.8-flash") { "00:01" }
        assertTrue(st.label, st.label.contains("estimado"))
    }

    /** Límite 0: el modelo no tiene cuota gratuita; no es un límite "gastado" ni se recupera esperando. */
    @Test fun zeroLimitMeansNoFreeQuotaNotExhausted() {
        val body = """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded","details":[
            {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[
              {"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaDimensions":{"model":"gemini-3.5-flash-lite"},"quotaValue":"0"}]},
            {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"40s"}]}}"""
        val q = QuotaError.parse(429, body)!!
        assertEquals(QuotaInfo.Scope.FREE_TIER_BLOCKED, q.scope)
        assertEquals(0L, q.limit)
        assertTrue(q.blocking)
        assertNull(q.recovery(0).atMs) // aunque Google mande RetryInfo, esperar no lo arregla
        val msg = QuotaError.describe(q, AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", 0) { "00:00" }
        assertTrue(msg, msg.contains("límite 0") && msg.contains("No es que lo hayas gastado"))
    }

    /** Punto 5: éxitos, fallos y tokens por modelo. */
    @Test fun ledgerSeparatesSuccessFailureAndTokens() {
        val l = UsageLedger(tmp.newFolder("u4"), { 0L })
        val tok = UsageLedger.tokensOf("""{"candidates":[],"usageMetadata":{"promptTokenCount":120,"candidatesTokenCount":45,"thoughtsTokenCount":30,"totalTokenCount":195}}""")!!
        assertEquals(120, tok.prompt); assertEquals(45, tok.output); assertEquals(30, tok.thought)
        assertEquals(200, UsageLedger.tokensOf("""{"usage":{"total_input_tokens":12,"total_output_tokens":200}}""")!!.output)
        assertNull(UsageLedger.tokensOf("""{"outputs":[]}"""))
        l.record(AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", "ok", 500, http = 200, tokens = tok)
        l.record(AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", "ok", 500, http = 200)
        l.record(AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", "cuota", 100, http = 429)
        l.record(AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", "omitida")
        val d = l.dayStats("gemini-3.5-flash-lite")
        assertEquals(3, d.sent); assertEquals(2, d.ok); assertEquals(1, d.failed); assertEquals(1, d.skipped)
        assertEquals(120, d.prompt); assertEquals(45, d.output); assertEquals(30, d.thought)
        val s = l.summary()
        assertTrue(s, s.contains("exitosas 2") && s.contains("fallidas 1") && s.contains("entrada 120") && s.contains("en 1 de 2 respuestas"))
    }

    @Test fun ledgerTracksModelsStagesAndVideos() {
        var now = ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, ZoneId.of("America/Los_Angeles")).toInstant().toEpochMilli()
        val l = UsageLedger(tmp.newFolder("u"), { now })
        assertTrue(l.status(AiModels.QWEN) is UsageLedger.Status.Local)
        UsageScope.with("video-1", "Guion") { l.record(AiModels.Task.SCRIPT, "gemini-3.8-flash", "ok", 900) }
        UsageScope.with("video-1", "Voz") { l.record(AiModels.Task.VOICE, "gemini-3.8-flash-tts", "ok", 4000) }
        assertEquals(1, l.today("gemini-3.8-flash-tts"))
        // 429 diario en la voz: el modelo de voz queda agotado; el de guion sigue disponible
        val q = QuotaError.parse(429, dayBody)!!
        UsageScope.with("video-2", "Voz") { l.record(AiModels.Task.VOICE, "gemini-3.8-flash-tts", "cuota", 300, q.detail()) }
        l.markQuota("gemini-3.8-flash-tts", q, "agotado")
        assertTrue(l.status("gemini-3.8-flash-tts") is UsageLedger.Status.Exhausted)
        assertTrue(l.status("gemini-3.8-flash-lite-tts").usable)
        assertTrue(l.status("gemini-3.8-flash").usable)
        // una respuesta correcta NO levanta un límite diario (puede ser otra cuota)
        l.record(AiModels.Task.VOICE, "gemini-3.8-flash-tts", "ok")
        assertFalse(l.status("gemini-3.8-flash-tts").usable)
        // pasada la medianoche del Pacífico vuelve a estar disponible y el contador del día empieza en 0
        now = QuotaError.nextPacificMidnight(now) + 1000
        assertTrue(l.status("gemini-3.8-flash-tts").usable)
        assertEquals(0, l.today("gemini-3.8-flash-tts"))
        // límite por minuto: espera corta que levanta una respuesta correcta
        l.markQuota("gemini-3.5-flash-lite", QuotaInfo(QuotaInfo.Scope.MINUTE, "rate_limit_exceeded", null, null, null, null, 30.0, ""), "minuto")
        assertTrue(l.status("gemini-3.5-flash-lite") is UsageLedger.Status.Waiting)
        l.record(AiModels.Task.SCRIPT, "gemini-3.5-flash-lite", "ok")
        assertTrue(l.status("gemini-3.5-flash-lite").usable)
        // límite anotado por el usuario
        l.setUserLimit("gemini-3.8-flash", 1)
        l.record(AiModels.Task.SCRIPT, "gemini-3.8-flash", "ok")
        assertTrue(l.status("gemini-3.8-flash") is UsageLedger.Status.Exhausted)
        l.record(AiModels.Task.SCRIPT, "gemini-3.8-flash", "omitida")
        assertEquals(1, l.today("gemini-3.8-flash")) // las omitidas no cuentan: no llegaron al servicio
        // pago o nivel gratuito bloqueado: bloqueado (no espera a ninguna hora)
        l.markQuota("gemini-3.8-flash-lite-tts", QuotaError.parse(402, """{"error":{"code":"payment_required","message":"x"}}""")!!, "pago")
        assertTrue(l.status("gemini-3.8-flash-lite-tts") is UsageLedger.Status.Blocked)
        l.clear("gemini-3.8-flash-lite-tts")
        assertTrue(l.status("gemini-3.8-flash-lite-tts").usable)

        val s = l.summary()
        assertTrue(s, s.contains("gemini-3.8-flash-tts (Voz)"))
        assertTrue(s, s.contains("etapa «Voz»") && s.contains("video-2"))
        assertTrue(s, s.contains("GenerateRequestsPerDayPerProjectPerModel-FreeTier"))
        assertNotNull(l.entries().firstOrNull { it.stage == "Guion" && it.video == "video-1" && it.model == "gemini-3.8-flash" })
    }

    @Test fun wholeNarrationRequestKeepsActingPerLine() {
        val body = GeminiApi.requestBodyMulti("gemini-3.8-flash-tts", listOf("¿Y si nunca durmieras?" to "intriga, susurrando", "Al principio, nada." to null), "Kore")
        val o = kotlinx.serialization.json.Json.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject
        val content = o["input"]!!.let { (it as kotlinx.serialization.json.JsonArray)[0] as kotlinx.serialization.json.JsonObject }["content"] as kotlinx.serialization.json.JsonArray
        assertEquals(2, content.size)
        assertTrue(content[0].toString().contains("\"style\":\"intriga, susurrando\""))
        assertFalse(content[1].toString().contains("annotations"))
        // el texto que se lee no contiene instrucciones
        assertEquals("¿Y si nunca durmieras?", (content[0] as kotlinx.serialization.json.JsonObject)["text"].toString().trim('"'))
        // respuesta con un audio por frase, o con output_audio
        val b64 = java.util.Base64.getEncoder().encodeToString(ByteArray(10))
        assertEquals(2, GeminiApi.audioBlocks("""{"steps":[{"content":[{"type":"audio","data":"$b64"},{"type":"audio","data":"$b64"}]}]}""").size)
        assertEquals(1, GeminiApi.audioBlocks("""{"output_audio":{"data":"$b64"}}""").size)
    }
}
