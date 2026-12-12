package com.justdraw.wireframe.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.justdraw.wireframe.model.Bounds
import com.justdraw.wireframe.model.Handle
import com.justdraw.wireframe.model.Shape

fun screenRect(shape: Shape, scale: Float, offset: Offset): Rect {
    return Rect(
        left = offset.x + shape.x * scale,
        top = offset.y + shape.y * scale,
        right = offset.x + shape.right * scale,
        bottom = offset.y + shape.bottom * scale
    )
}

fun screenRect(b: Bounds, scale: Float, offset: Offset): Rect {
    return Rect(
        left = offset.x + b.left * scale,
        top = offset.y + b.top * scale,
        right = offset.x + b.right * scale,
        bottom = offset.y + b.bottom * scale
    )
}

fun handlePoints(r: Rect): List<Pair<Handle, Offset>> {
    val cx = r.center.x
    val cy = r.center.y
    return listOf(
        Handle.TL to Offset(r.left, r.top),
        Handle.T to Offset(cx, r.top),
        Handle.TR to Offset(r.right, r.top),
        Handle.R to Offset(r.right, cy),
        Handle.BR to Offset(r.right, r.bottom),
        Handle.B to Offset(cx, r.bottom),
        Handle.BL to Offset(r.left, r.bottom),
        Handle.L to Offset(r.left, cy)
    )
}

fun fitScaleFor(pageW: Float, pageH: Float, view: Size, padding: Float = 0.94f): Float {
    if (pageW <= 0f || pageH <= 0f || view.width <= 0f || view.height <= 0f) return 1f
    return minOf(view.width * padding / pageW, view.height * padding / pageH).coerceAtLeast(0.2f)
}

fun pageOffsetFor(pageW: Float, pageH: Float, view: Size, scale: Float): Offset {
    return Offset((view.width - pageW * scale) / 2f, (view.height - pageH * scale) / 2f)
}
