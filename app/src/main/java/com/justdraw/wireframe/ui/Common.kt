package com.justdraw.wireframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.model.Palette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlinx.coroutines.launch

fun fmtNumber(v: Float): String {
    val r = round(v)
    return if (abs(v - r) < 0.05f) r.toInt().toString() else String.format(Locale.US, "%.1f", v)
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String = "Готово",
    dismissLabel: String = "Отмена",
    singleLine: Boolean = true,
    onValueChange: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    onValueChange?.invoke(it)
                },
                label = { Text(label) },
                singleLine = singleLine,
                minLines = if (singleLine) 1 else 2,
                maxLines = if (singleLine) 1 else 5,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = "Удалить",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/**
 * Числовое поле: значение применяется сразу по мере ввода (а не только при потере фокуса),
 * поэтому введённые координаты и размеры никогда не теряются.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NumField(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    min: Float = -20000f,
    max: Float = 20000f,
    onFinish: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(fmtNumber(value)) }
    val focusManager = LocalFocusManager.current
    val bring = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(value) {
        if (!focused) {
            val parsed = text.replace(',', '.').toFloatOrNull()
            if (parsed == null || abs(parsed - value) > 0.05f) text = fmtNumber(value)
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            val cleaned = raw.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }
            text = cleaned
            val parsed = cleaned.toFloatOrNull()
            if (parsed != null && parsed.isFinite()) onChange(parsed.coerceIn(min, max))
        },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .bringIntoViewRequester(bring)
            .onFocusChanged {
                val wasFocused = focused
                focused = it.isFocused
                if (it.isFocused) {
                    scope.launch { bring.bringIntoView() }
                } else if (wasFocused) {
                    val parsed = text.replace(',', '.').toFloatOrNull()
                    if (parsed == null) text = fmtNumber(value)
                    onFinish()
                }
            }
    )
}

@Composable
fun SwatchRow(
    selected: Int?,
    allowNone: Boolean,
    custom: List<Int> = emptyList(),
    onPick: (Int?) -> Unit,
    onCustom: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (allowNone) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(
                        width = if (selected == null) 2.dp else 1.dp,
                        color = if (selected == null) Color(Palette.Accent) else Color(0xFFD0D4DA),
                        shape = CircleShape
                    )
                    .clickable { onPick(null) },
                contentAlignment = Alignment.Center
            ) {
                Text("—", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val colors = Palette.Swatches + custom.filter { it !in Palette.Swatches }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .clickable(onClick = onCustom),
            contentAlignment = Alignment.Center
        ) {
            Text("+", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (color in colors) {
            val isSel = selected == color
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(
                        width = if (isSel) 2.dp else 1.dp,
                        color = if (isSel) Color(Palette.Accent) else Color(0x33000000),
                        shape = CircleShape
                    )
                    .clickable { onPick(color) }
            )
        }
    }
}

@Composable
fun ToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ColorPickerDialog(
    initial: Int,
    allowNone: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (Int?) -> Unit
) {
    var r by remember { mutableStateOf(((initial shr 16) and 0xFF).toFloat()) }
    var g by remember { mutableStateOf(((initial shr 8) and 0xFF).toFloat()) }
    var b by remember { mutableStateOf((initial and 0xFF).toFloat()) }
    var hex by remember { mutableStateOf(hexString(initial)) }

    fun syncHex() {
        val c = 0xFF000000.toInt() or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        hex = hexString(c)
    }

    fun current(): Int =
        0xFF000000.toInt() or (r.toInt().coerceIn(0, 255) shl 16) or
            (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свой цвет") },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(current()))
                        .border(1.dp, Color(0x22000000), RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = hex,
                    onValueChange = { v ->
                        val filtered = v.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                        hex = filtered
                        if (filtered.length == 6) {
                            val c = filtered.toInt(16)
                            r = ((c shr 16) and 0xFF).toFloat()
                            g = ((c shr 8) and 0xFF).toFloat()
                            b = (c and 0xFF).toFloat()
                        }
                    },
                    label = { Text("HEX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                ChannelSlider("R", r) { r = it; syncHex() }
                ChannelSlider("G", g) { g = it; syncHex() }
                ChannelSlider("B", b) { b = it; syncHex() }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in Palette.Swatches) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(1.dp, Color(0x22000000), CircleShape)
                                .clickable {
                                    r = ((c shr 16) and 0xFF).toFloat()
                                    g = ((c shr 8) and 0xFF).toFloat()
                                    b = (c and 0xFF).toFloat()
                                    hex = hexString(c)
                                }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current()) }) { Text("Применить") }
        },
        dismissButton = {
            Row {
                if (allowNone) {
                    TextButton(onClick = { onPick(null) }) { Text("Без цвета") }
                }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        }
    )
}

private fun hexString(color: Int): String =
    String.format(Locale.US, "%06X", color and 0xFFFFFF)

@Composable
private fun ChannelSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, modifier = Modifier.width(16.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f)
        )
        Text(
            value.toInt().toString(),
            fontSize = 11.sp,
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun SheetHeader(title: String, onDone: () -> Unit, subtitle: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        TextButton(onClick = onDone) { Text("Готово") }
    }
}

@Composable
fun SmallChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
