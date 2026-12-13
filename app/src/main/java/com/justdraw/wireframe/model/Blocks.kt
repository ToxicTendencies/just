package com.justdraw.wireframe.model

import kotlin.math.max

data class BlockDef(
    val kind: ShapeKind,
    val label: String,
    val w: Float,
    val h: Float,
    val fontSize: Float = 18f,
    val text: String = "",
    val corner: Float = 0f
)

val BlockDefs = listOf(
    BlockDef(ShapeKind.RECT, "Прямоугольник", 180f, 120f),
    BlockDef(ShapeKind.RECT, "Круг", 140f, 140f, corner = 70f),
    BlockDef(ShapeKind.RECT, "Скруглённый", 180f, 120f, corner = 16f),
    BlockDef(ShapeKind.LINE, "Линия", 200f, 1f),
    BlockDef(ShapeKind.TEXT, "Заголовок", 260f, 38f, fontSize = 30f, text = "Заголовок"),
    BlockDef(ShapeKind.TEXT, "Подзаголовок", 220f, 30f, fontSize = 22f, text = "Подзаголовок"),
    BlockDef(ShapeKind.TEXT, "Текст", 160f, 26f, fontSize = 18f, text = "Текст"),
    BlockDef(ShapeKind.TEXT, "Абзац", 280f, 84f, fontSize = 15f, text = "Текст абзаца"),
    BlockDef(ShapeKind.BUTTON, "Кнопка", 168f, 46f),
    BlockDef(ShapeKind.INPUT, "Поле ввода", 280f, 46f),
    BlockDef(ShapeKind.CHECKBOX, "Чекбокс", 170f, 26f),
    BlockDef(ShapeKind.TOGGLE, "Переключатель", 48f, 28f),
    BlockDef(ShapeKind.IMAGE, "Фото", 200f, 140f),
    BlockDef(ShapeKind.AVATAR, "Аватар", 56f, 56f),
    BlockDef(ShapeKind.CARD, "Карточка", 240f, 160f),
    BlockDef(ShapeKind.LIST_ITEM, "Элемент списка", 300f, 64f),
    BlockDef(ShapeKind.NAVBAR, "Навбар", 330f, 56f),
    BlockDef(ShapeKind.DIVIDER, "Разделитель", 260f, 2f)
)

fun defaultTextFor(kind: ShapeKind): String = when (kind) {
    ShapeKind.TEXT -> "Текст"
    ShapeKind.BUTTON -> "Кнопка"
    ShapeKind.INPUT -> "Поле ввода"
    ShapeKind.CHECKBOX -> "Чекбокс"
    else -> ""
}

fun makeShape(
    kind: ShapeKind,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    overrides: (Shape) -> Shape = { it }
): Shape {
    val base = when (kind) {
        ShapeKind.RECT, ShapeKind.ELLIPSE, ShapeKind.POLYGON ->
            Shape(kind = kind, x = x, y = y, w = w, h = h, fill = Palette.LightFill, stroke = Palette.Ink, strokeWidth = 2f, corner = 0f)

        ShapeKind.LINE ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, stroke = Palette.Ink, strokeWidth = 2.4f,
                points = listOf(0f, 0.5f, 1f, 0.5f)
            )

        ShapeKind.FREEHAND ->
            Shape(kind = kind, x = x, y = y, w = w, h = h, stroke = Palette.Ink, strokeWidth = 2.4f)

        ShapeKind.TEXT ->
            Shape(kind = kind, x = x, y = y, w = w, h = h, fill = Palette.Ink, stroke = null, text = "Текст", fontSize = 18f)

        ShapeKind.BUTTON ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.Ink, stroke = null,
                corner = 10f, text = "Кнопка", fontSize = 15f
            )

        ShapeKind.INPUT ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.White, stroke = Palette.MidGray,
                strokeWidth = 1.5f, corner = 6f, text = "Поле ввода", fontSize = 14f
            )

        ShapeKind.CHECKBOX ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.White, stroke = Palette.Ink,
                strokeWidth = 1.6f, corner = 3f, text = "Чекбокс", fontSize = 14f
            )

        ShapeKind.TOGGLE ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.MidGray, stroke = null,
                corner = h / 2f, fontSize = 0f
            )

        ShapeKind.IMAGE ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.LightFill, stroke = Palette.MidGray,
                strokeWidth = 1.5f, corner = 0f
            )

        ShapeKind.AVATAR ->
            Shape(kind = kind, x = x, y = y, w = w, h = h, fill = Palette.Soft, stroke = null, corner = w / 2f)

        ShapeKind.CARD ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.White, stroke = Palette.Soft,
                strokeWidth = 1.5f, corner = 12f
            )

        ShapeKind.LIST_ITEM ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.White, stroke = Palette.Soft,
                strokeWidth = 1.2f, corner = 0f
            )

        ShapeKind.NAVBAR ->
            Shape(
                kind = kind, x = x, y = y, w = w, h = h, fill = Palette.White, stroke = Palette.Soft,
                strokeWidth = 1.2f, corner = 0f
            )

        ShapeKind.DIVIDER ->
            Shape(kind = kind, x = x, y = y, w = w, h = h, fill = Palette.MidGray, stroke = null)
    }
    return overrides(base)
}

fun placeShape(def: BlockDef, centerX: Float, centerY: Float, pageW: Float, pageH: Float): Shape {
    val w = def.w
    val h = def.h
    val minX = 8f
    val minY = 8f
    val maxX = max(minX, pageW - w - 8f)
    val maxY = max(minY, pageH - h - 8f)
    val x = (centerX - w / 2f).coerceIn(minX, maxX)
    val y = (centerY - h / 2f).coerceIn(minY, maxY)
    val shape = makeShape(def.kind, x, y, w, h)
    val withCorner = if (def.corner > 0f) {
        shape.copy(corner = def.corner.coerceIn(0f, minOf(w, h) / 2f))
    } else {
        shape
    }
    return if (def.kind == ShapeKind.TEXT) {
        withCorner.copy(fontSize = def.fontSize, text = def.text.ifBlank { "Текст" })
    } else {
        withCorner
    }
}
