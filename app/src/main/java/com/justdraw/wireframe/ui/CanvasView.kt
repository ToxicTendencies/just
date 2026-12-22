package com.justdraw.wireframe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.EditorUi
import com.justdraw.wireframe.EditorViewModel
import com.justdraw.wireframe.model.Palette
import com.justdraw.wireframe.model.ShapeKind
import com.justdraw.wireframe.model.Tool
import com.justdraw.wireframe.model.boundsOfShapes
import kotlin.math.abs

@Composable
fun EditorCanvas(
    vm: EditorViewModel,
    ui: EditorUi,
    measurer: TextMeasurer,
    modifier: Modifier = Modifier,
    onEdgeSwipe: (() -> Unit)? = null,
    onEditText: ((String) -> Unit)? = null,
    showGroupChip: Boolean = true,
    groupChipZen: Boolean = false,
    /** Дополнительный отступ сверху для плашек, когда холст идёт под верхнюю полосу интерфейса. */
    topOverlayPad: Dp = 0.dp
) {
    val editTextState = rememberUpdatedState(onEditText)
    var preview by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var lastTapAt by remember { mutableStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }
    var lastWasTap by remember { mutableStateOf(false) }
    val accent = Color(Palette.Accent)
    val canvasBg = MaterialTheme.colorScheme.surfaceVariant
    val pageBorder = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)

    Box(modifier.fillMaxSize().background(canvasBg)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { vm.setCanvasSize(Size(it.width.toFloat(), it.height.toFloat())) }
                .pointerInput(ui.tool, onEdgeSwipe != null) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        // Скрытый интерфейс: свайп от верхнего/нижнего края внутрь
                        // возвращает кнопки (как системная навигация жестами).
                        val edgePx = 28.dp.toPx()
                        val fromTop = down.position.y <= edgePx
                        val fromBottom = down.position.y >= size.height - edgePx
                        if (onEdgeSwipe != null && (fromTop || fromBottom)) {
                            var triggered = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                val dy = pressed.first().position.y - down.position.y
                                if (!triggered && abs(dy) >= 44f &&
                                    ((fromTop && dy > 0f) || (fromBottom && dy < 0f))
                                ) {
                                    triggered = true
                                }
                                ev.changes.forEach { it.consume() }
                            }
                            lastWasTap = false
                            if (triggered) onEdgeSwipe()
                            return@awaitEachGesture
                        }

                        val tool = ui.tool
                        val pts = ArrayList<Offset>()
                        pts.add(down.position)
                        var multi = false
                        var marquee = false
                        var moved = false
                        var lastCentroid = down.position
                        var lastSpread = 0f

                        val now = System.currentTimeMillis()
                        val doubleTap = tool != Tool.TEXT && lastWasTap && now - lastTapAt < 400L &&
                            (down.position - lastTapPos).getDistance() < 70f
                        lastTapAt = now
                        lastTapPos = down.position

                        var doubleTapGesture = false
                        var editTextId: String? = null
                        if (doubleTap) {
                            val textShape = if (tool == Tool.SELECT) vm.textShapeAt(down.position) else null
                            if (textShape != null) {
                                // Двойной тап по тексту — редактирование (как в Figma).
                                doubleTapGesture = true
                                editTextId = textShape.id
                            } else {
                                // Двойной тап — вход в группу на уровень глубже (как в Figma).
                                doubleTapGesture = true
                                if (tool != Tool.SELECT) vm.setTool(Tool.SELECT)
                                vm.enterGroupAt(down.position)
                            }
                        } else if (tool == Tool.SELECT) {
                            marquee = vm.beginSelectDrag(down.position)
                        } else {
                            preview = pts.toList()
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size > 1) {
                                if (!multi) {
                                    multi = true
                                    if (marquee) {
                                        vm.cancelMarquee()
                                        marquee = false
                                    } else if (doubleTapGesture) {
                                        // Разрешаем пинч/зум после входа в группу, выделение сохраняем.
                                    } else if (tool == Tool.DRAW) {
                                        pts.clear()
                                        preview = emptyList()
                                    } else {
                                        vm.cancelSelectDrag()
                                    }
                                    lastSpread = 0f
                                }
                                var cxv = 0f
                                var cyv = 0f
                                for (c in pressed) {
                                    cxv += c.position.x
                                    cyv += c.position.y
                                }
                                val centroid = Offset(cxv / pressed.size, cyv / pressed.size)
                                var spread = 0f
                                for (c in pressed) spread += (c.position - centroid).getDistance()
                                spread /= pressed.size

                                if (lastSpread > 0f && spread > 0f) {
                                    vm.applyTransform(spread / lastSpread, centroid, centroid - lastCentroid)
                                }
                                lastCentroid = centroid
                                lastSpread = spread
                                pressed.forEach { it.consume() }
                            } else if (!multi) {
                                val change = pressed.first()
                                if ((change.position - down.position).getDistance() > 8f) moved = true
                                if (doubleTapGesture) {
                                    // Выделение уже выполнено при двойном тапе.
                                } else if (marquee) {
                                    vm.updateMarquee(change.position)
                                } else if (tool == Tool.DRAW) {
                                    pts.add(change.position)
                                    preview = pts.toList()
                                } else {
                                    vm.dragSelectTo(change.position)
                                }
                                change.consume()
                            }
                        }

                        if (marquee) {
                            preview = emptyList()
                            if (!multi) vm.endMarquee()
                        } else if (doubleTapGesture) {
                            preview = emptyList()
                            editTextId?.let { id -> editTextState.value?.invoke(id) }
                        } else if (tool == Tool.TEXT) {
                            preview = emptyList()
                            if (!multi && !moved) vm.requestTextAt(down.position)
                        } else if (tool == Tool.DRAW) {
                            preview = emptyList()
                            if (!multi) vm.finishStroke(pts.toList())
                        } else {
                            vm.endSelectDrag()
                        }
                        lastWasTap = !multi && !moved && !doubleTapGesture && tool != Tool.TEXT
                    }
                }
        ) {
            val scale = ui.scale
            val offset = ui.offset
            val page = ui.doc.page()
            val screenW = page.w * scale
            val screenH = page.h * scale

            drawRoundRect(
                color = Color(0x1A000000),
                topLeft = offset + Offset(0f, 6f),
                size = Size(screenW, screenH),
                cornerRadius = CornerRadius(8f)
            )
            withTransform({
                translate(offset.x, offset.y)
                scale(scale, scale, Offset.Zero)
            }) {
                drawPageContent(
                    page = page,
                    measurer = measurer,
                    grid = ui.grid,
                    gridSize = ui.doc.gridSize,
                    columns = ui.doc.columns,
                    margin = ui.doc.margin,
                    gutter = ui.doc.gutter,
                    pageColor = ui.doc.pageColor
                )
            }
            drawRect(
                color = pageBorder,
                topLeft = offset,
                size = Size(screenW, screenH),
                style = Stroke(width = 1f)
            )

            if (preview.size >= 2) {
                val path = Path()
                path.moveTo(preview[0].x, preview[0].y)
                for (i in 1 until preview.size) path.lineTo(preview[i].x, preview[i].y)
                drawPath(
                    path = path,
                    color = accent.copy(alpha = 0.85f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            val selected = page.shapes.filter { it.id in ui.selection && !it.hidden }
            if (selected.isNotEmpty()) {
                if (selected.size > 1) {
                    for (s in selected) {
                        val r = screenRect(s, scale, offset)
                        drawRect(
                            color = accent.copy(alpha = 0.5f),
                            topLeft = r.topLeft,
                            size = r.size,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                val b = boundsOfShapes(selected)
                if (b != null) {
                    val r = screenRect(b, scale, offset)
                    drawRect(
                        color = accent,
                        topLeft = r.topLeft,
                        size = r.size,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    if (ui.tool == Tool.SELECT) {
                        val hs = 9.dp.toPx()
                        for ((_, p) in handlePoints(r)) {
                            drawRect(
                                color = Color.White,
                                topLeft = p - Offset(hs / 2f, hs / 2f),
                                size = Size(hs, hs)
                            )
                            drawRect(
                                color = accent,
                                topLeft = p - Offset(hs / 2f, hs / 2f),
                                size = Size(hs, hs),
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        }

                        // Точки скругления в углах прямоугольника (как в Figma).
                        val single = selected.singleOrNull()
                        if (single != null && single.kind == ShapeKind.RECT && !single.locked) {
                            val cr = (single.corner * scale).coerceAtLeast(0f)
                            val pad = 20f + cr
                            val offX = minOf(pad, r.width / 2f)
                            val offY = minOf(pad, r.height / 2f)
                            val hr = 4.5.dp.toPx()
                            val dots = listOf(
                                Offset(r.left + offX, r.top + offY),
                                Offset(r.right - offX, r.top + offY),
                                Offset(r.left + offX, r.bottom - offY),
                                Offset(r.right - offX, r.bottom - offY)
                            )
                            for (c in dots) {
                                drawCircle(color = Color.White, radius = hr, center = c)
                                drawCircle(
                                    color = accent,
                                    radius = hr,
                                    center = c,
                                    style = Stroke(width = 1.4.dp.toPx())
                                )
                            }
                        }
                    }
                }
            }

            ui.marquee?.let { m ->
                drawRect(
                    color = accent.copy(alpha = 0.10f),
                    topLeft = m.topLeft,
                    size = m.size
                )
                drawRect(
                    color = accent,
                    topLeft = m.topLeft,
                    size = m.size,
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )
            }

            val guideColor = Color(0xFFF24E1E)
            for (g in ui.guides) {
                if (g.vertical) {
                    val x = offset.x + g.pos * scale
                    drawLine(
                        guideColor,
                        Offset(x, offset.y - 12f),
                        Offset(x, offset.y + screenH + 12f),
                        strokeWidth = 1.dp.toPx()
                    )
                } else {
                    val y = offset.y + g.pos * scale
                    drawLine(
                        guideColor,
                        Offset(offset.x - 12f, y),
                        Offset(offset.x + screenW + 12f, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }
        }

        if (ui.loaded && ui.doc.page().shapes.isEmpty()) {
            // Без Surface: Material3 Surface перехватывает касания и создаёт «мёртвую» зону.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp + topOverlayPad)
                    .shadow(1.dp, RoundedCornerShape(50))
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = when (ui.tool) {
                        Tool.DRAW -> "Рисуйте пальцем — фигуры распознаются"
                        Tool.TEXT -> "Тапните по холсту, чтобы поставить текст"
                        Tool.SELECT -> "Выберите фигуру на холсте"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (showGroupChip && ui.groupPath.isNotEmpty()) {
            GroupPathChip(
                ui = ui,
                onExitTo = { index -> vm.exitGroupTo(index) },
                modifier = if (groupChipZen) {
                    // В zen сверху слева/справа кнопки, снизу — панель слоёв: чип по центру верхней полосы.
                    Modifier.align(Alignment.TopCenter).padding(start = 100.dp, top = 4.dp)
                } else {
                    Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 10.dp + topOverlayPad)
                }
            )
        }
    }
}

/** Плашка «Группа 2 › Группа 1» над холстом: видно, что вы внутри группы, и можно выйти. */
@Composable
private fun GroupPathChip(
    ui: EditorUi,
    onExitTo: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val page = ui.doc.page()
    val crumbs = ui.groupPath.map { id -> page.groups.firstOrNull { it.id == id }?.name ?: "Группа" }
    if (crumbs.isEmpty()) return
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .widthIn(max = 150.dp)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
            .padding(start = 8.dp, end = 2.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically
        ) {
            crumbs.forEachIndexed { index, name ->
                val last = index == crumbs.lastIndex
                if (index > 0) {
                    Text(
                        "›",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
                Text(
                    text = name,
                    fontSize = 12.sp,
                    fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !last) { onExitTo(index) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(50))
                .clickable { onExitTo(-1) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                CloseIcon,
                contentDescription = "Выйти из группы",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
