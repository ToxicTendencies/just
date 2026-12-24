package com.justdraw.wireframe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.AlignMode
import com.justdraw.wireframe.EditorUi
import com.justdraw.wireframe.EditorViewModel
import com.justdraw.wireframe.model.BlockDef
import com.justdraw.wireframe.model.BlockDefs
import com.justdraw.wireframe.model.GroupInfo
import com.justdraw.wireframe.model.Page
import com.justdraw.wireframe.model.Palette
import com.justdraw.wireframe.model.Shape
import com.justdraw.wireframe.model.ShapeKind
import com.justdraw.wireframe.model.boundsOfShapes
import com.justdraw.wireframe.model.makeShape
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocksSheet(
    measurer: androidx.compose.ui.text.TextMeasurer,
    onPick: (BlockDef) -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("justdraw", 0) }
    var query by remember { mutableStateOf("") }
    var keepOpen by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("Все") }
    var recent by remember {
        mutableStateOf(
            prefs.getString("recent_blocks", "")?.split("\u0001")?.filter { it.isNotBlank() } ?: emptyList()
        )
    }
    fun rememberRecent(label: String) {
        val updated = (listOf(label) + recent.filter { it != label }).take(6)
        recent = updated
        prefs.edit().putString("recent_blocks", updated.joinToString("\u0001")).apply()
    }
    val categories = listOf("Все", "Базовое", "Текст", "Ввод", "Списки", "Навигация", "Медиа")
    fun catFor(def: BlockDef): String = when (def.kind) {
        ShapeKind.RECT, ShapeKind.LINE -> "Базовое"
        ShapeKind.TEXT -> "Текст"
        ShapeKind.BUTTON, ShapeKind.INPUT, ShapeKind.CHECKBOX, ShapeKind.TOGGLE -> "Ввод"
        ShapeKind.CARD, ShapeKind.LIST_ITEM, ShapeKind.DIVIDER -> "Списки"
        ShapeKind.NAVBAR -> "Навигация"
        ShapeKind.IMAGE, ShapeKind.AVATAR -> "Медиа"
        else -> "Базовое"
    }
    val filtered = BlockDefs.filter { def ->
        (category == "Все" || catFor(def) == category) &&
            (query.isBlank() || def.label.contains(query, ignoreCase = true))
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text("Библиотека блоков", style = MaterialTheme.typography.titleMedium)
            Text(
                "Нажмите — блок появится на холсте. Можно включить мульти-вставку.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск блока") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { c ->
                    SmallChip(c, selected = category == c) { category = c }
                }
            }
            if (recent.isNotEmpty() && query.isBlank() && category == "Все") {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Недавние:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    recent.forEach { label ->
                        val def = BlockDefs.firstOrNull { it.label == label } ?: return@forEach
                        SmallChip(label, selected = false) {
                            if (def.kind == ShapeKind.IMAGE) {
                                onDismiss()
                                onPickImage()
                            } else {
                                rememberRecent(def.label)
                                onPick(def)
                                if (!keepOpen) onDismiss()
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ставить несколько", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Switch(checked = keepOpen, onCheckedChange = { keepOpen = it })
            }
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.heightIn(max = 430.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered) { def ->
                    BlockTile(def, measurer) {
                        if (def.kind == ShapeKind.IMAGE) {
                            onDismiss()
                            onPickImage()
                        } else {
                            rememberRecent(def.label)
                            onPick(def)
                            if (!keepOpen) onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockTile(def: BlockDef, measurer: androidx.compose.ui.text.TextMeasurer, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.size(width = 72.dp, height = 44.dp)) {
            val previewH = max(def.h, 8f)
            val scale = min((size.width - 8f) / def.w, (size.height - 6f) / previewH)
            var s = makeShape(def.kind, 0f, 0f, def.w, previewH)
            if (def.kind == ShapeKind.TEXT) {
                s = s.copy(fontSize = (def.fontSize * 0.5f).coerceAtLeast(6f), text = def.text.ifBlank { "Текст" })
            }
            if (def.corner > 0f) {
                s = s.copy(corner = def.corner.coerceIn(0f, minOf(def.w, previewH) / 2f))
            }
            val tx = (size.width - def.w * scale) / 2f
            val ty = (size.height - previewH * scale) / 2f
            withTransform({
                translate(tx, ty)
                scale(scale, scale, Offset.Zero)
            }) {
                drawShape(s, measurer)
            }
        }
        Text(
            def.label,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun shapeName(kind: ShapeKind): String = when (kind) {
    ShapeKind.RECT -> "Прямоугольник"
    ShapeKind.ELLIPSE -> "Эллипс"
    ShapeKind.LINE -> "Линия"
    ShapeKind.POLYGON -> "Многоугольник"
    ShapeKind.FREEHAND -> "Рисунок"
    ShapeKind.TEXT -> "Текст"
    ShapeKind.BUTTON -> "Кнопка"
    ShapeKind.INPUT -> "Поле ввода"
    ShapeKind.CHECKBOX -> "Чекбокс"
    ShapeKind.TOGGLE -> "Переключатель"
    ShapeKind.IMAGE -> "Изображение"
    ShapeKind.AVATAR -> "Аватар"
    ShapeKind.CARD -> "Карточка"
    ShapeKind.LIST_ITEM -> "Элемент списка"
    ShapeKind.NAVBAR -> "Навбар"
    ShapeKind.DIVIDER -> "Разделитель"
}

private fun supportsFill(kind: ShapeKind): Boolean = when (kind) {
    ShapeKind.LINE, ShapeKind.FREEHAND, ShapeKind.LIST_ITEM, ShapeKind.NAVBAR -> false
    else -> true
}

private fun supportsStroke(kind: ShapeKind): Boolean = when (kind) {
    ShapeKind.TEXT, ShapeKind.DIVIDER -> false
    else -> true
}

private fun supportsText(kind: ShapeKind): Boolean = when (kind) {
    ShapeKind.TEXT, ShapeKind.BUTTON, ShapeKind.INPUT, ShapeKind.CHECKBOX -> true
    else -> false
}

private fun supportsCorner(kind: ShapeKind): Boolean = when (kind) {
    ShapeKind.RECT, ShapeKind.BUTTON, ShapeKind.INPUT, ShapeKind.IMAGE, ShapeKind.CARD, ShapeKind.CHECKBOX, ShapeKind.POLYGON -> true
    else -> false
}

private fun pluralShapes(n: Int): String {
    val mod10 = n % 10
    val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> "фигура"
        mod10 in 2..4 && mod100 !in 12..14 -> "фигуры"
        else -> "фигур"
    }
}

// ---------------- Свойства ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesSheet(
    vm: EditorViewModel,
    ui: EditorUi,
    onReplaceImage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val shapes = ui.selectedShapes()
    val selectionKey = shapes.joinToString(",") { it.id }
    ModalBottomSheet(
        onDismissRequest = {
            vm.endLive()
            onDismiss()
        }
    ) {
        if (shapes.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                Text("Фигура не выбрана")
            }
        } else {
            key(selectionKey) {
                PropertiesContent(vm, ui, shapes, onReplaceImage, onDone = {
                    vm.endLive()
                    onDismiss()
                })
            }
        }
    }
}

@Composable
private fun PropertiesContent(
    vm: EditorViewModel,
    ui: EditorUi,
    shapes: List<Shape>,
    onReplaceImage: (String) -> Unit,
    onDone: () -> Unit
) {
    val single = shapes.singleOrNull()
    val bounds = boundsOfShapes(shapes) ?: return
    var pickerFor by remember { mutableStateOf<String?>(null) }

    val fillCommon = shapes.map { it.fill }.distinct().singleOrNull()
    val strokeCommon = shapes.map { it.stroke }.distinct().singleOrNull()
    val strokeWidthCommon = shapes.map { it.strokeWidth }.distinct().singleOrNull() ?: shapes.first().strokeWidth
    val cornerCommon = shapes.map { it.corner }.distinct().singleOrNull() ?: 0f
    val opacityCommon = shapes.map { it.opacity }.distinct().singleOrNull() ?: shapes.first().opacity

    val anyFill = shapes.any { supportsFill(it.kind) }
    val anyStroke = shapes.any { supportsStroke(it.kind) }
    val anyCorner = shapes.any { supportsCorner(it.kind) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        SheetHeader(
            title = if (single != null) shapeName(single.kind) else "${shapes.size} ${pluralShapes(shapes.size)}",
            subtitle = when {
                single?.group != null -> "В группе"
                single == null -> "Общие свойства"
                else -> null
            },
            onDone = onDone
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField(
                label = "X",
                value = bounds.left,
                onChange = { v -> vm.setBoundsX(v) },
                modifier = Modifier.weight(1f),
                onFinish = { vm.endLive() }
            )
            NumField(
                label = "Y",
                value = bounds.top,
                onChange = { v -> vm.setBoundsY(v) },
                modifier = Modifier.weight(1f),
                onFinish = { vm.endLive() }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField(
                label = "Ширина",
                value = bounds.width,
                onChange = { v -> vm.setBoundsW(v) },
                modifier = Modifier.weight(1f),
                min = 1f,
                onFinish = { vm.endLive() }
            )
            NumField(
                label = "Высота",
                value = bounds.height,
                onChange = { v -> vm.setBoundsH(v) },
                modifier = Modifier.weight(1f),
                min = 1f,
                onFinish = { vm.endLive() }
            )
        }

        if (anyCorner) {
            Spacer(Modifier.height(12.dp))
            LabeledSlider(
                label = "Скругление",
                value = cornerCommon,
                range = 0f..max(1f, min(bounds.width, bounds.height) / 2f),
                onChange = { v -> vm.updateSelectionLive { it.copy(corner = v) } },
                onFinished = { vm.endLive() }
            )
        }

        if (anyFill) {
            Spacer(Modifier.height(14.dp))
            Text("Заливка", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            SwatchRow(
                selected = fillCommon,
                allowNone = true,
                custom = ui.customColors,
                onPick = { color -> vm.updateSelectionCommit { it.copy(fill = color) } },
                onCustom = { pickerFor = "fill" }
            )
        }

        if (anyStroke) {
            Spacer(Modifier.height(14.dp))
            Text("Обводка", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            SwatchRow(
                selected = strokeCommon,
                allowNone = true,
                custom = ui.customColors,
                onPick = { color -> vm.updateSelectionCommit { it.copy(stroke = color) } },
                onCustom = { pickerFor = "stroke" }
            )
            Spacer(Modifier.height(8.dp))
            LabeledSlider(
                label = "Толщина",
                value = strokeWidthCommon,
                range = 0.5f..10f,
                onChange = { v -> vm.updateSelectionLive { it.copy(strokeWidth = v) } },
                onFinished = { vm.endLive() }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallChip("1", abs(strokeWidthCommon - 1f) < 0.2f) { vm.updateSelectionCommit { it.copy(strokeWidth = 1f) } }
                SmallChip("2", abs(strokeWidthCommon - 2f) < 0.2f) { vm.updateSelectionCommit { it.copy(strokeWidth = 2f) } }
                SmallChip("4", abs(strokeWidthCommon - 4f) < 0.2f) { vm.updateSelectionCommit { it.copy(strokeWidth = 4f) } }
                SmallChip("8", abs(strokeWidthCommon - 8f) < 0.2f) { vm.updateSelectionCommit { it.copy(strokeWidth = 8f) } }
            }
        }

        if (single != null && supportsText(single.kind)) {
            Spacer(Modifier.height(10.dp))
            var text by remember(single.id) { mutableStateOf(single.text) }
            OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = v
                    vm.updateSelectionLive { it.copy(text = v) }
                },
                label = { Text("Текст") },
                singleLine = false,
                minLines = 1,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SmallChip("Заголовок", abs(single.fontSize - 30f) < 1f) { vm.updateSelectionCommit { it.copy(fontSize = 30f) } }
                SmallChip("Подзаголовок", abs(single.fontSize - 22f) < 1f) { vm.updateSelectionCommit { it.copy(fontSize = 22f) } }
                SmallChip("Текст", abs(single.fontSize - 16f) < 1f) { vm.updateSelectionCommit { it.copy(fontSize = 16f) } }
                SmallChip("Подпись", abs(single.fontSize - 12f) < 1f) { vm.updateSelectionCommit { it.copy(fontSize = 12f) } }
            }
            TextButton(onClick = { vm.endLive() }) { Text("Готово") }
        }

        Spacer(Modifier.height(10.dp))
        LabeledSlider(
            label = "Прозрачность",
            value = opacityCommon,
            range = 0.1f..1f,
            onChange = { v -> vm.updateSelectionLive { it.copy(opacity = v) } },
            onFinished = { vm.endLive() }
        )

        if (single != null && single.kind == ShapeKind.IMAGE) {
            Spacer(Modifier.height(14.dp))
            Text("Фото", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onReplaceImage(single.id) }) { Text("Заменить фото") }
            }
            LabeledSlider(
                label = "Масштаб",
                value = single.imageScale,
                range = 1f..4f,
                onChange = { v -> vm.setImageCrop(v, single.imageOffsetX, single.imageOffsetY) },
                onFinished = { vm.endLive() }
            )
            LabeledSlider(
                label = "Сдвиг по X",
                value = single.imageOffsetX,
                range = -1f..1f,
                onChange = { v -> vm.setImageCrop(single.imageScale, v, single.imageOffsetY) },
                onFinished = { vm.endLive() }
            )
            LabeledSlider(
                label = "Сдвиг по Y",
                value = single.imageOffsetY,
                range = -1f..1f,
                onChange = { v -> vm.setImageCrop(single.imageScale, single.imageOffsetX, v) },
                onFinished = { vm.endLive() }
            )
            Text(
                "Масштаб и сдвиг обрезают фото внутри блока",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ActionChip("Копия") { vm.duplicateSelected() }
            ActionChip("Выше") { vm.bringForward() }
            ActionChip("Ниже") { vm.sendBackward() }
            ActionChip("На передний") { vm.bringToFront() }
            ActionChip("Назад") { vm.sendToBack() }
            ActionChip("Удалить", destructive = true) {
                vm.deleteSelected()
                vm.endLive()
                onDone()
            }
        }

        if (shapes.size > 1 || shapes.any { it.group != null }) {
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (shapes.size > 1) {
                    ActionChip("Группировать") { vm.groupSelection() }
                }
                if (shapes.any { it.group != null }) {
                    ActionChip("Разгруппировать") { vm.ungroupSelection() }
                }
            }
        }

        if (shapes.size > 1) {
            Spacer(Modifier.height(10.dp))
            Text("Выравнивание", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallChip("Слева", false) { vm.alignSelection(AlignMode.LEFT) }
                SmallChip("По центру", false) { vm.alignSelection(AlignMode.CENTER_H) }
                SmallChip("Справа", false) { vm.alignSelection(AlignMode.RIGHT) }
                SmallChip("Сверху", false) { vm.alignSelection(AlignMode.TOP) }
                SmallChip("По середине", false) { vm.alignSelection(AlignMode.CENTER_V) }
                SmallChip("Снизу", false) { vm.alignSelection(AlignMode.BOTTOM) }
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    pickerFor?.let { target ->
        ColorPickerDialog(
            initial = (if (target == "fill") fillCommon else strokeCommon) ?: Palette.Ink,
            allowNone = true,
            onDismiss = { pickerFor = null },
            onPick = { color ->
                if (color != null) vm.addCustomColor(color)
                vm.updateSelectionCommit {
                    if (target == "fill") it.copy(fill = color) else it.copy(stroke = color)
                }
                pickerFor = null
            }
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
        Text(fmtNumber(value), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = onChange,
        valueRange = range,
        onValueChangeFinished = onFinished
    )
}

@Composable
private fun ActionChip(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
    }
}

// ---------------- Слои ----------------

private data class LayerItem(
    val group: GroupInfo? = null,
    val shape: Shape? = null,
    val depth: Int = 0
)

private fun groupDescendantIds(page: Page, groupId: String): Set<String> {
    val out = HashSet<String>()
    val queue = ArrayDeque<String>()
    queue.add(groupId)
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        if (!out.add(id)) continue
        page.groups.filter { it.parent == id }.forEach { queue.add(it.id) }
    }
    return out
}

private fun shapesOfGroup(page: Page, groupId: String): List<Shape> {
    val ids = groupDescendantIds(page, groupId)
    return page.shapes.filter { it.group != null && it.group in ids }
}

/** Можно ли сгруппировать текущее выделение (нельзя, если это уже ровно одна группа). */
fun EditorUi.canGroupSelection(): Boolean {
    if (selection.size < 2) return false
    val page = doc.page()
    for (g in page.groups) {
        val ids = shapesOfGroup(page, g.id).filter { !it.hidden }.mapTo(HashSet()) { it.id }
        if (ids.isNotEmpty() && ids.size == selection.size && selection.containsAll(ids)) return false
    }
    return true
}

private fun buildLayerTree(page: Page): List<LayerItem> {
    val groupsById = page.groups.associateBy { it.id }
    fun subGroups(gid: String): List<GroupInfo> = page.groups.filter { it.parent == gid }
    fun groupZ(gid: String): Int {
        val ids = groupDescendantIds(page, gid)
        return page.shapes.indexOfLast { it.group != null && it.group in ids }
    }
    fun shapeZ(s: Shape): Int = page.shapes.indexOf(s)

    val result = ArrayList<LayerItem>()

    fun emitGroup(g: GroupInfo, depth: Int) {
        result.add(LayerItem(group = g, depth = depth))
        if (g.collapsed) return
        data class Child(val z: Int, val group: GroupInfo?, val shape: Shape?)
        val children = ArrayList<Child>()
        subGroups(g.id).forEach { children.add(Child(groupZ(it.id), it, null)) }
        page.shapes.filter { it.group == g.id }.forEach { children.add(Child(shapeZ(it), null, it)) }
        children.sortByDescending { it.z }
        for (c in children) {
            if (c.group != null) emitGroup(c.group, depth + 1)
            else c.shape?.let { result.add(LayerItem(shape = it, depth = depth + 1)) }
        }
    }

    data class Top(val z: Int, val group: GroupInfo?, val shape: Shape?)
    val tops = ArrayList<Top>()
    page.groups
        .filter { it.parent == null || groupsById[it.parent] == null }
        .forEach { tops.add(Top(groupZ(it.id), it, null)) }
    page.shapes
        .filter { it.group == null || groupsById[it.group] == null }
        .forEach { tops.add(Top(shapeZ(it), null, it)) }
    tops.sortByDescending { it.z }
    for (t in tops) {
        if (t.group != null) emitGroup(t.group, 0)
        else t.shape?.let { result.add(LayerItem(shape = it, depth = 0)) }
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LayersSheet(
    vm: EditorViewModel,
    ui: EditorUi,
    onDismiss: () -> Unit
) {
    val page = ui.doc.page()
    var multi by remember { mutableStateOf(false) }
    var renameGroup by remember { mutableStateOf<GroupInfo?>(null) }
    val tree = remember(page) { buildLayerTree(page) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp)
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                SheetHeader(
                    title = "Слои",
                    subtitle = "Верх списка — передний план. Долгое нажатие на группу — переименовать",
                    onDone = onDismiss
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmallChip("Выбрать всё", false) { vm.selectAll() }
                    SmallChip(if (multi) "Мультивыбор ✓" else "Мультивыбор", multi) { multi = !multi }
                    if (ui.canGroupSelection()) {
                        SmallChip("Группировать", false) { vm.groupSelection() }
                    }
                    if (ui.selectedGroup != null) {
                        SmallChip("Разгруппировать", false) { vm.ungroupSelection() }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (page.shapes.isEmpty() && page.groups.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("На этом экране пока нет фигур", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.heightIn(max = 430.dp)) {
                    items(tree, key = { it.group?.id ?: it.shape?.id ?: "row" }) { item ->
                        val g = item.group
                        if (g != null) {
                            val members = shapesOfGroup(page, g.id)
                            val hidden = members.isNotEmpty() && members.all { it.hidden }
                            val locked = members.isNotEmpty() && members.all { it.locked }
                            val selected = members.any { !it.hidden } && members.all { it.hidden || it.id in ui.selection }
                            val hasChildren = page.groups.any { it.parent == g.id } || page.shapes.any { it.group == g.id }
                            GroupRow(
                                group = g,
                                depth = item.depth,
                                selected = selected,
                                hidden = hidden,
                                locked = locked,
                                hasChildren = hasChildren,
                                onToggle = {
                                    if (multi) vm.toggleGroupSelection(g.id) else vm.selectGroup(g.id)
                                },
                                onExpand = { vm.setGroupCollapsed(g.id, !g.collapsed) },
                                onRename = { renameGroup = g },
                                onHidden = { vm.setGroupHidden(g.id, !hidden) },
                                onLocked = { vm.setGroupLocked(g.id, !locked) },
                                onUp = { vm.moveGroup(g.id, 1) },
                                onDown = { vm.moveGroup(g.id, -1) }
                            )
                        } else {
                            val shape = item.shape ?: return@items
                            LayerRow(
                                shape = shape,
                                depth = item.depth,
                                selected = shape.id in ui.selection,
                                canMoveUp = page.shapes.lastOrNull()?.id != shape.id,
                                canMoveDown = page.shapes.firstOrNull()?.id != shape.id,
                                onSelect = { if (multi) vm.toggleSelectionExact(shape.id) else vm.selectExact(shape.id) },
                                onHidden = { vm.setHidden(shape.id, !shape.hidden) },
                                onLocked = { vm.setLocked(shape.id, !shape.locked) },
                                onUp = { vm.moveShape(shape.id, 1) },
                                onDown = { vm.moveShape(shape.id, -1) }
                            )
                        }
                    }
                }
            }
        }
    }

    renameGroup?.let { g ->
        TextInputDialog(
            title = "Имя группы",
            label = "Группа",
            initial = g.name,
            onDismiss = { renameGroup = null },
            onConfirm = { name ->
                vm.renameGroup(g.id, name)
                renameGroup = null
            }
        )
    }
}

/**
 * Слои в полноэкранном режиме: компактная полоска с быстрыми действиями.
 * Нажатие на заголовок разворачивает её в боковую панель (как в Figma/Illustrator).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ZenLayersPanel(
    vm: EditorViewModel,
    ui: EditorUi,
    expanded: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val page = ui.doc.page()
    val tree = remember(page) { buildLayerTree(page) }
    var multi by remember { mutableStateOf(false) }
    var renameGroup by remember { mutableStateOf<GroupInfo?>(null) }
    val shape = if (expanded) RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
    else RoundedCornerShape(12.dp)

    Column(
        modifier
            .width(if (expanded) 248.dp else 152.dp)
            .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
            .shadow(10.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { if (expanded) onCollapse() else onExpand() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                LayersIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (expanded) "Слои" else "Слои (${tree.size})",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                if (expanded) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowLeft,
                contentDescription = if (expanded) "Свернуть слои" else "Развернуть слои",
                modifier = Modifier.size(18.dp)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        if (expanded) {
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmallChip("Всё", false) { vm.selectAll() }
                SmallChip(if (multi) "Мульти ✓" else "Мульти", multi) { multi = !multi }
                if (ui.canGroupSelection()) SmallChip("Группа", false) { vm.groupSelection() }
                if (ui.selectedGroup != null) SmallChip("Разгрупп.", false) { vm.ungroupSelection() }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        }

        if (page.shapes.isEmpty() && page.groups.isEmpty()) {
            Text(
                "Пусто",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
            )
        } else if (expanded) {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 4.dp)) {
                items(tree, key = { it.group?.id ?: it.shape?.id ?: "row" }) { item ->
                    val g = item.group
                    if (g != null) {
                        val members = shapesOfGroup(page, g.id)
                        val hidden = members.isNotEmpty() && members.all { it.hidden }
                        val locked = members.isNotEmpty() && members.all { it.locked }
                        val selected = members.any { !it.hidden } && members.all { it.hidden || it.id in ui.selection }
                        val hasChildren = page.groups.any { it.parent == g.id } || page.shapes.any { it.group == g.id }
                        GroupRow(
                            group = g,
                            depth = item.depth,
                            selected = selected,
                            hidden = hidden,
                            locked = locked,
                            hasChildren = hasChildren,
                            onToggle = {
                                if (multi) vm.toggleGroupSelection(g.id) else vm.selectGroup(g.id)
                            },
                            onExpand = { vm.setGroupCollapsed(g.id, !g.collapsed) },
                            onRename = { renameGroup = g },
                            onHidden = { vm.setGroupHidden(g.id, !hidden) },
                            onLocked = { vm.setGroupLocked(g.id, !locked) },
                            onUp = { vm.moveGroup(g.id, 1) },
                            onDown = { vm.moveGroup(g.id, -1) }
                        )
                    } else {
                        val s = item.shape ?: return@items
                        LayerRow(
                            shape = s,
                            depth = item.depth,
                            selected = s.id in ui.selection,
                            canMoveUp = page.shapes.lastOrNull()?.id != s.id,
                            canMoveDown = page.shapes.firstOrNull()?.id != s.id,
                            onSelect = { if (multi) vm.toggleSelectionExact(s.id) else vm.selectExact(s.id) },
                            onHidden = { vm.setHidden(s.id, !s.hidden) },
                            onLocked = { vm.setLocked(s.id, !s.locked) },
                            onUp = { vm.moveShape(s.id, 1) },
                            onDown = { vm.moveShape(s.id, -1) }
                        )
                    }
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                for (item in tree.take(5)) {
                    val g = item.group
                    if (g != null) {
                        val members = shapesOfGroup(page, g.id)
                        val hidden = members.isNotEmpty() && members.all { it.hidden }
                        val locked = members.isNotEmpty() && members.all { it.locked }
                        val selected = members.any { !it.hidden } && members.all { it.hidden || it.id in ui.selection }
                        CompactLayerRow(
                            label = g.name,
                            depth = item.depth,
                            selected = selected,
                            hidden = hidden,
                            locked = locked,
                            isGroup = true,
                            onSelect = { vm.selectGroup(g.id) },
                            onHidden = { vm.setGroupHidden(g.id, !hidden) },
                            onLocked = { vm.setGroupLocked(g.id, !locked) }
                        )
                    } else {
                        val s = item.shape ?: continue
                        CompactLayerRow(
                            label = layerLabel(s),
                            depth = item.depth,
                            selected = s.id in ui.selection,
                            hidden = s.hidden,
                            locked = s.locked,
                            isGroup = false,
                            onSelect = { vm.selectExact(s.id) },
                            onHidden = { vm.setHidden(s.id, !s.hidden) },
                            onLocked = { vm.setLocked(s.id, !s.locked) }
                        )
                    }
                }
                if (tree.size > 5) {
                    Text(
                        "Ещё ${tree.size - 5}…",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }

    renameGroup?.let { g ->
        TextInputDialog(
            title = "Имя группы",
            label = "Группа",
            initial = g.name,
            onDismiss = { renameGroup = null },
            onConfirm = { name ->
                vm.renameGroup(g.id, name)
                renameGroup = null
            }
        )
    }
}

@Composable
private fun CompactLayerRow(
    label: String,
    depth: Int,
    selected: Boolean,
    hidden: Boolean,
    locked: Boolean,
    isGroup: Boolean,
    onSelect: () -> Unit,
    onHidden: () -> Unit,
    onLocked: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(start = (4 + depth * 8).dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isGroup) {
            Icon(
                GroupIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (isGroup) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (hidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        CompactLayerIcon(
            icon = if (hidden) EyeOffIcon else EyeIcon,
            description = if (hidden) "Показать" else "Скрыть",
            tint = if (hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onHidden
        )
        CompactLayerIcon(
            icon = if (locked) LockIcon else UnlockIcon,
            description = if (locked) "Разблокировать" else "Заблокировать",
            tint = if (locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onLocked
        )
    }
}

@Composable
private fun CompactLayerIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(30.dp)) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GroupRow(
    group: GroupInfo,
    depth: Int,
    selected: Boolean,
    hidden: Boolean,
    locked: Boolean,
    hasChildren: Boolean,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
    onRename: () -> Unit,
    onHidden: () -> Unit,
    onLocked: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .combinedClickable(onClick = onToggle, onLongClick = onRename)
            .padding(start = (2 + depth * 14).dp, end = 0.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onExpand, enabled = hasChildren, modifier = Modifier.size(26.dp)) {
            Icon(
                imageVector = if (group.collapsed) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                contentDescription = if (group.collapsed) "Развернуть" else "Свернуть",
                tint = if (hasChildren) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(18.dp)
            )
        }
        Icon(
            GroupIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Text(
            group.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (hidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = 5.dp, end = 2.dp)
        )
        LayerIcon(
            icon = if (hidden) EyeOffIcon else EyeIcon,
            description = if (hidden) "Показать группу" else "Скрыть группу",
            tint = if (hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onHidden
        )
        LayerIcon(
            icon = if (locked) LockIcon else UnlockIcon,
            description = if (locked) "Разблокировать группу" else "Заблокировать группу",
            tint = if (locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onLocked
        )
        LayerIcon(
            icon = Icons.Default.KeyboardArrowUp,
            description = "Группу выше",
            onClick = onUp
        )
        LayerIcon(
            icon = Icons.Default.KeyboardArrowDown,
            description = "Группу ниже",
            onClick = onDown
        )
    }
}

@Composable
private fun LayerRow(
    shape: Shape,
    depth: Int,
    selected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onHidden: () -> Unit,
    onLocked: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(start = (18 + depth * 14).dp, end = 0.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            layerLabel(shape),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (shape.hidden) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = 4.dp, end = 2.dp)
        )
        LayerIcon(
            icon = if (shape.hidden) EyeOffIcon else EyeIcon,
            description = if (shape.hidden) "Показать" else "Скрыть",
            tint = if (shape.hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onHidden
        )
        LayerIcon(
            icon = if (shape.locked) LockIcon else UnlockIcon,
            description = if (shape.locked) "Разблокировать" else "Заблокировать",
            tint = if (shape.locked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onLocked
        )
        LayerIcon(
            icon = Icons.Default.KeyboardArrowUp,
            description = "Выше",
            enabled = canMoveUp,
            onClick = onUp
        )
        LayerIcon(
            icon = Icons.Default.KeyboardArrowDown,
            description = "Ниже",
            enabled = canMoveDown,
            onClick = onDown
        )
    }
}

@Composable
private fun LayerIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp)) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.3f),
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun layerLabel(s: Shape): String {
    val name = shapeName(s.kind)
    val t = s.text.trim()
    return if (t.isNotEmpty() && supportsText(s.kind)) "$name · $t" else name
}

// ---------------- Холст и сетка ----------------

private data class PagePreset(val label: String, val w: Float, val h: Float)

private val PagePresets = listOf(
    PagePreset("iPhone SE 375×667", 375f, 667f),
    PagePreset("iPhone 390×844", 390f, 844f),
    PagePreset("iPhone Max 430×932", 430f, 932f),
    PagePreset("Android 360×800", 360f, 800f),
    PagePreset("Pixel 412×915", 412f, 915f),
    PagePreset("Планшет 768×1024", 768f, 1024f),
    PagePreset("Планшет 820×1180", 820f, 1180f),
    PagePreset("Ноутбук 1280×800", 1280f, 800f),
    PagePreset("Десктоп 1440×900", 1440f, 900f),
    PagePreset("Квадрат 600×600", 600f, 600f),
    PagePreset("Баннер 1080×1080", 1080f, 1080f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasSettingsSheet(
    vm: EditorViewModel,
    ui: EditorUi,
    onDismiss: () -> Unit
) {
    val page = ui.doc.page()
    var widthText by remember(page.id) { mutableStateOf(fmtNumber(page.w)) }
    var heightText by remember(page.id) { mutableStateOf(fmtNumber(page.h)) }
    var picker by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            SheetHeader(
                title = "Холст и сетка",
                subtitle = "${fmtNumber(page.w)} × ${fmtNumber(page.h)}",
                onDone = onDismiss
            )

            Text("Размер экрана", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Размер текущего устройства (в dp) — вайрфрейм 1:1 с реальным экраном.
                val dm = LocalContext.current.resources.displayMetrics
                val devW = (dm.widthPixels / dm.density).roundToInt()
                val devH = (dm.heightPixels / dm.density).roundToInt()
                SmallChip(
                    "Моё устройство $devW×$devH",
                    abs(page.w - devW) < 0.5f && abs(page.h - devH) < 0.5f
                ) {
                    widthText = fmtNumber(devW.toFloat())
                    heightText = fmtNumber(devH.toFloat())
                    vm.setPageSize(devW.toFloat(), devH.toFloat())
                }
                for (preset in PagePresets) {
                    val active = abs(page.w - preset.w) < 0.5f && abs(page.h - preset.h) < 0.5f
                    SmallChip(preset.label, active) {
                        widthText = fmtNumber(preset.w)
                        heightText = fmtNumber(preset.h)
                        vm.setPageSize(preset.w, preset.h)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = widthText,
                    onValueChange = { v ->
                        widthText = v.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
                    },
                    label = { Text("Ширина") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = heightText,
                    onValueChange = { v ->
                        heightText = v.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
                    },
                    label = { Text("Высота") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            TextButton(
                onClick = {
                    val w = widthText.replace(',', '.').toFloatOrNull()
                    val h = heightText.replace(',', '.').toFloatOrNull()
                    if (w != null && h != null) vm.setPageSize(w, h)
                },
                enabled = widthText.replace(',', '.').toFloatOrNull() != null &&
                    heightText.replace(',', '.').toFloatOrNull() != null
            ) { Text("Применить размер") }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Обрезать по холсту", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Холст не заходит под панели интерфейса",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = ui.clipCanvas, onCheckedChange = { vm.setClipCanvas(it) })
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Сетка", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Шаг ${fmtNumber(ui.doc.gridSize)} px",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = ui.grid, onCheckedChange = { vm.setGrid(it) })
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (step in listOf(4f, 8f, 10f, 16f, 24f, 32f)) {
                    SmallChip("${step.toInt()}", abs(ui.doc.gridSize - step) < 0.1f) {
                        vm.setGridStep(step)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Колонки", style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (ui.doc.columns == 0) "Выключены" else "Сетка из ${ui.doc.columns} колонок",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val options = listOf(0 to "Выкл", 4 to "4", 6 to "6", 8 to "8", 12 to "12")
                for ((count, label) in options) {
                    SmallChip(label, ui.doc.columns == count) { vm.setColumns(count) }
                }
            }
            if (ui.doc.columns > 0) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField(
                        label = "Поля",
                        value = ui.doc.margin,
                        onChange = { vm.setMargin(it) },
                        modifier = Modifier.weight(1f),
                        min = 0f,
                        max = 400f,
                        onFinish = { vm.endLive() }
                    )
                    NumField(
                        label = "Отступ",
                        value = ui.doc.gutter,
                        onChange = { vm.setGutter(it) },
                        modifier = Modifier.weight(1f),
                        min = 0f,
                        max = 200f,
                        onFinish = { vm.endLive() }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Привязка к сетке", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Фигуры выравниваются по шагу",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = ui.snap, onCheckedChange = { vm.setSnap(it) })
            }

            Spacer(Modifier.height(10.dp))
            Text("Фон холста", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            SwatchRow(
                selected = ui.doc.pageColor,
                allowNone = false,
                custom = ui.customColors,
                onPick = { color -> color?.let { vm.setPageColor(it) } },
                onCustom = { picker = true }
            )
            Spacer(Modifier.height(6.dp))
        }
    }

    if (picker) {
        ColorPickerDialog(
            initial = ui.doc.pageColor,
            onDismiss = { picker = false },
            onPick = { color ->
                color?.let {
                    vm.addCustomColor(it)
                    vm.setPageColor(it)
                }
                picker = false
            }
        )
    }
}
