package com.justdraw.wireframe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.EditorUi
import com.justdraw.wireframe.EditorViewModel
import com.justdraw.wireframe.model.PageTemplate
import com.justdraw.wireframe.model.frameAt
import com.justdraw.wireframe.model.frameBounds
import com.justdraw.wireframe.model.framePos
import kotlin.math.max
import kotlin.math.min

/**
 * Бесконечный холст с фреймами (как в Figma): все экраны проекта живут на одном
 * полотне, их можно перетаскивать, двигать/масштабировать полотно двумя пальцами,
 * а двойной тап открывает фрейм в редакторе или во весь экран.
 */
@Composable
fun FramesScreen(
    vm: EditorViewModel,
    ui: EditorUi,
    measurer: TextMeasurer,
    onClose: () -> Unit,
    onOpen: (Int) -> Unit,
    onOpenFullscreen: (Int) -> Unit
) {
    val doc = ui.doc
    val accent = Color(com.justdraw.wireframe.model.Palette.Accent)
    val canvasBg = MaterialTheme.colorScheme.surfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    var scale by remember { mutableStateOf(0.32f) }
    var offset by remember { mutableStateOf(Offset(40f, 120f)) }
    var viewSize by remember { mutableStateOf(Size.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(ui.doc.safePageIndex()) }
    var templateOpen by remember { mutableStateOf(false) }
    var renameIdx by remember { mutableStateOf<Int?>(null) }
    var deleteIdx by remember { mutableStateOf<Int?>(null) }
    var pendingFitAll by remember { mutableStateOf(false) }
    var lastTapAt by remember { mutableStateOf(0L) }
    var lastTapIndex by remember { mutableStateOf(-1) }

    val docState = rememberUpdatedState(doc)
    val openState = rememberUpdatedState(onOpen)
    val viewState = rememberUpdatedState(viewSize)
    val scaleState = rememberUpdatedState(scale)
    val offsetState = rememberUpdatedState(offset)

    fun fitAll() {
        val v = viewState.value
        val d = docState.value
        val b = d.frameBounds() ?: return
        if (v.width <= 0f || v.height <= 0f) return
        val padX = 40f
        val padTop = 104f
        val padBottom = 116f
        val availW = max(50f, v.width - padX * 2f)
        val availH = max(50f, v.height - padTop - padBottom)
        val s = min(availW / max(b.width, 1f), availH / max(b.height, 1f)).coerceIn(0.08f, 1.5f)
        scale = s
        offset = Offset(
            padX + (availW - b.width * s) / 2f - b.left * s,
            padTop + (availH - b.height * s) / 2f - b.top * s
        )
    }

    LaunchedEffect(viewSize, doc.pages.size, fitted) {
        if (!fitted && viewSize.width > 0f && viewSize.height > 0f) {
            fitAll()
            fitted = true
        }
    }
    LaunchedEffect(doc.pages.size, pendingFitAll) {
        if (pendingFitAll) {
            fitAll()
            pendingFitAll = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = canvasBg) {
        Box(Modifier.fillMaxSize()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewSize = Size(it.width.toFloat(), it.height.toFloat()) }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val curDoc = docState.value
                            val curScale = scaleState.value
                            val curOffset = offsetState.value
                            val worldDown = (down.position - curOffset) / curScale
                            val hit = curDoc.frameAt(worldDown.x, worldDown.y)
                            selected = hit
                            var moved = false
                            var multi = false
                            var lastPos = down.position
                            var lastCentroid = down.position
                            var lastSpread = 0f
                            val startPos = if (hit != null && hit in curDoc.pages.indices) {
                                curDoc.pages[hit].framePos(hit)
                            } else Offset.Zero

                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size > 1) {
                                    if (!multi) {
                                        multi = true
                                        lastSpread = 0f
                                        var cx0 = 0f
                                        var cy0 = 0f
                                        for (c in pressed) { cx0 += c.position.x; cy0 += c.position.y }
                                        lastCentroid = Offset(cx0 / pressed.size, cy0 / pressed.size)
                                    }
                                    var cx = 0f
                                    var cy = 0f
                                    for (c in pressed) { cx += c.position.x; cy += c.position.y }
                                    val centroid = Offset(cx / pressed.size, cy / pressed.size)
                                    var spread = 0f
                                    for (c in pressed) spread += (c.position - centroid).getDistance()
                                    spread /= pressed.size
                                    if (lastSpread > 0f && spread > 0f) {
                                        val curS = scale
                                        val curO = offset
                                        val factor = spread / lastSpread
                                        val newScale = (curS * factor).coerceIn(0.08f, 2.5f)
                                        val worldBefore = (centroid - curO) / curS
                                        offset = centroid + (centroid - lastCentroid) - worldBefore * newScale
                                        scale = newScale
                                    }
                                    lastCentroid = centroid
                                    lastSpread = spread
                                    pressed.forEach { it.consume() }
                                } else if (!multi) {
                                    val change = pressed.first()
                                    val delta = change.position - lastPos
                                    lastPos = change.position
                                    if ((change.position - down.position).getDistance() > 6f) moved = true
                                    if (moved) {
                                        if (hit != null) {
                                            val worldDelta = (change.position - down.position) / scale
                                            vm.moveFrame(hit, startPos.x + worldDelta.x, startPos.y + worldDelta.y)
                                        } else {
                                            offset += delta
                                        }
                                    }
                                    change.consume()
                                }
                            }

                            if (!multi && !moved && hit != null) {
                                val now = System.currentTimeMillis()
                                if (lastTapIndex == hit && now - lastTapAt < 380L) {
                                    lastTapAt = 0L
                                    lastTapIndex = -1
                                    openState.value(hit)
                                } else {
                                    lastTapAt = now
                                    lastTapIndex = hit
                                }
                            }
                        }
                    }
            ) {
                // Сетка «бесконечного» полотна в мировых координатах.
                val step = 80f * scale
                if (step > 14f) {
                    var x = offset.x % step
                    if (x < 0f) x += step
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
                        x += step
                    }
                    var y = offset.y % step
                    if (y < 0f) y += step
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }
                }

                val pages = doc.pages
                for (i in pages.indices) {
                    val p = pages[i]
                    val pos = p.framePos(i)
                    val left = offset.x + pos.x * scale
                    val top = offset.y + pos.y * scale
                    val fw = p.w * scale
                    val fh = p.h * scale
                    if (left > size.width + 40f || top > size.height + 40f ||
                        left + fw < -40f || top + fh < -40f
                    ) continue
                    drawRoundRect(
                        color = Color(0x33000000),
                        topLeft = Offset(left + 3f, top + 5f),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(6f)
                    )
                    clipRect(left = left, top = top, right = left + fw, bottom = top + fh) {
                        withTransform({
                            translate(left, top)
                            scale(scale, scale, Offset.Zero)
                        }) {
                            drawPageContent(
                                page = p,
                                measurer = measurer,
                                grid = false,
                                pageColor = ui.doc.pageColor
                            )
                        }
                    }
                    val isSel = selected == i
                    drawRect(
                        color = if (isSel) accent else borderColor,
                        topLeft = Offset(left, top),
                        size = Size(fw, fh),
                        style = Stroke(width = if (isSel) 3f else 1.2f)
                    )
                    val label = measurer.measure(
                        AnnotatedString(p.name),
                        TextStyle(
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSel) accent else labelColor
                        )
                    )
                    drawText(
                        label,
                        topLeft = Offset(left, top - label.size.height - 4f)
                    )
                }
            }

            // Верхняя панель.
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        Modifier.padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = "Назад в редактор")
                        }
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text("Холст", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Фреймы · перетаскивайте · двумя пальцами масштаб",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { fitAll() }) { Text("Вписать") }
                    }
                }
            }

            // Нижняя панель выбранного фрейма + добавление.
            val sel = selected?.takeIf { it in doc.pages.indices }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (sel != null) {
                            TextButton(onClick = { onOpen(sel) }) { Text("Открыть") }
                            TextButton(onClick = { onOpenFullscreen(sel) }) { Text("Во весь экран") }
                            TextButton(onClick = {
                                vm.duplicatePage(sel)
                                selected = sel + 1
                            }) { Text("Дублировать") }
                            var more by remember { mutableStateOf(false) }
                            Box {
                                TextButton(onClick = { more = true }) { Text("Ещё") }
                                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Переименовать") },
                                        onClick = { more = false; renameIdx = sel }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Сбросить позицию") },
                                        onClick = { more = false; vm.resetFramePosition(sel) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Дублировать") },
                                        onClick = { more = false; vm.duplicatePage(sel); selected = sel + 1 }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Удалить фрейм", color = MaterialTheme.colorScheme.error) },
                                        enabled = doc.pages.size > 1,
                                        onClick = { more = false; deleteIdx = sel }
                                    )
                                }
                            }
                            Text("·", color = MaterialTheme.colorScheme.outline)
                        }
                        TextButton(onClick = { templateOpen = true }) { Text("＋ Экран") }
                    }
                }
            }

            if (sel == null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 76.dp)
                ) {
                    Text(
                        "Выберите фрейм · двойной тап — открыть",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .shadow(2.dp, RoundedCornerShape(50))
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                RoundedCornerShape(50)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    if (templateOpen) {
        val newIndex = doc.pages.size
        TemplatePickerDialog(
            onDismiss = { templateOpen = false },
            onPick = { template ->
                templateOpen = false
                vm.addFrame(template)
                selected = newIndex
                pendingFitAll = true
            }
        )
    }

    renameIdx?.let { idx ->
        val page = doc.pages.getOrNull(idx)
        if (page == null) {
            renameIdx = null
        } else {
            TextInputDialog(
                title = "Название фрейма",
                label = "Фрейм",
                initial = page.name,
                onDismiss = { renameIdx = null },
                onConfirm = {
                    vm.renamePage(idx, it)
                    renameIdx = null
                }
            )
        }
    }

    deleteIdx?.let { idx ->
        AlertDialog(
            onDismissRequest = { deleteIdx = null },
            title = { Text("Удалить фрейм?") },
            text = { Text("Все фигуры на этом фрейме будут удалены.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePage(idx)
                    selected = null
                    deleteIdx = null
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteIdx = null }) { Text("Отмена") }
            }
        )
    }
}
