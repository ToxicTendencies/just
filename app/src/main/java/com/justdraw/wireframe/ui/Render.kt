package com.justdraw.wireframe.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.model.Page
import com.justdraw.wireframe.model.Palette
import com.justdraw.wireframe.model.Shape
import com.justdraw.wireframe.model.ShapeKind
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

fun DrawScope.drawPageContent(
    page: Page,
    measurer: TextMeasurer,
    grid: Boolean,
    gridSize: Float = 8f,
    columns: Int = 0,
    margin: Float = 16f,
    gutter: Float = 16f,
    pageColor: Int = 0xFFFFFFFF.toInt()
) {
    val background = Color(pageColor)
    drawRect(background, Offset.Zero, Size(page.w, page.h))
    val dark = background.luminance() < 0.4f
    for (shape in page.shapes) {
        if (!shape.hidden) drawShape(shape, measurer)
    }
    // Сетка и колонки — поверх контента, как layout grids в Figma.
    if (grid) drawGrid(page, gridSize, dark)
    if (columns > 0) drawColumns(page, columns, margin, gutter)
}

private fun DrawScope.drawGrid(page: Page, gridSize: Float, dark: Boolean) {
    val step = if (gridSize.isFinite()) gridSize.coerceIn(2f, 64f) else 8f
    // Линии поверх контента должны оставаться видимыми на любой заливке.
    val minor = if (dark) Color(0x28FFFFFF) else Color(0x24000000)
    val major = if (dark) Color(0x40FFFFFF) else Color(0x38000000)
    var i = 0
    var x = 0f
    while (x <= page.w + 0.1f) {
        drawLine(if (i % 5 == 0) major else minor, Offset(x, 0f), Offset(x, page.h), strokeWidth = 0.7f)
        i++
        x += step
    }
    i = 0
    var y = 0f
    while (y <= page.h + 0.1f) {
        drawLine(if (i % 5 == 0) major else minor, Offset(0f, y), Offset(page.w, y), strokeWidth = 0.7f)
        i++
        y += step
    }
}

private fun DrawScope.drawColumns(page: Page, count: Int, margin: Float, gutter: Float) {
    val n = count.coerceIn(1, 24)
    val left = margin.coerceIn(0f, page.w / 2f)
    val right = (page.w - margin).coerceAtLeast(left)
    val gap = gutter.coerceAtLeast(0f)
    val total = right - left
    val colW = (total - gap * (n - 1)) / n
    if (colW <= 0.5f) return
    // Как в Figma: полупрозрачные красно-оранжевые полосы поверх контента.
    val fill = Color(0x1AF24E1E)
    val line = Color(0x59F24E1E)
    for (c in 0 until n) {
        val x = left + c * (colW + gap)
        drawRect(fill, Offset(x, 0f), Size(colW, page.h))
        drawLine(line, Offset(x, 0f), Offset(x, page.h), strokeWidth = 0.8f)
        drawLine(line, Offset(x + colW, 0f), Offset(x + colW, page.h), strokeWidth = 0.8f)
    }
}

private fun colorOf(argb: Int, opacity: Float): Color {
    val c = Color(argb)
    return c.copy(alpha = c.alpha * opacity.coerceIn(0f, 1f))
}

fun DrawScope.drawShape(s: Shape, m: TextMeasurer) {
    val op = s.opacity.coerceIn(0f, 1f)
    if (op <= 0.01f) return
    val fill = s.fill?.let { colorOf(it, op) }
    val stroke = s.stroke?.let { colorOf(it, op) }
    val sw = max(s.strokeWidth, 0.4f)
    val w = max(s.w, 0.01f)
    val h = max(s.h, 0.01f)
    val tl = Offset(s.x, s.y)
    val size = Size(w, h)
    val radius = CornerRadius(s.corner.coerceIn(0f, min(w, h) / 2f))

    when (s.kind) {
        ShapeKind.RECT -> {
            fill?.let { drawRoundRect(it, tl, size, radius) }
            stroke?.let { drawRoundRect(it, tl, size, radius, style = Stroke(sw)) }
        }

        ShapeKind.ELLIPSE -> {
            fill?.let { drawOval(it, tl, size) }
            stroke?.let { drawOval(it, tl, size, style = Stroke(sw)) }
        }

        ShapeKind.POLYGON -> {
            val pts = s.absPoints()
            if (pts.size >= 3) {
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    close()
                }
                fill?.let { drawPath(path, it) }
                stroke?.let { drawPath(path, it, style = Stroke(sw, join = StrokeJoin.Round)) }
            }
        }

        ShapeKind.LINE -> {
            val pts = s.absPoints()
            if (pts.size >= 2) {
                stroke?.let {
                    drawLine(
                        it, pts.first(), pts.last(), strokeWidth = sw,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        ShapeKind.FREEHAND -> {
            val pts = s.absPoints()
            if (pts.size >= 2) {
                val path = smoothPath(pts)
                fill?.let { drawPath(path, it) }
                stroke?.let {
                    drawPath(
                        path, it,
                        style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }

        ShapeKind.TEXT -> {
            val color = fill ?: colorOf(Palette.Ink, op)
            drawLabel(s, m, color, s.x, s.y, w, h, s.fontSize, FontWeight.Normal)
        }

        ShapeKind.BUTTON -> {
            fill?.let { drawRoundRect(it, tl, size, radius) }
            stroke?.let { drawRoundRect(it, tl, size, radius, style = Stroke(sw)) }
            val label = s.text.ifBlank { "Кнопка" }
            val layout = layoutText(s, m, label, w - 16f, s.fontSize, FontWeight.Medium)
            drawText(
                layout,
                color = colorOf(Palette.White, op),
                topLeft = Offset(s.x + (w - layout.size.width) / 2f, s.y + (h - layout.size.height) / 2f)
            )
        }

        ShapeKind.INPUT -> {
            fill?.let { drawRoundRect(it, tl, size, radius) }
            stroke?.let { drawRoundRect(it, tl, size, radius, style = Stroke(sw)) }
            val label = s.text.ifBlank { "Поле ввода" }
            val layout = layoutText(s, m, label, w - 24f, s.fontSize, FontWeight.Normal)
            drawText(
                layout,
                color = colorOf(Palette.GrayText, op),
                topLeft = Offset(s.x + 12f, s.y + (h - layout.size.height) / 2f)
            )
        }

        ShapeKind.CHECKBOX -> {
            val box = min(min(h, 22f).coerceAtLeast(12f), w)
            val by = s.y + (h - box) / 2f
            fill?.let { drawRoundRect(it, Offset(s.x, by), Size(box, box), CornerRadius(3f)) }
            stroke?.let {
                drawRoundRect(it, Offset(s.x, by), Size(box, box), CornerRadius(3f), style = Stroke(sw))
            }
            if (s.text.isNotBlank() && w > box + 12f) {
                val layout = layoutText(s, m, s.text, w - box - 10f, s.fontSize, FontWeight.Normal)
                drawText(
                    layout,
                    color = colorOf(Palette.Ink, op),
                    topLeft = Offset(s.x + box + 10f, s.y + (h - layout.size.height) / 2f)
                )
            }
        }

        ShapeKind.TOGGLE -> {
            fill?.let { drawRoundRect(it, tl, size, CornerRadius(h / 2f)) }
            stroke?.let { drawRoundRect(it, tl, size, CornerRadius(h / 2f), style = Stroke(sw)) }
            val knobR = h / 2f - 3f
            drawCircle(colorOf(Palette.White, op), knobR, Offset(s.x + w - h / 2f, s.y + h / 2f))
        }

        ShapeKind.IMAGE -> {
            val image = (s.imageUri ?: s.imagePath)?.let { ImageAssets.load(it) }
            if (image != null) {
                val round = Path().apply {
                    addRoundRect(RoundRect(Rect(s.x, s.y, s.right, s.bottom), radius))
                }
                clipPath(round) {
                    val iw = image.width.toFloat().coerceAtLeast(1f)
                    val ih = image.height.toFloat().coerceAtLeast(1f)
                    val zoom = s.imageScale.coerceIn(1f, 4f)
                    val sc = max(w / iw, h / ih) * zoom
                    val dw = (iw * sc).roundToInt().coerceAtLeast(1)
                    val dh = (ih * sc).roundToInt().coerceAtLeast(1)
                    val offX = s.imageOffsetX * w
                    val offY = s.imageOffsetY * h
                    drawImage(
                        image = image,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(image.width, image.height),
                        dstOffset = IntOffset(
                            (s.x + (w - dw) / 2f + offX).roundToInt(),
                            (s.y + (h - dh) / 2f + offY).roundToInt()
                        ),
                        dstSize = IntSize(dw, dh)
                    )
                }
            } else {
                fill?.let { drawRoundRect(it, tl, size, radius) }
                val lineColor = stroke ?: colorOf(Palette.MidGray, op)
                drawLine(lineColor, tl, Offset(s.x + w, s.y + h), strokeWidth = 1.2f)
                drawLine(lineColor, Offset(s.x + w, s.y), Offset(s.x, s.y + h), strokeWidth = 1.2f)
            }
            stroke?.let { drawRoundRect(it, tl, size, radius, style = Stroke(sw)) }
        }

        ShapeKind.AVATAR -> {
            val r = min(w, h) / 2f
            val center = Offset(s.x + w / 2f, s.y + h / 2f)
            fill?.let { drawCircle(it, r, center) }
            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
            clipPath(circle) {
                val bodyH = r * 0.95f
                drawOval(
                    colorOf(Palette.MidGray, op),
                    Offset(center.x - r * 0.62f, center.y + r * 0.12f),
                    Size(r * 1.24f, bodyH)
                )
                drawCircle(colorOf(Palette.MidGray, op), r * 0.30f, Offset(center.x, center.y - r * 0.22f))
            }
            stroke?.let { drawCircle(it, r, center, style = Stroke(sw)) }
        }

        ShapeKind.CARD -> {
            fill?.let { drawRoundRect(it, tl, size, radius) }
            stroke?.let { drawRoundRect(it, tl, size, radius, style = Stroke(sw)) }
            val inset = 10f
            val imgH = (h * 0.5f).coerceAtLeast(20f)
            val imgRectTopLeft = Offset(s.x + inset, s.y + inset)
            val imgSize = Size((w - inset * 2f).coerceAtLeast(1f), imgH)
            drawRoundRect(
                colorOf(Palette.LightFill, op), imgRectTopLeft, imgSize,
                CornerRadius(6f)
            )
            val lc = colorOf(Palette.MidGray, op)
            drawLine(lc, imgRectTopLeft, imgRectTopLeft + Offset(imgSize.width, imgSize.height), strokeWidth = 1f)
            drawLine(
                lc, imgRectTopLeft + Offset(imgSize.width, 0f),
                imgRectTopLeft + Offset(0f, imgSize.height), strokeWidth = 1f
            )
            val lineColor = colorOf(Palette.Soft, op)
            val lineW = (w * 0.55f).coerceAtLeast(10f)
            drawRoundRect(
                lineColor, Offset(s.x + inset, s.y + inset + imgH + 12f),
                Size(lineW, 8f), CornerRadius(4f)
            )
            drawRoundRect(
                lineColor, Offset(s.x + inset, s.y + inset + imgH + 26f),
                Size((lineW * 0.75f).coerceAtLeast(8f), 7f), CornerRadius(3.5f)
            )
        }

        ShapeKind.LIST_ITEM -> {
            fill?.let { drawRect(it, tl, size) }
            val lineColor = colorOf(Palette.Soft, op)
            drawLine(
                lineColor, Offset(s.x, s.bottom - 0.6f), Offset(s.right, s.bottom - 0.6f),
                strokeWidth = 1.2f
            )
            val avatarR = min(h * 0.32f, 20f)
            val ac = Offset(s.x + 12f + avatarR, s.centerY)
            drawCircle(colorOf(Palette.Soft, op), avatarR, ac)
            drawCircle(colorOf(Palette.MidGray, op), avatarR * 0.95f, ac, style = Stroke(0.8f))
            val lineX = s.x + 12f + avatarR * 2f + 10f
            val availW = (s.right - lineX - 16f).coerceAtLeast(8f)
            drawRoundRect(
                colorOf(Palette.MidGray, op), Offset(lineX, s.centerY - 9f),
                Size(availW * 0.55f, 7f), CornerRadius(3.5f)
            )
            drawRoundRect(
                colorOf(Palette.Soft, op), Offset(lineX, s.centerY + 3f),
                Size(availW * 0.85f, 6f), CornerRadius(3f)
            )
        }

        ShapeKind.NAVBAR -> {
            fill?.let { drawRect(it, tl, size) }
            drawLine(
                colorOf(Palette.Soft, op), Offset(s.x, s.bottom - 0.6f),
                Offset(s.right, s.bottom - 0.6f), strokeWidth = 1.4f
            )
            drawRoundRect(
                colorOf(Palette.Ink, op), Offset(s.x + 14f, s.centerY - 5f),
                Size((w * 0.30f).coerceAtLeast(16f), 10f), CornerRadius(5f)
            )
            drawCircle(colorOf(Palette.Soft, op), 11f, Offset(s.right - 22f, s.centerY))
            drawCircle(colorOf(Palette.MidGray, op), 11f, Offset(s.right - 22f, s.centerY), style = Stroke(0.8f))
        }

        ShapeKind.DIVIDER -> {
            val c = fill ?: stroke ?: colorOf(Palette.MidGray, op)
            drawRect(c, Offset(s.x, s.y), Size(w, max(h, 1.2f)))
        }
    }
}

private fun DrawScope.smoothPath(points: List<Offset>): Path {
    val path = Path()
    if (points.size < 2) return path
    path.moveTo(points[0].x, points[0].y)
    if (points.size == 2) {
        path.lineTo(points[1].x, points[1].y)
        return path
    }
    for (i in 1 until points.size - 1) {
        val p = points[i]
        val n = points[i + 1]
        val midX = (p.x + n.x) / 2f
        val midY = (p.y + n.y) / 2f
        path.quadraticTo(p.x, p.y, midX, midY)
    }
    val last = points.last()
    path.lineTo(last.x, last.y)
    return path
}

private fun layoutText(
    s: Shape,
    m: TextMeasurer,
    text: String,
    maxWidth: Float,
    fontSize: Float,
    weight: FontWeight
) = m.measure(
    text = AnnotatedString(text),
    style = TextStyle(
        fontSize = fontSize.coerceAtLeast(4f).sp,
        fontWeight = weight,
        color = Color.Black
    ),
    constraints = Constraints(maxWidth = maxWidth.roundToInt().coerceAtLeast(1)),
    maxLines = 3,
    overflow = TextOverflow.Ellipsis
)

private fun DrawScope.drawLabel(
    s: Shape,
    m: TextMeasurer,
    color: Color,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    fontSize: Float,
    weight: FontWeight
) {
    val layout = layoutText(s, m, s.text.ifBlank { "Текст" }, max(w, 8f), fontSize, weight)
    drawText(layout, color = color, topLeft = Offset(x, y))
}
