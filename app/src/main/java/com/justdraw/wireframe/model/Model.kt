package com.justdraw.wireframe.model

import androidx.compose.ui.geometry.Offset
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

fun newId(): String = UUID.randomUUID().toString()

enum class Tool { DRAW, SELECT, TEXT }

enum class Handle { MOVE, TL, T, TR, R, BR, B, BL, L, RADIUS }

@Serializable
enum class ShapeKind {
    RECT, ELLIPSE, LINE, POLYGON, FREEHAND,
    TEXT, BUTTON, INPUT, CHECKBOX, TOGGLE, IMAGE, AVATAR, CARD, LIST_ITEM, NAVBAR, DIVIDER
}

object Palette {
    val Ink = 0xFF23262B.toInt()
    val GrayText = 0xFF6B7078.toInt()
    val MidGray = 0xFFB8BCC2.toInt()
    val LightFill = 0xFFF1F2F3.toInt()
    val White = 0xFFFFFFFF.toInt()
    val Blue = 0xFF4F6BFF.toInt()
    val Green = 0xFF2FA36B.toInt()
    val Orange = 0xFFEF8A3C.toInt()
    val Red = 0xFFE0544C.toInt()
    val Purple = 0xFF8A63D2.toInt()
    val Soft = 0xFFE9EAEC.toInt()
    val Accent = 0xFF4F46E5.toInt()

    val Swatches = listOf(LightFill, Soft, White, Ink, GrayText, MidGray, Blue, Green, Orange, Red, Purple)
}

@Serializable
data class Shape(
    val id: String = newId(),
    val kind: ShapeKind,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val fill: Int? = null,
    val stroke: Int? = null,
    val strokeWidth: Float = 2f,
    val corner: Float = 0f,
    val opacity: Float = 1f,
    val text: String = "",
    val points: List<Float> = emptyList(),
    val fontSize: Float = 14f,
    val hidden: Boolean = false,
    val locked: Boolean = false,
    val group: String? = null,
    val imagePath: String? = null,
    val imageUri: String? = null,
    val imageScale: Float = 1f,
    val imageOffsetX: Float = 0f,
    val imageOffsetY: Float = 0f
) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val centerX: Float get() = x + w / 2f
    val centerY: Float get() = y + h / 2f

    fun withBounds(nx: Float, ny: Float, nw: Float, nh: Float) =
        copy(x = nx, y = ny, w = nw, h = nh)

    fun absPoints(): List<Offset> {
        val pts = ArrayList<Offset>(points.size)
        for (i in 0 until points.size step 2) {
            if (i + 1 >= points.size) break
            pts.add(Offset(x + points[i] * w, y + points[i + 1] * h))
        }
        return pts
    }

    fun hitTest(px: Float, py: Float, tol: Float): Boolean {
        val within = px >= x - tol && px <= x + w + tol && py >= y - tol && py <= y + h + tol
        if (!within) return false
        return when (kind) {
            ShapeKind.ELLIPSE, ShapeKind.AVATAR -> {
                val rx = w / 2f + tol
                val ry = h / 2f + tol
                if (rx <= 0f || ry <= 0f) false
                else {
                    val nx = (px - centerX) / rx
                    val ny = (py - centerY) / ry
                    nx * nx + ny * ny <= 1.05f
                }
            }

            ShapeKind.LINE, ShapeKind.FREEHAND -> {
                val pts = absPoints()
                if (pts.size < 2) true
                else {
                    var best = Float.MAX_VALUE
                    for (i in 0 until pts.size - 1) {
                        best = min(best, distToSegment(px, py, pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y))
                    }
                    best <= max(tol, strokeWidth + 5f)
                }
            }

            else -> true
        }
    }
}

@Serializable
data class GroupInfo(
    val id: String = newId(),
    val name: String = "Группа",
    val parent: String? = null,
    val collapsed: Boolean = false
)

@Serializable
data class Page(
    val id: String = newId(),
    val name: String = "Экран",
    val w: Float = 390f,
    val h: Float = 844f,
    val shapes: List<Shape> = emptyList(),
    val groups: List<GroupInfo> = emptyList(),
    /** Позиция фрейма на бесконечном холсте (null — авто-раскладка по индексу). */
    val frameX: Float? = null,
    val frameY: Float? = null
)

const val FRAME_GAP = 120f
const val FRAME_COL_W = 520f
const val FRAME_ROW_H = 980f

fun Page.framePos(index: Int): Offset =
    Offset(frameX ?: ((index % 3) * FRAME_COL_W), frameY ?: ((index / 3) * FRAME_ROW_H))

fun Document.frameBounds(): Bounds? {
    if (pages.isEmpty()) return null
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    pages.forEachIndexed { i, p ->
        val pos = p.framePos(i)
        l = min(l, pos.x)
        t = min(t, pos.y)
        r = max(r, pos.x + p.w)
        b = max(b, pos.y + p.h)
    }
    return Bounds(l, t, r, b)
}

/** Позиция для нового фрейма: справа от крайнего правого фрейма. */
fun Document.nextFramePos(): Offset {
    if (pages.isEmpty()) return Offset.Zero
    var maxRight = -Float.MAX_VALUE
    var lastY = 0f
    pages.forEachIndexed { i, p ->
        val pos = p.framePos(i)
        maxRight = max(maxRight, pos.x + p.w)
        if (i == pages.lastIndex) lastY = pos.y
    }
    return Offset(maxRight + FRAME_GAP, lastY)
}

/** Найти фрейм под точкой мировых координат (сверху вниз). */
fun Document.frameAt(worldX: Float, worldY: Float, tol: Float = 0f): Int? {
    for (i in pages.indices.reversed()) {
        val p = pages[i]
        val pos = p.framePos(i)
        if (worldX >= pos.x - tol && worldX <= pos.x + p.w + tol &&
            worldY >= pos.y - tol && worldY <= pos.y + p.h + tol
        ) return i
    }
    return null
}

@Serializable
data class Document(
    val name: String = "Без названия",
    val pages: List<Page> = listOf(Page(name = "Экран 1")),
    val currentPage: Int = 0,
    val gridSize: Float = 8f,
    val columns: Int = 0,
    val margin: Float = 16f,
    val gutter: Float = 16f,
    val pageColor: Int = 0xFFFFFFFF.toInt()
) {
    fun page(): Page = pages.getOrElse(currentPage) { pages.firstOrNull() ?: Page(name = "Экран 1") }
    fun safePageIndex(): Int = currentPage.coerceIn(0, max(0, pages.lastIndex))
}

fun distToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    val len2 = dx * dx + dy * dy
    if (len2 <= 0.000001f) return hypot(px - x1, py - y1)
    var t = ((px - x1) * dx + (py - y1) * dy) / len2
    t = t.coerceIn(0f, 1f)
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
}

fun Float.snapTo(step: Float): Float {
    if (step <= 0f) return this
    return kotlin.math.round(this / step) * step
}

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

fun boundsOf(points: List<Offset>): Bounds {
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    for (p in points) {
        l = min(l, p.x)
        t = min(t, p.y)
        r = max(r, p.x)
        b = max(b, p.y)
    }
    if (points.isEmpty()) return Bounds(0f, 0f, 0f, 0f)
    return Bounds(l, t, r, b)
}

fun boundsOfShapes(shapes: List<Shape>): Bounds? {
    if (shapes.isEmpty()) return null
    var l = Float.MAX_VALUE
    var t = Float.MAX_VALUE
    var r = -Float.MAX_VALUE
    var b = -Float.MAX_VALUE
    for (s in shapes) {
        l = min(l, s.x)
        t = min(t, s.y)
        r = max(r, s.right)
        b = max(b, s.bottom)
    }
    return Bounds(l, t, r, b)
}
