package com.justdraw.wireframe.model

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Превращает нарисованную от руки траекторию в редактируемый примитив.
 * Работает на чистых геометрических эвристиках, без сети и моделей.
 */
object Recognizer {

    fun recognize(raw: List<Offset>, forceFreehand: Boolean, forcePrimitives: Boolean = false): Shape? {
        if (raw.size < 2) return null
        val smoothed = smooth(raw)
        val pts = resample(smoothed, 2f)
        if (pts.size < 2) return null

        val len = pathLength(pts)
        if (len < 6f) return null
        if (forceFreehand) return polylineShape(ShapeKind.FREEHAND, pts, closed = false)

        val first = pts.first()
        val last = pts.last()
        val chord = hypot(last.x - first.x, last.y - first.y)

        // прямая линия
        if (chord > 16f) {
            val deviation = maxDeviation(pts, first, last)
            if (deviation <= max(2.5f, chord * 0.03f)) {
                return polylineShape(ShapeKind.LINE, listOf(first, last), closed = false)
            }
        }

        val closed = chord < max(12f, len * 0.22f)
        val b = boundsOf(pts)
        val diag = hypot(b.width, b.height)

        if (closed && b.width > 10f && b.height > 10f) {
            val eScore = ellipseScore(pts, b)
            val rScore = rectScore(pts, b)
            val corners = sharpCornerCount(pts, b)
            // Прямоугольник — главный приоритет.
            if (looksLikeRect(pts, b)) {
                return closedShape(ShapeKind.RECT, b, corner = estimateCorner(raw, b))
            }
            // Шумный прямоугольник: контур идёт вдоль сторон, а углы острые.
            if (rScore >= 0.60f && corners >= 3) {
                return closedShape(ShapeKind.RECT, b, corner = estimateCorner(raw, b))
            }
            // Круг/овал рисуем как скруглённый прямоугольник (по предпочтению пользователя).
            // Порог мягче для явно круглых контуров без углов, строже — для сомнительных.
            val circleLike = eScore <= 0.13f || (eScore <= 0.18f && corners <= 1 && rScore < 0.72f)
            if (circleLike) {
                return closedShape(
                    ShapeKind.RECT,
                    b,
                    corner = min(b.width, b.height) / 2f
                )
            }
            // Многоугольник — только если контур явно угловатый и упрощение уверенное.
            val vertices = simplifyClosed(pts, max(2f, diag * 0.06f))
            val polyConfident = vertices.size in 3..8 && corners >= 2
            if (polyConfident) {
                return polylineShape(ShapeKind.POLYGON, vertices, closed = true)
            }
            // Неуверенное распознавание — оставляем свободным контуром (downgrade).
            if (forcePrimitives) {
                val corner = estimateCorner(raw, b).coerceAtLeast(min(b.width, b.height) / 6f)
                return closedShape(ShapeKind.RECT, b, corner = corner)
            }
            return polylineShape(ShapeKind.FREEHAND, pts, closed = true)
        }

        if (forcePrimitives) {
            return if (chord > 8f) {
                polylineShape(ShapeKind.LINE, listOf(first, last), closed = false)
            } else {
                closedShape(ShapeKind.RECT, b, corner = min(b.width, b.height) / 2f)
            }
        }
        return polylineShape(ShapeKind.FREEHAND, pts, closed = false)
    }

    fun shapeFromWorldPoints(kind: ShapeKind, pts: List<Offset>, closed: Boolean): Shape =
        polylineShape(kind, pts, closed)

    private fun closedShape(kind: ShapeKind, b: Bounds, corner: Float = 0f): Shape {
        return Shape(
            kind = kind,
            x = b.left,
            y = b.top,
            w = max(b.width, 1f),
            h = max(b.height, 1f),
            fill = Palette.LightFill,
            stroke = Palette.Ink,
            strokeWidth = 2.2f,
            corner = corner
        )
    }

    private fun polylineShape(kind: ShapeKind, pts: List<Offset>, closed: Boolean): Shape {
        val b = boundsOf(pts)
        val w = max(b.width, 0.001f)
        val h = max(b.height, 0.001f)
        val flat = ArrayList<Float>(pts.size * 2)
        for (p in pts) {
            flat.add((p.x - b.left) / w)
            flat.add((p.y - b.top) / h)
        }
        val isFill = kind == ShapeKind.POLYGON
        return Shape(
            kind = kind,
            x = b.left,
            y = b.top,
            w = w,
            h = h,
            fill = if (isFill) Palette.LightFill else null,
            stroke = Palette.Ink,
            strokeWidth = 2.4f,
            points = flat
        )
    }

    private fun smooth(points: List<Offset>): List<Offset> {
        if (points.size < 3) return points
        val out = ArrayList<Offset>(points.size)
        out.add(points.first())
        for (i in 1 until points.size - 1) {
            val a = points[i - 1]
            val b = points[i]
            val c = points[i + 1]
            out.add(Offset((a.x + b.x * 2f + c.x) / 4f, (a.y + b.y * 2f + c.y) / 4f))
        }
        out.add(points.last())
        return out
    }

    private fun resample(points: List<Offset>, step: Float): List<Offset> {
        if (points.size < 2 || step <= 0f) return points
        val out = ArrayList<Offset>()
        out.add(points.first())
        var prev = points.first()
        var acc = 0f
        for (i in 1 until points.size) {
            var cur = points[i]
            var d = hypot(cur.x - prev.x, cur.y - prev.y)
            var guard = 0
            while (acc + d >= step && guard < 10000) {
                guard++
                val t = (step - acc) / d
                val np = Offset(prev.x + (cur.x - prev.x) * t, prev.y + (cur.y - prev.y) * t)
                out.add(np)
                prev = np
                d = hypot(cur.x - prev.x, cur.y - prev.y)
                acc = 0f
            }
            acc += d
            prev = cur
        }
        if (out.last() != points.last()) out.add(points.last())
        return out
    }

    private fun pathLength(points: List<Offset>): Float {
        var len = 0f
        for (i in 1 until points.size) len += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        return len
    }

    private fun maxDeviation(points: List<Offset>, a: Offset, b: Offset): Float {
        var maxD = 0f
        for (i in 1 until points.size - 1) {
            val d = distToSegment(points[i].x, points[i].y, a.x, a.y, b.x, b.y)
            if (d > maxD) maxD = d
        }
        return maxD
    }

    private fun rectScore(points: List<Offset>, b: Bounds): Float {
        val tol = max(4f, max(b.width, b.height) * 0.10f)
        var near = 0
        for (p in points) {
            val dx = min(abs(p.x - b.left), abs(p.x - b.right))
            val dy = min(abs(p.y - b.top), abs(p.y - b.bottom))
            if (min(dx, dy) < tol) near++
        }
        return near.toFloat() / points.size
    }

    /**
     * Настоящий прямоугольник должен «посещать» все четыре угла bbox.
     * У круга/эллипса углы пустые, поэтому он не пройдёт эту проверку.
     */
    private fun looksLikeRect(points: List<Offset>, b: Bounds): Boolean {
        if (rectScore(points, b) < 0.78f) return false
        val diag = hypot(b.width, b.height)
        val tol = max(3f, diag * 0.11f)
        val corners = listOf(
            Offset(b.left, b.top),
            Offset(b.right, b.top),
            Offset(b.right, b.bottom),
            Offset(b.left, b.bottom)
        )
        for (c in corners) {
            var minD = Float.MAX_VALUE
            for (p in points) {
                val d = hypot(p.x - c.x, p.y - c.y)
                if (d < minD) minD = d
            }
            if (minD > tol) return false
        }
        return true
    }

    /**
     * Оценка радиуса скругления: у скруглённого угла контур не доходит до угла bbox
     * на расстояние d = r·(√2−1), значит r ≈ d·2.414. У острого угла d ≈ 0 (шум),
     * поэтому при маленьком r возвращаем 0.
     */
    private fun estimateCorner(points: List<Offset>, b: Bounds): Float {
        val corners = listOf(
            Offset(b.left, b.top),
            Offset(b.right, b.top),
            Offset(b.right, b.bottom),
            Offset(b.left, b.bottom)
        )
        var sum = 0f
        for (c in corners) {
            var minD = Float.MAX_VALUE
            for (p in points) {
                val d = hypot(p.x - c.x, p.y - c.y)
                if (d < minD) minD = d
            }
            sum += minD
        }
        val r = (sum / 4f) * 2.4142f
        val minSide = min(b.width, b.height)
        // Скругление должно быть заметным (≥8% меньшей стороны), иначе это шум.
        if (r < max(6f, minSide * 0.08f)) return 0f
        return min(r, minSide / 2f)
    }

    private fun ellipseScore(points: List<Offset>, b: Bounds): Float {
        val rx = max(b.width / 2f, 0.001f)
        val ry = max(b.height / 2f, 0.001f)
        var sum = 0f
        for (p in points) {
            val nx = (p.x - b.centerX) / rx
            val ny = (p.y - b.centerY) / ry
            sum += abs(hypot(nx, ny) - 1f)
        }
        return sum / points.size
    }

    /**
     * Считает «острые» углы контура: берём диагональные экстремумы и измеряем
     * в них угол между точками на расстоянии ~20% меньшей стороны.
     * У прямоугольника угол ≈90°, у круга ≈160° — этого достаточно,
     * чтобы отличить шумный прямоугольник от круга.
     */
    private fun sharpCornerCount(points: List<Offset>, b: Bounds): Int {
        if (points.size < 8) return 0
        val step = max(6f, min(b.width, b.height) * 0.2f)
        val dirs = listOf(
            Offset(1f, 1f),
            Offset(-1f, 1f),
            Offset(-1f, -1f),
            Offset(1f, -1f)
        )
        var sharp = 0
        for (d in dirs) {
            var idx = 0
            var best = -Float.MAX_VALUE
            for (i in points.indices) {
                val dot = points[i].x * d.x + points[i].y * d.y
                if (dot > best) {
                    best = dot
                    idx = i
                }
            }
            val p = points[idx]
            val a = walkAlong(points, idx, -1, step) ?: continue
            val c = walkAlong(points, idx, 1, step) ?: continue
            val ux = a.x - p.x
            val uy = a.y - p.y
            val vx = c.x - p.x
            val vy = c.y - p.y
            val lu = hypot(ux, uy)
            val lv = hypot(vx, vy)
            if (lu < 1f || lv < 1f) continue
            val cos = ((ux * vx + uy * vy) / (lu * lv)).coerceIn(-1f, 1f)
            if (acos(cos) * 57.2957795f <= 140f) sharp++
        }
        return sharp
    }

    /** Идёт вдоль траектории (dir = ±1) на расстояние не меньше [minDist]. */
    private fun walkAlong(points: List<Offset>, from: Int, dir: Int, minDist: Float): Offset? {
        var acc = 0f
        var i = from
        while (true) {
            val j = i + dir
            if (j < 0 || j >= points.size) return if (acc > 0f) points[i] else null
            acc += hypot(points[j].x - points[i].x, points[j].y - points[i].y)
            i = j
            if (acc >= minDist) return points[i]
        }
    }

    private fun simplifyClosed(points: List<Offset>, eps: Float): List<Offset> {
        if (points.size < 4) return points
        val loop = points + points.first()
        val simplified = rdp(loop, eps)
        return if (simplified.size > 1) simplified.dropLast(1) else simplified
    }

    private fun rdp(points: List<Offset>, eps: Float): List<Offset> {
        if (points.size < 3) return points
        val a = points.first()
        val b = points.last()
        var index = 0
        var maxD = 0f
        for (i in 1 until points.size - 1) {
            val d = distToSegment(points[i].x, points[i].y, a.x, a.y, b.x, b.y)
            if (d > maxD) {
                maxD = d
                index = i
            }
        }
        return if (maxD > eps) {
            val left = rdp(points.subList(0, index + 1), eps)
            val right = rdp(points.subList(index, points.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }
}
