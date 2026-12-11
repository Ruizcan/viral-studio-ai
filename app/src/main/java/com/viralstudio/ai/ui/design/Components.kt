package com.viralstudio.ai.ui.design

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.viralstudio.ai.ui.Inter
import com.viralstudio.ai.ui.Vs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Componentes propios de viralstudio. Todo lo interactivo mide al menos 48 dp de alto (o tiene
 * esa área táctil), el texto secundario es #B3B3B3 sobre #191919/#0C0C0C (≥ 8:1) y el estado
 * nunca se comunica sólo con color: siempre va acompañado de texto.
 */

val PanelShape = RoundedCornerShape(12.dp)
val ControlShape = RoundedCornerShape(10.dp)
val ScreenPadding = 20.dp

/** Números con cifras tabulares (contadores, tiempos, medidores). */
val Tabular = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")

// ------------------------------------------------------------------ identidad

/** «viralstudio.» — identidad tipográfica (el nombre oficial sigue siendo Viral Studio AI). */
@Composable
fun Wordmark(size: Int = 22, modifier: Modifier = Modifier) {
    Text(
        "viralstudio.",
        modifier.semantics { contentDescription = "Viral Studio AI" },
        style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = size.sp, letterSpacing = (-0.045).em),
        color = Vs.Fg,
    )
}

/** Barra superior sobria: identidad o título, volver opcional y acciones a la derecha. */
@Composable
fun VsTopBar(
    title: String? = null,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack != null) 4.dp else ScreenPadding, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver", tint = Vs.Fg) }
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f)) {
            if (title == null) Wordmark()
            else Text(title, style = MaterialTheme.typography.titleLarge, color = Vs.Fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() })
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        actions()
    }
}

// ------------------------------------------------------------------ botones

enum class ButtonKind { Primary, Secondary, Ghost, Danger }

/**
 * Botón de viralstudio.: principal = blanco con texto negro; secundario = contorno #292929;
 * fantasma = sólo texto; peligro = texto rojo (acciones destructivas).
 */
@Composable
fun VsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    large: Boolean = false,
) {
    val h = if (large) 54.dp else 48.dp
    val pad = PaddingValues(horizontal = if (large) 22.dp else 16.dp)
    val content: @Composable RowScope.() -> Unit = {
        icon?.let { Icon(it, contentDescription = null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    when (kind) {
        ButtonKind.Primary -> Button(
            onClick, modifier.heightIn(min = h), enabled = enabled, shape = ControlShape, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(containerColor = Vs.Fg, contentColor = Vs.OnFg, disabledContainerColor = Vs.Line, disabledContentColor = Vs.Disabled),
            content = content,
        )
        ButtonKind.Secondary, ButtonKind.Danger -> OutlinedButton(
            onClick, modifier.heightIn(min = h), enabled = enabled, shape = ControlShape, contentPadding = pad,
            border = BorderStroke(1.dp, if (enabled) (if (kind == ButtonKind.Danger) Vs.Error.copy(alpha = 0.6f) else Vs.Line) else Vs.Line),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = if (kind == ButtonKind.Danger) Vs.Error else Vs.Fg, disabledContentColor = Vs.Disabled),
            content = content,
        )
        ButtonKind.Ghost -> TextButton(
            onClick, modifier.heightIn(min = h), enabled = enabled, shape = ControlShape, contentPadding = pad,
            colors = ButtonDefaults.textButtonColors(contentColor = Vs.Fg, disabledContentColor = Vs.Disabled),
            content = content,
        )
    }
}

/** Botón circular de transporte (reproducir, grabar, sintetizar). */
@Composable
fun TransportButton(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, size: Dp = 56.dp, primary: Boolean = true) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(if (!enabled) Vs.Line else if (primary) Vs.Fg else Color.Transparent)
            .then(if (primary) Modifier else Modifier.border(1.dp, Vs.Line, CircleShape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (!enabled) Vs.Disabled else if (primary) Vs.OnFg else Vs.Fg, modifier = Modifier.size(size * 0.42f))
    }
}

// ------------------------------------------------------------------ selección

/** Opción seleccionable compacta (seleccionada = blanca con texto negro). */
@Composable
fun VsChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 40.dp).clip(ControlShape)
            .background(if (selected) Vs.Fg else Color.Transparent)
            .border(1.dp, if (selected) Vs.Fg else Vs.Line, ControlShape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            color = when { selected -> Vs.OnFg; !enabled -> Vs.Disabled; else -> Vs.Muted })
    }
}

/** Fila horizontal desplazable de opciones. */
@Composable
fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, l) -> VsChip(l, selected == v, { onSelect(v) }, enabled) }
    }
}

/** Control segmentado (2–5 opciones del mismo peso). */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(ControlShape).background(Vs.Surface).border(1.dp, Vs.Line, ControlShape).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (v, l) ->
            val sel = v == selected
            Box(
                Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (sel) Vs.Fg else Color.Transparent)
                    .selectable(selected = sel, enabled = enabled, role = Role.Tab, onClick = { onSelect(v) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(l, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = when { sel -> Vs.OnFg; !enabled -> Vs.Disabled; else -> Vs.Muted }, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }
    }
}

/** Selector numérico − n + (más preciso que un deslizador para cantidades pequeñas). */
@Composable
fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit, enabled: Boolean = true, unit: String = "") {
    Row(Modifier.clip(ControlShape).border(1.dp, Vs.Line, ControlShape), verticalAlignment = Alignment.CenterVertically) {
        StepKey("−", "Menos", enabled && value > range.first) { onChange(value - 1) }
        Text("$value$unit", style = Tabular.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = Vs.Fg,
            modifier = Modifier.width(56.dp).padding(horizontal = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepKey("+", "Más", enabled && value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepKey(s: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center) {
        Text(s, style = MaterialTheme.typography.titleLarge, color = if (enabled) Vs.Fg else Vs.Disabled)
    }
}

// ------------------------------------------------------------------ estructura

/** Superficie plana #191919 con borde fino: el único «contenedor» de la app (sin sombras). */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 16.dp, spacing: Dp = 12.dp, border: Color = Vs.Line, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(PanelShape).background(Vs.Surface).border(1.dp, border, PanelShape).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing), content = content,
    )
}

/** Encabezado de sección: rótulo pequeño en mayúsculas, sin tarjeta. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Vs.Muted, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Vs.Line))

/** Fila de lista: icono lineal, título, subtítulo y acción o chevrón. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    titleColor: Color = Vs.Fg,
    status: Pair<String, Tone>? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = Vs.Muted, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            status?.let { (t, tone) -> StatusLine(t, tone, Modifier.padding(top = 2.dp)) }
        }
        if (trailing != null) trailing()
        else if (onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Vs.Muted)
    }
}

/** Interruptor con texto: toda la fila es el área táctil. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = if (enabled) Vs.Fg else Vs.Disabled)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
        }
        Switch(checked, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(
            checkedThumbColor = Vs.OnFg, checkedTrackColor = Vs.Fg, checkedBorderColor = Vs.Fg,
            uncheckedThumbColor = Vs.Muted, uncheckedTrackColor = Vs.Bg, uncheckedBorderColor = Vs.Line,
            disabledCheckedTrackColor = Vs.Line, disabledUncheckedBorderColor = Vs.Line,
        ))
    }
}

/** Parámetro con valor legible y deslizador fino (estilo consola de audio). */
@Composable
fun ParamSlider(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    steps: Int = 0,
    hint: String? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = if (enabled) Vs.Fg else Vs.Disabled, modifier = Modifier.weight(1f))
            Text(valueText, style = Tabular.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = Vs.Muted)
        }
        Slider(value, onChange, valueRange = range, steps = steps, enabled = enabled, modifier = Modifier.heightIn(min = 44.dp),
            colors = SliderDefaults.colors(thumbColor = Vs.Fg, activeTrackColor = Vs.Fg, inactiveTrackColor = Vs.Line,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                disabledThumbColor = Vs.Disabled, disabledActiveTrackColor = Vs.Disabled, disabledInactiveTrackColor = Vs.Line))
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
    }
}

/** Campo de texto con contorno fino; el foco se marca en blanco. */
@Composable
fun VsField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    readOnly: Boolean = false,
    visual: VisualTransformation = VisualTransformation.None,
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), enabled = enabled, readOnly = readOnly, singleLine = singleLine, minLines = minLines,
        label = { Text(label) }, placeholder = placeholder?.let { { Text(it, color = Vs.Disabled) } },
        visualTransformation = visual, keyboardOptions = keyboard, trailingIcon = trailing, shape = ControlShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Vs.Fg, unfocusedBorderColor = Vs.Line, disabledBorderColor = Vs.Line,
            focusedLabelColor = Vs.Fg, unfocusedLabelColor = Vs.Muted, cursorColor = Vs.Fg,
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        ),
    )
}

// ------------------------------------------------------------------ estados

enum class Tone { Ok, Warn, Error, Neutral }

fun toneColor(t: Tone) = when (t) { Tone.Ok -> Vs.Success; Tone.Warn -> Vs.Warning; Tone.Error -> Vs.Error; Tone.Neutral -> Vs.Muted }

/** Estado funcional: punto de color + texto (el texto siempre explica el estado). */
@Composable
fun StatusLine(text: String, tone: Tone, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(toneColor(tone)))
        Spacer(Modifier.width(10.dp))
        Text(text, style = style, color = if (tone == Tone.Error) Vs.Error else if (tone == Tone.Neutral) Vs.Muted else Vs.Fg)
    }
}

/** Aviso destacado: panel con una barra lateral del color del estado. */
@Composable
fun Notice(title: String, tone: Tone, modifier: Modifier = Modifier, body: String? = null, content: @Composable ColumnScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().clip(PanelShape).background(if (tone == Tone.Error) Vs.ErrorSurface else Vs.Surface).border(1.dp, Vs.Line, PanelShape)) {
        Box(Modifier.width(3.dp).heightIn(min = 56.dp).background(toneColor(tone)).align(Alignment.CenterVertically))
        Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Vs.Fg)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            content()
        }
    }
}

/** Barra de progreso fina. null = indeterminada. */
@Composable
fun ThinProgress(progress: Float?, modifier: Modifier = Modifier) {
    if (progress == null) LinearProgressIndicator(modifier.fillMaxWidth().height(3.dp), color = Vs.Fg, trackColor = Vs.Line, strokeCap = StrokeCap.Butt)
    else LinearProgressIndicator({ progress.coerceIn(0f, 1f) }, modifier.fillMaxWidth().height(3.dp), color = Vs.Fg, trackColor = Vs.Line,
        strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {})
}

/** Clave–valor para fichas técnicas. */
@Composable
fun KeyValue(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = Vs.Muted, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = Vs.Fg, modifier = Modifier.weight(0.58f))
    }
}

/** Bloque plegable («Más opciones», «Diagnóstico»…). */
@Composable
fun Expandable(title: String, modifier: Modifier = Modifier, subtitle: String? = null, initiallyOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    val rot by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Vs.Fg)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            }
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = if (open) "Plegar" else "Desplegar", tint = Vs.Muted, modifier = Modifier.rotate(rot))
        }
        AnimatedVisibility(open) { Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 8.dp), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Vs.Fg)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Vs.Muted)
        action?.let { Spacer(Modifier.height(8.dp)); it() }
    }
}

// ------------------------------------------------------------------ miniaturas reales

private object ThumbCache {
    val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
}

/**
 * Miniatura vertical 9:16 leída del propio MP4 (MediaStore). Aporta el color a la interfaz.
 * Mientras carga se ve un fondo #191919; nunca una imagen inventada.
 */
@Composable
fun VideoThumb(uri: Uri, modifier: Modifier = Modifier, corner: Dp = 10.dp, overlay: @Composable BoxScope.() -> Unit = {}) {
    val context = LocalContext.current
    val key = uri.toString()
    var bmp by remember(key) { mutableStateOf(ThumbCache.cache.get(key)) }
    LaunchedEffect(key) {
        if (bmp == null) bmp = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(360, 640), null) }.getOrNull()?.also { ThumbCache.cache.put(key, it) }
        }
    }
    Box(modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(corner)).background(Vs.Surface)) {
        bmp?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        overlay()
    }
}

/** Etiqueta pequeña sobre una miniatura (duración). */
@Composable
fun BoxScope.ThumbBadge(text: String, alignment: Alignment = Alignment.BottomEnd) {
    Text(text, style = Tabular.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = Vs.Fg,
        modifier = Modifier.align(alignment).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xB30C0C0C)).padding(horizontal = 5.dp, vertical = 2.dp))
}

fun duration(ms: Long): String { val s = (ms + 500) / 1000; return "%d:%02d".format(s / 60, s % 60) }
