package com.justdraw.wireframe.model

enum class PageTemplate(val title: String, val subtitle: String) {
    EMPTY("Пустой", "Чистый экран"),
    LOGIN("Вход", "Форма входа"),
    LIST("Список", "Поиск и список"),
    DETAILS("Детали", "Картинка, текст, кнопка"),
    PROFILE("Профиль", "Аватар и строки"),
    SETTINGS("Настройки", "Переключатели")
}

/**
 * Локальные шаблоны экранов (без сети). Координаты заданы под 390×844
 * и масштабируются под размер страницы.
 */
fun buildTemplateShapes(template: PageTemplate, pageW: Float, pageH: Float): List<Shape> {
    if (template == PageTemplate.EMPTY) return emptyList()
    val sx = pageW / 390f
    val sy = pageH / 844f
    val out = ArrayList<Shape>()

    fun add(
        kind: ShapeKind,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        overrides: (Shape) -> Shape = { it }
    ) {
        val base = makeShape(kind, x * sx, y * sy, w * sx, h * sy)
        out.add(overrides(base))
    }

    fun text(
        value: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        size: Float,
        color: Int = Palette.Ink
    ) {
        add(ShapeKind.TEXT, x, y, w, h) {
            it.copy(text = value, fontSize = size * sx, fill = color, stroke = null)
        }
    }

    fun input(value: String, x: Float, y: Float, w: Float, h: Float) {
        add(ShapeKind.INPUT, x, y, w, h) {
            it.copy(text = value, corner = 10f * sx, fontSize = 14f * sx)
        }
    }

    fun button(
        value: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        fill: Int = Palette.Ink,
        corner: Float = 12f
    ) {
        add(ShapeKind.BUTTON, x, y, w, h) {
            it.copy(
                text = value,
                fill = fill,
                corner = corner * sx,
                fontSize = 15f * sx
            )
        }
    }

    fun cardRect(x: Float, y: Float, w: Float, h: Float, fill: Int = Palette.White, corner: Float = 12f) {
        add(ShapeKind.RECT, x, y, w, h) {
            it.copy(
                fill = fill,
                stroke = Palette.Soft,
                strokeWidth = 1.2f,
                corner = corner * sx
            )
        }
    }

    fun toggle(x: Float, y: Float, on: Boolean) {
        add(ShapeKind.TOGGLE, x, y, 44f, 28f) {
            it.copy(fill = if (on) Palette.Green else Palette.MidGray, corner = 14f * sx)
        }
    }

    when (template) {
        PageTemplate.EMPTY -> Unit

        PageTemplate.LOGIN -> {
            add(ShapeKind.RECT, 155f, 96f, 80f, 80f) {
                it.copy(fill = Palette.LightFill, stroke = Palette.Ink, strokeWidth = 2f, corner = 24f * sx)
            }
            text("Вход", 28f, 216f, 334f, 42f, 28f)
            text("Войдите, чтобы продолжить", 28f, 262f, 334f, 24f, 15f, Palette.GrayText)
            input("Email", 28f, 320f, 334f, 52f)
            input("Пароль", 28f, 386f, 334f, 52f)
            text("Забыли пароль?", 28f, 450f, 334f, 22f, 13f, Palette.Blue)
            button("Войти", 28f, 492f, 334f, 52f)
            add(ShapeKind.DIVIDER, 28f, 574f, 334f, 1.5f) { it.copy(fill = Palette.Soft) }
            text("Нет аккаунта? Регистрация", 28f, 594f, 334f, 22f, 14f, Palette.GrayText)
        }

        PageTemplate.LIST -> {
            text("Список", 20f, 44f, 250f, 40f, 28f)
            input("Поиск", 20f, 98f, 350f, 46f)
            for (i in 0 until 6) {
                val y = 164f + i * 72f
                add(ShapeKind.LIST_ITEM, 20f, y, 350f, 64f) {
                    it.copy(corner = 10f * sx, stroke = Palette.Soft, strokeWidth = 1.2f, fill = Palette.White)
                }
            }
            add(ShapeKind.NAVBAR, 0f, 788f, 390f, 56f) { it.copy(stroke = Palette.Soft) }
        }

        PageTemplate.DETAILS -> {
            add(ShapeKind.NAVBAR, 0f, 0f, 390f, 56f) { it.copy(stroke = Palette.Soft) }
            add(ShapeKind.IMAGE, 20f, 76f, 350f, 210f) {
                it.copy(fill = Palette.LightFill, stroke = Palette.MidGray, strokeWidth = 1.5f, corner = 12f * sx)
            }
            text("Заголовок экрана", 20f, 306f, 350f, 36f, 26f)
            text("Короткое описание того, что находится на экране", 20f, 350f, 350f, 70f, 15f, Palette.GrayText)
            add(ShapeKind.DIVIDER, 20f, 438f, 350f, 1.5f) { it.copy(fill = Palette.Soft) }
            text("Описание", 20f, 454f, 350f, 26f, 18f)
            text("Основной текст с подробностями. Долгое нажатие — переименование или правка.", 20f, 488f, 350f, 80f, 15f, Palette.GrayText)
            button("Продолжить", 20f, 700f, 350f, 52f)
            text("Подробнее", 20f, 764f, 350f, 22f, 15f, Palette.Blue)
        }

        PageTemplate.PROFILE -> {
            add(ShapeKind.AVATAR, 163f, 72f, 64f, 64f) { it.copy(fill = Palette.Soft, stroke = null) }
            text("Имя Фамилия", 20f, 152f, 350f, 32f, 22f)
            text("@username", 20f, 188f, 350f, 22f, 14f, Palette.GrayText)
            for (i in 0 until 3) {
                cardRect(20f + i * 118f, 230f, 110f, 64f, fill = Palette.LightFill)
            }
            for (i in 0 until 4) {
                add(ShapeKind.LIST_ITEM, 20f, 322f + i * 68f, 350f, 60f) {
                    it.copy(corner = 10f * sx, stroke = Palette.Soft, strokeWidth = 1.2f, fill = Palette.White)
                }
            }
            add(ShapeKind.NAVBAR, 0f, 788f, 390f, 56f) { it.copy(stroke = Palette.Soft) }
        }

        PageTemplate.SETTINGS -> {
            text("Настройки", 20f, 44f, 350f, 40f, 28f)
            val labels = listOf("Уведомления", "Тёмная тема", "Автосохранение", "Звук", "Приватность")
            for (i in labels.indices) {
                val y = 110f + i * 76f
                cardRect(20f, y, 350f, 64f)
                text(labels[i], 36f, y + 20f, 230f, 28f, 16f)
                if (i < 3) toggle(312f, y + 18f, on = i == 0)
            }
            button("Выйти", 20f, 700f, 350f, 52f, fill = Palette.Red)
        }
    }
    return out
}
