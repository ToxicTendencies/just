package com.justdraw.wireframe

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.justdraw.wireframe.data.ProjectInfo
import com.justdraw.wireframe.data.ProjectStore
import com.justdraw.wireframe.model.Bounds
import com.justdraw.wireframe.model.BlockDef
import com.justdraw.wireframe.model.Document
import com.justdraw.wireframe.model.GroupInfo
import com.justdraw.wireframe.model.Handle
import com.justdraw.wireframe.model.FRAME_GAP
import com.justdraw.wireframe.model.Page
import com.justdraw.wireframe.model.PageTemplate
import com.justdraw.wireframe.model.Palette
import com.justdraw.wireframe.model.Recognizer
import com.justdraw.wireframe.model.Shape
import com.justdraw.wireframe.model.ShapeKind
import com.justdraw.wireframe.model.Tool
import com.justdraw.wireframe.model.boundsOfShapes
import com.justdraw.wireframe.model.buildTemplateShapes
import com.justdraw.wireframe.model.framePos
import com.justdraw.wireframe.model.nextFramePos
import com.justdraw.wireframe.model.newId
import com.justdraw.wireframe.model.placeShape
import com.justdraw.wireframe.model.snapTo
import com.justdraw.wireframe.ui.fitScaleFor
import com.justdraw.wireframe.ui.handlePoints
import com.justdraw.wireframe.ui.pageOffsetFor
import com.justdraw.wireframe.ui.screenRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class Guide(val vertical: Boolean, val pos: Float)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Режим рисования: смешанный (распознавание с откатом в рисунок), только примитивы, только от руки. */
enum class RecogMode { MIXED, PRIMITIVES, FREEHAND }

fun RecogMode.title(): String = when (this) {
    RecogMode.MIXED -> "Распознавать в фигуры"
    RecogMode.PRIMITIVES -> "Только примитивы"
    RecogMode.FREEHAND -> "От руки (без распознавания)"
}

fun RecogMode.chipLabel(): String = when (this) {
    RecogMode.MIXED -> "Распозн."
    RecogMode.PRIMITIVES -> "Только фигуры"
    RecogMode.FREEHAND -> "От руки"
}

data class RecognitionNotice(
    val shapeId: String,
    val kind: ShapeKind,
    val rawWorldPoints: List<Offset>
)

data class EditorUi(
    val loaded: Boolean = false,
    val currentProjectId: String? = null,
    val doc: Document = Document(),
    val projects: List<ProjectInfo> = emptyList(),
    val selection: Set<String> = emptySet(),
    val tool: Tool = Tool.DRAW,
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
    val canvasSize: Size = Size.Zero,
    val grid: Boolean = true,
    val snap: Boolean = true,
    /** Обрезать область холста по панелям интерфейса (чтобы контент не заходил под строку экранов). */
    val clipCanvas: Boolean = true,
    val customColors: List<Int> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val marquee: Rect? = null,
    val guides: List<Guide> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Стек открытых групп (от внешней к внутренней) — для «хлебных крошек» над холстом. */
    val groupPath: List<String> = emptyList(),
    /** Точка (в мировых координатах), где пользователь тапнул для вставки текста. */
    val textAt: Offset? = null,
    /** Короткая подсказка о последнем распознавании штриха. */
    val recognition: RecognitionNotice? = null,
    val recogMode: RecogMode = RecogMode.MIXED
) {
    val freehand: Boolean get() = recogMode == RecogMode.FREEHAND

    val selectionBounds: Bounds? get() = boundsOfShapes(selectedShapes())

    /**
     * Группа, выделенная целиком (как в Figma): возвращает id самой внешней группы,
     * чьи видимые объекты совпадают с выделением. Для одного объекта внутри группы — null.
     */
    val selectedGroup: String?
        get() {
            if (selection.isEmpty()) return null
            val page = doc.page()
            var best: String? = null
            var bestDepth = Int.MAX_VALUE
            for (g in page.groups) {
                if (visibleGroupShapeIds(page, g.id) != selection) continue
                var depth = 0
                var cur: String? = g.parent
                var guard = 0
                while (cur != null && guard++ < 64) {
                    depth++
                    cur = page.groups.firstOrNull { it.id == cur }?.parent
                }
                if (depth < bestDepth) {
                    bestDepth = depth
                    best = g.id
                }
            }
            return best
        }

    fun selectedShapes(): List<Shape> = doc.page().shapes.filter { it.id in selection }
}

/** Цепочка групп для объекта: от самой внешней к непосредственной группе объекта. */
private fun groupChainOf(shape: Shape, page: Page): List<String> {
    val out = ArrayList<String>()
    var cur: String? = shape.group ?: return out
    var guard = 0
    while (cur != null && guard++ < 64) {
        out.add(cur)
        cur = page.groups.firstOrNull { it.id == cur }?.parent
    }
    out.reverse()
    return out
}

/** Видимые объекты группы со всеми вложенными группами. */
private fun visibleGroupShapeIds(page: Page, groupId: String): Set<String> {
    val ids = HashSet<String>()
    val queue = ArrayDeque<String>()
    queue.add(groupId)
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        if (!ids.add(id)) continue
        page.groups.filter { it.parent == id }.forEach { queue.add(it.id) }
    }
    val out = LinkedHashSet<String>()
    for (s in page.shapes) {
        if (!s.hidden && s.group != null && s.group in ids) out.add(s.id)
    }
    return out
}

private data class DragInfo(
    val shapes: List<Shape>,
    val bounds: Bounds,
    val handle: Handle,
    val startWorld: Offset,
    val refCorner: Offset? = null
)

enum class AlignMode { LEFT, CENTER_H, RIGHT, TOP, CENTER_V, BOTTOM }

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ProjectStore(app)
    private val prefs = app.getSharedPreferences("justdraw", 0)
    private val _ui = MutableStateFlow(
        EditorUi(
            grid = prefs.getBoolean("grid", true),
            snap = prefs.getBoolean("snap", true),
            recogMode = readRecogMode(prefs),
            clipCanvas = prefs.getBoolean("clipCanvas", true),
            customColors = readColors(prefs.getString(KEY_COLORS, null)),
            themeMode = readTheme(prefs.getString(KEY_THEME, null))
        )
    )
    val ui = _ui.asStateFlow()

    private var projectId: String? = null
    private var saveJob: Job? = null
    private var viewInitialized = false
    private var pendingFit = false
    private var fitPadding = 0.94f

    private val past = ArrayDeque<Document>()
    private val future = ArrayDeque<Document>()
    private var liveBefore: Document? = null
    private var liveDirty = false
    private var dragInfo: DragInfo? = null
    private var pageClipboard: Page? = null

    init {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { store.list() }
            val lastId = prefs.getString(KEY_LAST, null)
            val chosen = lastId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
            val loadedDoc = chosen?.let { withContext(Dispatchers.IO) { store.load(it) } }
            if (chosen != null && loadedDoc != null) {
                projectId = chosen
                _ui.update { it.copy(loaded = true, currentProjectId = chosen, doc = loadedDoc, projects = list) }
            } else {
                createProjectInternal("Проект 1", list)
            }
            resetView()
        }
    }

    private suspend fun createProjectInternal(name: String, known: List<ProjectInfo>? = null) {
        saveCurrentNow()
        val id = store.newId()
        val doc = Document(name = name, pages = listOf(Page(name = "Экран 1")))
        withContext(Dispatchers.IO) { store.save(id, doc) }
        projectId = id
        prefs.edit().putString(KEY_LAST, id).apply()
        val projects = known ?: withContext(Dispatchers.IO) { store.list() }
        past.clear()
        future.clear()
        liveBefore = null
        liveDirty = false
        dragInfo = null
        _ui.update {
            it.copy(
                loaded = true,
                currentProjectId = id,
                doc = doc,
                projects = projects,
                selection = emptySet(),
                tool = Tool.DRAW,
                marquee = null,
                guides = emptyList(),
                groupPath = emptyList(),
                textAt = null
            )
        }
        refreshFlags()
        pendingFit = true
        resetView()
    }

    // ---------- сохранение ----------

    private fun scheduleSave() {
        val id = projectId ?: return
        val snapshot = _ui.value.doc
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(350)
            withContext(Dispatchers.IO) { runCatching { store.save(id, snapshot) } }
            val now = System.currentTimeMillis()
            _ui.update { st ->
                st.copy(projects = st.projects.map {
                    if (it.id == id) it.copy(name = snapshot.name, updatedAt = now) else it
                })
            }
        }
    }

    private suspend fun saveCurrentNow() {
        val id = projectId ?: return
        val doc = _ui.value.doc
        withContext(Dispatchers.IO) { runCatching { store.save(id, doc) } }
    }

    fun flush() {
        val id = projectId ?: return
        val doc = _ui.value.doc
        viewModelScope.launch(Dispatchers.IO) { runCatching { store.save(id, doc) } }
    }

    // ---------- история ----------

    private fun refreshFlags() {
        _ui.update { it.copy(canUndo = past.isNotEmpty() || liveDirty, canRedo = future.isNotEmpty()) }
    }

    private fun pushHistory(snapshot: Document) {
        past.addLast(snapshot)
        while (past.size > 60) past.removeFirst()
        future.clear()
        refreshFlags()
    }

    fun beginLive() {
        if (liveBefore == null) {
            liveBefore = _ui.value.doc
            liveDirty = false
        }
    }

    fun endLive() {
        val before = liveBefore
        if (liveDirty && before != null) {
            pushHistory(before)
        }
        liveBefore = null
        liveDirty = false
        refreshFlags()
    }

    private fun liveEdit(block: (Document) -> Document) {
        val cur = _ui.value.doc
        if (liveBefore == null) liveBefore = cur
        val next = block(cur)
        if (next === cur) return
        liveDirty = true
        _ui.update { it.copy(doc = next) }
        scheduleSave()
        refreshFlags()
    }

    private fun structural(block: (Document) -> Document) {
        endLive()
        val cur = _ui.value.doc
        val next = block(cur)
        if (next == cur) return
        pushHistory(cur)
        setDoc(next)
    }

    /** Изменение без записи в историю (служебное: свёрнутость групп). */
    private fun mutateDoc(block: (Document) -> Document) {
        val cur = _ui.value.doc
        val next = block(cur)
        if (next == cur) return
        _ui.update { it.copy(doc = next) }
        scheduleSave()
    }

    private fun setDoc(doc: Document, keepSelection: Boolean = true) {
        _ui.update { st ->
            val valid = if (keepSelection) {
                st.selection.filterTo(HashSet()) { id -> doc.pages.any { pg -> pg.shapes.any { it.id == id } } }
            } else {
                emptySet()
            }
            st.copy(doc = doc, selection = valid)
        }
        scheduleSave()
        refreshFlags()
    }

    fun undo() {
        endLive()
        enteredGroups = emptyList()
        val prev = past.removeLastOrNull() ?: return
        future.addLast(_ui.value.doc)
        _ui.update { it.copy(doc = prev, selection = emptySet(), marquee = null, guides = emptyList(), recognition = null) }
        scheduleSave()
        refreshFlags()
    }

    fun redo() {
        endLive()
        enteredGroups = emptyList()
        val next = future.removeLastOrNull() ?: return
        past.addLast(_ui.value.doc)
        _ui.update { it.copy(doc = next, selection = emptySet(), marquee = null, guides = emptyList(), recognition = null) }
        scheduleSave()
        refreshFlags()
    }

    // ---------- настройки ----------

    fun setGrid(value: Boolean) {
        prefs.edit().putBoolean("grid", value).apply()
        _ui.update { it.copy(grid = value) }
    }

    fun setSnap(value: Boolean) {
        prefs.edit().putBoolean("snap", value).apply()
        _ui.update { it.copy(snap = value) }
    }

    fun setFreehand(value: Boolean) {
        setRecogMode(if (value) RecogMode.FREEHAND else RecogMode.MIXED)
    }

    fun setRecogMode(mode: RecogMode) {
        prefs.edit().putString("recog_mode", mode.name).putBoolean("freehand", mode == RecogMode.FREEHAND).apply()
        _ui.update { it.copy(recogMode = mode) }
    }

    fun cycleRecogMode() {
        val next = when (_ui.value.recogMode) {
            RecogMode.MIXED -> RecogMode.PRIMITIVES
            RecogMode.PRIMITIVES -> RecogMode.FREEHAND
            RecogMode.FREEHAND -> RecogMode.MIXED
        }
        setRecogMode(next)
    }

    fun setClipCanvas(value: Boolean) {
        prefs.edit().putBoolean("clipCanvas", value).apply()
        _ui.update { it.copy(clipCanvas = value) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _ui.update { it.copy(themeMode = mode) }
    }

    fun setTool(tool: Tool) {
        endLive()
        enteredGroups = emptyList()
        _ui.update { it.copy(tool = tool, marquee = null, guides = emptyList(), textAt = null) }
    }

    // ---------- сетка, колонки, холст ----------

    fun setGridStep(step: Float) {
        structural { it.copy(gridSize = (round(step * 10f) / 10f).coerceIn(2f, 64f)) }
    }

    fun setColumns(count: Int) {
        structural { it.copy(columns = count.coerceIn(0, 24)) }
    }

    fun setMargin(value: Float) {
        structural { it.copy(margin = value.coerceIn(0f, 200f)) }
    }

    fun setGutter(value: Float) {
        structural { it.copy(gutter = value.coerceIn(0f, 100f)) }
    }

    fun setPageColor(color: Int) {
        structural { it.copy(pageColor = color) }
    }

    fun setPageSize(width: Float, height: Float) {
        val w = width.coerceIn(120f, 4000f)
        val h = height.coerceIn(120f, 4000f)
        structural { doc -> doc.mapCurrentPage { it.copy(w = w, h = h) } }
        pendingFit = true
        resetView()
    }

    fun addCustomColor(color: Int) {
        val list = (_ui.value.customColors + color).distinct().takeLast(12)
        prefs.edit().putString(KEY_COLORS, list.joinToString(",")).apply()
        _ui.update { it.copy(customColors = list) }
    }

    // ---------- вид ----------

    fun setCanvasSize(size: Size) {
        if (size.width <= 0f || size.height <= 0f) return
        val changed = size != _ui.value.canvasSize
        if (changed) _ui.update { it.copy(canvasSize = size) }
        if (!viewInitialized) {
            viewInitialized = true
            pendingFit = false
            resetView()
        } else if (changed && pendingFit) {
            pendingFit = false
            resetView()
        }
    }

    fun resetView() {
        val st = _ui.value
        if (st.canvasSize.width <= 0f) return
        val page = st.doc.page()
        val scale = fitScaleFor(page.w, page.h, st.canvasSize, fitPadding)
        val offset = pageOffsetFor(page.w, page.h, st.canvasSize, scale)
        _ui.update { it.copy(scale = scale, offset = offset) }
    }

    /**
     * Вписать экран в область холста (при следующем изменении размера — тоже).
     * [padding] = 1f — во весь экран без полей (полноэкранный режим).
     */
    fun fitToScreen(padding: Float = 0.94f) {
        fitPadding = padding
        pendingFit = true
        resetView()
    }

    fun toWorld(p: Offset): Offset {
        val st = _ui.value
        return (p - st.offset) / st.scale
    }

    fun applyTransform(factor: Float, centroid: Offset, pan: Offset) {
        val st = _ui.value
        if (st.scale <= 0f || factor <= 0f) return
        val newScale = (st.scale * factor).coerceIn(0.2f, 8f)
        val world = (centroid - st.offset) / st.scale
        val newOffset = centroid + pan - world * newScale
        _ui.update { it.copy(scale = newScale, offset = newOffset) }
    }

    // ---------- рисование ----------

    fun finishStroke(screenPoints: List<Offset>) {
        if (screenPoints.isEmpty()) return
        var length = 0f
        for (i in 1 until screenPoints.size) {
            length += (screenPoints[i] - screenPoints[i - 1]).getDistance()
        }
        val world = screenPoints.map { toWorld(it) }
        if (length < 14f) {
            val hit = topmostAt(world.last())
            select(hit?.id)
            if (hit != null) setTool(Tool.SELECT)
            return
        }
        val mode = _ui.value.recogMode
        val shape = Recognizer.recognize(
            world,
            forceFreehand = mode == RecogMode.FREEHAND,
            forcePrimitives = mode == RecogMode.PRIMITIVES
        ) ?: return
        addShape(shape, recognition = if (mode != RecogMode.FREEHAND && shape.kind != ShapeKind.FREEHAND) {
            RecognitionNotice(shapeId = shape.id, kind = shape.kind, rawWorldPoints = world)
        } else {
            null
        })
    }

    fun addShape(shape: Shape, recognition: RecognitionNotice? = null) {
        val normalized = normalizeNewShape(shape)
        structural { doc -> doc.mapCurrentPage { it.copy(shapes = it.shapes + normalized) } }
        val notice = recognition?.copy(shapeId = normalized.id)
        _ui.update { it.copy(selection = setOf(normalized.id), recognition = notice) }
    }

    fun dismissRecognition() {
        _ui.update { if (it.recognition == null) it else it.copy(recognition = null) }
    }

    fun revertRecognitionToFreehand() {
        val notice = _ui.value.recognition ?: return
        val free = Recognizer.recognize(notice.rawWorldPoints, forceFreehand = true) ?: return
        val normalized = normalizeNewShape(free.copy(id = notice.shapeId))
        structural { doc ->
            doc.mapCurrentPage { page ->
                val replaced = page.shapes.map { if (it.id == notice.shapeId) normalized else it }
                if (replaced.any { it.id == notice.shapeId }) page.copy(shapes = replaced) else page
            }
        }
        _ui.update { it.copy(selection = setOf(notice.shapeId), recognition = null) }
    }

    /** Новые фигуры — целые координаты, по сетке (если привязка включена). */
    private fun normalizeNewShape(s: Shape): Shape {
        val st = _ui.value
        val step = st.doc.gridSize.coerceAtLeast(1f)
        fun q(v: Float): Float = round(if (st.snap) v.snapTo(step) else v)
        val w = max(1f, q(s.w))
        val h = max(1f, q(s.h))
        return s.copy(
            x = q(s.x),
            y = q(s.y),
            w = w,
            h = h,
            corner = s.corner.coerceIn(0f, min(w, h) / 2f)
        )
    }

    fun addBlock(def: BlockDef) {
        val st = _ui.value
        val page = st.doc.page()
        val center = toWorld(Offset(st.canvasSize.width / 2f, st.canvasSize.height / 2f))
        val shape = placeShape(def, center.x, center.y, page.w, page.h)
        addShape(shape)
        setTool(Tool.SELECT)
    }

    /** Запомнить точку тапа (экранные координаты) для будущей вставки текста. */
    fun requestTextAt(screen: Offset) {
        _ui.update { it.copy(textAt = toWorld(screen)) }
    }

    fun clearTextAt() {
        if (_ui.value.textAt != null) _ui.update { it.copy(textAt = null) }
    }

    /** Текстовый объект под точкой экрана (для двойного тапа — редактирование). */
    fun textShapeAt(screen: Offset): Shape? {
        val world = toWorld(screen)
        return _ui.value.doc.page().shapes.lastOrNull {
            it.kind == ShapeKind.TEXT && !it.hidden && !it.locked && it.hitTest(world.x, world.y, 8f)
        }
    }

    fun addText(text: String) {
        val st = _ui.value
        val page = st.doc.page()
        val w = min(280f, page.w - 32f).coerceAtLeast(80f)
        val h = 40f
        val at = st.textAt
        val anchor = if (at != null) at else {
            toWorld(Offset(st.canvasSize.width / 2f, st.canvasSize.height / 2f))
        }
        val x = if (at != null) {
            at.x.coerceIn(8f, max(8f, page.w - w - 8f))
        } else {
            (anchor.x - w / 2f).coerceIn(8f, max(8f, page.w - w - 8f))
        }
        val y = (anchor.y - h / 2f).coerceIn(8f, max(8f, page.h - h - 8f))
        val shape = Shape(
            kind = ShapeKind.TEXT,
            x = x,
            y = y,
            w = w,
            h = h,
            fill = Palette.Ink,
            stroke = null,
            text = text.ifBlank { "Текст" },
            fontSize = 18f
        )
        _ui.update { it.copy(textAt = null) }
        addShape(shape)
        setTool(Tool.SELECT)
    }

    fun updateShapeText(id: String, text: String) {
        updateShapesCommit(setOf(id)) { it.copy(text = text.ifBlank { "Текст" }) }
    }

    fun addImage(uri: Uri) {
        persistImagePermission(uri)
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) { readImageSize(uri) } ?: return@launch
            val st = _ui.value
            val page = st.doc.page()
            val maxW = page.w * 0.72f
            val maxH = page.h * 0.55f
            val ratio = size[0].toFloat() / size[1].toFloat().coerceAtLeast(1f)
            var w = maxW
            var h = w / ratio
            if (h > maxH) {
                h = maxH
                w = h * ratio
            }
            val center = toWorld(Offset(st.canvasSize.width / 2f, st.canvasSize.height / 2f))
            val shape = Shape(
                kind = ShapeKind.IMAGE,
                x = (center.x - w / 2f).coerceAtLeast(8f),
                y = (center.y - h / 2f).coerceAtLeast(8f),
                w = w,
                h = h,
                fill = null,
                stroke = null,
                strokeWidth = 0f,
                corner = 0f,
                imageUri = uri.toString()
            )
            addShape(shape)
            setTool(Tool.SELECT)
        }
    }

    fun replaceImageShape(id: String, uri: Uri) {
        persistImagePermission(uri)
        updateShapesCommit(setOf(id)) {
            it.copy(
                imageUri = uri.toString(),
                imagePath = null,
                imageScale = 1f,
                imageOffsetX = 0f,
                imageOffsetY = 0f
            )
        }
    }

    fun setImageCrop(scale: Float, offsetX: Float, offsetY: Float) {
        updateSelectionLive {
            it.copy(
                imageScale = scale.coerceIn(1f, 4f),
                imageOffsetX = offsetX.coerceIn(-1f, 1f),
                imageOffsetY = offsetY.coerceIn(-1f, 1f)
            )
        }
    }

    private fun persistImagePermission(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun readImageSize(uri: Uri): IntArray? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
        return if (opts.outWidth > 0 && opts.outHeight > 0) {
            intArrayOf(opts.outWidth, opts.outHeight)
        } else {
            null
        }
    }

    // ---------- группы ----------

    private fun topGroupOf(groupId: String?, groups: List<GroupInfo>): String? {
        var cur = groupId ?: return null
        var guard = 0
        while (guard++ < 64) {
            val g = groups.firstOrNull { it.id == cur } ?: return cur
            val parent = g.parent ?: return g.id
            cur = parent
        }
        return cur
    }

    private fun groupDescendants(groupId: String, page: Page): Set<String> {
        val out = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(groupId)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!out.add(id)) continue
            for (g in page.groups) {
                if (g.parent == id) queue.add(g.id)
            }
        }
        return out
    }

    private fun expandGroup(shape: Shape, page: Page): Set<String> {
        val gid = shape.group ?: return setOf(shape.id)
        val top = topGroupOf(gid, page.groups) ?: return setOf(shape.id)
        val ids = groupDescendants(top, page)
        return page.shapes
            .filter { it.group != null && it.group in ids && !it.hidden }
            .mapTo(LinkedHashSet()) { it.id }
    }

    fun groupShapeIds(groupId: String): Set<String> =
        groupShapeIds(_ui.value.doc.page(), groupId)

    private fun groupShapeIds(page: Page, groupId: String): Set<String> {
        val ids = groupDescendants(groupId, page)
        return page.shapes.filter { it.group != null && it.group in ids }.mapTo(HashSet()) { it.id }
    }

    private fun pruneGroups(page: Page): Page {
        if (page.groups.isEmpty()) return page
        val byId = page.groups.associateBy { it.id }
        val keep = HashSet<String>()
        for (gid in page.shapes.mapNotNull { it.group }) {
            var cur: String? = gid
            var guard = 0
            while (cur != null && guard++ < 64 && keep.add(cur)) {
                cur = byId[cur]?.parent
            }
        }
        return page.copy(groups = page.groups.filter { it.id in keep })
    }

    // ---------- выделение ----------

    /** Стек «входов» в группы двойным тапом (от внешней к внутренней, как в Figma). */
    private var enteredGroups: List<String>
        get() = _ui.value.groupPath
        set(value) {
            if (_ui.value.groupPath == value) return
            _ui.update { it.copy(groupPath = value) }
        }

    fun hasGroupContext(): Boolean = _ui.value.groupPath.isNotEmpty()

    /** Выйти из текущей группы на уровень выше (как Escape в Figma). */
    fun exitGroupContext() {
        val path = _ui.value.groupPath
        if (path.isEmpty()) return
        _ui.update { it.copy(groupPath = path.dropLast(1), selection = emptySet()) }
    }

    /** Выйти сразу на уровень [index] (0 — верхняя группа, -1 — наружу полностью). */
    fun exitGroupTo(index: Int) {
        val path = _ui.value.groupPath
        if (path.isEmpty() || index >= path.lastIndex) return
        val next = if (index < 0) emptyList() else path.take(index + 1)
        _ui.update { it.copy(groupPath = next, selection = emptySet()) }
    }

    /** Стартовая точка рамки выделения (иначе рамка «ползёт» при движении влево/вверх). */
    private var marqueeAnchor: Offset? = null

    /** Самый глубокий из «входных» контекстов, который встречается в цепочке групп объекта. */
    private fun contextIndex(chain: List<String>): Int {
        var best = -1
        for (i in chain.indices) {
            if (chain[i] in enteredGroups) best = i
        }
        return best
    }

    /**
     * Выделение при клике внутри уже открытой группы: выбираем прямой дочерний
     * элемент текущего контекста — вложенную группу целиком или сам объект.
     */
    private fun selectionInsideContext(hit: Shape, page: Page): Set<String> {
        val chain = groupChainOf(hit, page)
        val idx = contextIndex(chain)
        if (idx < 0) return expandGroup(hit, page)
        enteredGroups = enteredGroups.take(idx + 1)
        return if (idx == chain.lastIndex) setOf(hit.id) else visibleGroupShapeIds(page, chain[idx + 1])
    }

    private fun selectHit(hit: Shape?, page: Page) {
        if (hit == null) {
            enteredGroups = emptyList()
            _ui.update { it.copy(selection = emptySet()) }
            return
        }
        val chain = groupChainOf(hit, page)
        val inside = enteredGroups.isNotEmpty() && contextIndex(chain) >= 0
        if (!inside) enteredGroups = emptyList()
        val ids = if (inside) selectionInsideContext(hit, page) else expandGroup(hit, page)
        _ui.update { it.copy(selection = ids) }
    }

    fun select(id: String?) {
        val page = _ui.value.doc.page()
        val shape = id?.let { sid -> page.shapes.firstOrNull { it.id == sid } }
        val keepNotice = _ui.value.recognition?.takeIf { n -> shape?.id == n.shapeId }
        selectHit(shape, page)
        if (keepNotice == null) dismissRecognition()
    }

    /**
     * Точное выделение из панели слоёв: выбираем именно этот объект, не разворачивая
     * всю группу, и запоминаем её контекст (дальнейшие тапы по холсту — внутри группы).
     */
    fun selectExact(id: String?) {
        val page = _ui.value.doc.page()
        val shape = id?.let { sid -> page.shapes.firstOrNull { it.id == sid } }
        if (shape == null) {
            _ui.update { it.copy(selection = emptySet()) }
            return
        }
        _ui.update { it.copy(selection = setOf(shape.id), groupPath = groupChainOf(shape, page)) }
    }

    /** Мультивыбор из панели слоёв: добавляет/убирает ровно один объект. */
    fun toggleSelectionExact(id: String) {
        val page = _ui.value.doc.page()
        val shape = page.shapes.firstOrNull { it.id == id } ?: return
        _ui.update {
            val next = it.selection.toMutableSet()
            if (!next.remove(shape.id)) next.add(shape.id)
            it.copy(selection = next)
        }
    }

    /**
     * Двойной тап (как в Figma): спускаемся на один уровень внутрь группы.
     * Первый двойной тап входит в верхнюю группу и выбирает вложенную группу или объект,
     * следующий — входит во вложенную группу и т.д.
     */
    fun enterGroupAt(screen: Offset) {
        val page = _ui.value.doc.page()
        val hit = topmostAt(toWorld(screen))
        if (hit == null) {
            enteredGroups = emptyList()
            _ui.update { it.copy(selection = emptySet()) }
            return
        }
        val chain = groupChainOf(hit, page)
        if (chain.isEmpty()) {
            enteredGroups = emptyList()
            _ui.update { it.copy(selection = setOf(hit.id)) }
            return
        }
        val idx = if (enteredGroups.isEmpty()) -1 else contextIndex(chain)
        if (idx < 0) {
            // Входим в верхнюю группу объекта.
            enteredGroups = listOf(chain[0])
            val ids = if (chain.size == 1) setOf(hit.id) else visibleGroupShapeIds(page, chain[1])
            _ui.update { it.copy(selection = ids) }
            return
        }
        enteredGroups = enteredGroups.take(idx + 1)
        if (idx == chain.lastIndex) {
            // Уже внутри непосредственной группы объекта — выбираем сам объект.
            _ui.update { it.copy(selection = setOf(hit.id)) }
            return
        }
        val next = chain[idx + 1]
        enteredGroups = enteredGroups + next
        val ids = if (next == chain.last()) setOf(hit.id) else visibleGroupShapeIds(page, chain[idx + 2])
        _ui.update { it.copy(selection = ids) }
    }

    fun selectGroup(groupId: String) {
        val page = _ui.value.doc.page()
        // Как и на холсте: выделяем видимые объекты группы (скрытые не попадают в рамку).
        val visible = visibleGroupShapeIds(page, groupId)
        val ids = visible.ifEmpty { groupShapeIds(page, groupId) }
        _ui.update { it.copy(selection = ids) }
    }

    fun toggleGroupSelection(groupId: String) {
        val page = _ui.value.doc.page()
        val visible = visibleGroupShapeIds(page, groupId)
        val ids = visible.ifEmpty { groupShapeIds(page, groupId) }
        _ui.update {
            val next = it.selection.toMutableSet()
            if (next.containsAll(ids)) next.removeAll(ids) else next.addAll(ids)
            it.copy(selection = next)
        }
    }

    fun setSelection(ids: Set<String>) {
        _ui.update { it.copy(selection = ids) }
    }

    fun toggleSelection(id: String) {
        val page = _ui.value.doc.page()
        val shape = page.shapes.firstOrNull { it.id == id } ?: return
        val ids = expandGroup(shape, page)
        _ui.update {
            val next = it.selection.toMutableSet()
            if (next.containsAll(ids)) next.removeAll(ids) else next.addAll(ids)
            it.copy(selection = next)
        }
    }

    fun selectAll() {
        val ids = _ui.value.doc.page().shapes.filter { !it.hidden && !it.locked }.mapTo(HashSet()) { it.id }
        _ui.update { it.copy(selection = ids) }
    }

    fun topmostAt(world: Offset): Shape? {
        val page = _ui.value.doc.page()
        return page.shapes.lastOrNull { !it.hidden && !it.locked && it.hitTest(world.x, world.y, 8f) }
    }

    // ---------- рамка выделения ----------

    fun beginMarquee(screen: Offset) {
        marqueeAnchor = screen
        dragInfo = null
        _ui.update {
            it.copy(
                selection = emptySet(),
                marquee = Rect(screen.x, screen.y, screen.x, screen.y)
            )
        }
    }

    fun updateMarquee(screen: Offset) {
        val anchor = marqueeAnchor ?: _ui.value.marquee?.topLeft ?: return
        _ui.update {
            it.copy(
                marquee = Rect(
                    min(anchor.x, screen.x),
                    min(anchor.y, screen.y),
                    max(anchor.x, screen.x),
                    max(anchor.y, screen.y)
                )
            )
        }
    }

    fun endMarquee() {
        val m = _ui.value.marquee ?: return
        if (m.width < 8f && m.height < 8f) {
            // Двойной тап без протяжки — обычное выделение объекта/группы под пальцем.
            val hit = topmostAt(toWorld(Offset(m.left, m.top)))
            marqueeAnchor = null
            _ui.update { it.copy(marquee = null) }
            select(hit?.id)
            return
        }
        val a = toWorld(Offset(m.left, m.top))
        val b = toWorld(Offset(m.right, m.bottom))
        enteredGroups = emptyList()
        val l = min(a.x, b.x)
        val t = min(a.y, b.y)
        val r = max(a.x, b.x)
        val bt = max(a.y, b.y)
        val page = _ui.value.doc.page()
        val selected = LinkedHashSet<String>()
        for (s in page.shapes) {
            if (s.hidden || s.locked) continue
            val inside = s.x >= l - 0.5f && s.y >= t - 0.5f && s.right <= r + 0.5f && s.bottom <= bt + 0.5f
            if (inside) selected.addAll(expandGroup(s, page))
        }
        marqueeAnchor = null
        _ui.update { it.copy(marquee = null, selection = selected) }
    }

    fun cancelMarquee() {
        marqueeAnchor = null
        _ui.update { it.copy(marquee = null) }
    }

    // ---------- перемещение / ресайз ----------

    /** Возвращает true, если началась рамка выделения. */
    fun beginSelectDrag(screen: Offset): Boolean {
        val st = _ui.value
        val world = toWorld(screen)
        val page = st.doc.page()
        val selected = st.selection.mapNotNull { id -> page.shapes.firstOrNull { it.id == id } }
            .filter { !it.locked }
        val selectedBounds = boundsOfShapes(selected)
        if (selectedBounds != null) {
            val rect = screenRect(selectedBounds, st.scale, st.offset)
            // Ручка скругления прямоугольника (как в Figma) — приоритет над ресайзом.
            if (selected.size == 1 && selected[0].kind == ShapeKind.RECT) {
                val s = selected[0]
                val off = 20f + (s.corner * st.scale).coerceAtLeast(0f)
                val offX = min(off, rect.width / 2f)
                val offY = min(off, rect.height / 2f)
                val dots = listOf(
                    Offset(rect.left + offX, rect.top + offY),
                    Offset(rect.right - offX, rect.top + offY),
                    Offset(rect.left + offX, rect.bottom - offY),
                    Offset(rect.right - offX, rect.bottom - offY)
                )
                val di = dots.indexOfFirst { (screen - it).getDistance() <= 16f }
                if (di >= 0) {
                    val ref = Offset(
                        if (di == 0 || di == 2) s.x else s.right,
                        if (di == 0 || di == 1) s.y else s.bottom
                    )
                    beginLive()
                    dragInfo = DragInfo(selected, selectedBounds, Handle.RADIUS, world, ref)
                    return false
                }
            }
            val handle = handlePoints(rect)
                .firstOrNull { (_, p) -> (screen - p).getDistance() <= 30f }
                ?.first
            if (handle != null) {
                beginLive()
                dragInfo = DragInfo(selected, selectedBounds, handle, world)
                return false
            }
        }
        val hit = topmostAt(world)
        if (hit == null) {
            dragInfo = null
            marqueeAnchor = screen
            enteredGroups = emptyList()
            _ui.update { it.copy(selection = emptySet(), marquee = Rect(screen.x, screen.y, screen.x, screen.y)) }
            return true
        }
        val chain = groupChainOf(hit, page)
        val inside = enteredGroups.isNotEmpty() && contextIndex(chain) >= 0
        if (!inside) enteredGroups = emptyList()
        val ids = if (inside) selectionInsideContext(hit, page) else expandGroup(hit, page)
        if (ids != st.selection) _ui.update { it.copy(selection = ids) }
        val shapes = page.shapes.filter { it.id in ids }
        val b = boundsOfShapes(shapes) ?: return false
        beginLive()
        dragInfo = DragInfo(shapes, b, Handle.MOVE, world)
        return false
    }

    fun dragSelectTo(screen: Offset) {
        val d = dragInfo ?: return
        val st = _ui.value
        val world = toWorld(screen)
        val dx = world.x - d.startWorld.x
        val dy = world.y - d.startWorld.y
        val o = d.bounds
        val page = st.doc.page()
        val step = st.doc.gridSize.coerceAtLeast(1f)
        fun snapX(v: Float) = if (st.snap) v.snapTo(step) else v
        fun snapY(v: Float) = if (st.snap) v.snapTo(step) else v

        // Скругление: тянем точку от угла к центру.
        if (d.handle == Handle.RADIUS) {
            val ref = d.refCorner ?: return
            val padW = 20f / st.scale.coerceAtLeast(0.01f)
            var c = min(abs(world.x - ref.x), abs(world.y - ref.y)) - padW
            if (st.snap) c = c.snapTo(step)
            c = c.coerceIn(0f, min(o.width, o.height) / 2f)
            replaceShapesLive(d.shapes.associate { it.id to it.copy(corner = c) })
            return
        }

        var nx = o.left
        var ny = o.top
        var nw = o.width
        var nh = o.height

        when (d.handle) {
            Handle.MOVE -> {
                nx = snapX(o.left + dx)
                ny = snapY(o.top + dy)
            }

            Handle.TL -> {
                nx = snapX(o.left + dx); ny = snapY(o.top + dy)
                nw = o.right - nx; nh = o.bottom - ny
            }

            Handle.T -> {
                ny = snapY(o.top + dy); nh = o.bottom - ny
            }

            Handle.TR -> {
                ny = snapY(o.top + dy); nh = o.bottom - ny
                nw = snapX(o.right + dx) - o.left
            }

            Handle.R -> {
                nw = snapX(o.right + dx) - o.left
            }

            Handle.BR -> {
                nw = snapX(o.right + dx) - o.left
                nh = snapY(o.bottom + dy) - o.top
            }

            Handle.B -> {
                nh = snapY(o.bottom + dy) - o.top
            }

            Handle.BL -> {
                nx = snapX(o.left + dx); nw = o.right - nx
                nh = snapY(o.bottom + dy) - o.top
            }

            Handle.L -> {
                nx = snapX(o.left + dx); nw = o.right - nx
            }

            // Обрабатывается выше (early return), здесь только для exhaustiveness.
            Handle.RADIUS -> Unit
        }

        if (nw < 8f) {
            if (d.handle == Handle.TL || d.handle == Handle.BL || d.handle == Handle.L) nx = o.right - 8f
            nw = 8f
        }
        if (nh < 8f) {
            if (d.handle == Handle.TL || d.handle == Handle.T || d.handle == Handle.TR) ny = o.bottom - 8f
            nh = 8f
        }

        // Умные направляющие: края и центры других фигур + края и центр страницы.
        var guideX: Float? = null
        var guideY: Float? = null
        if (d.handle == Handle.MOVE) {
            val movingIds = d.shapes.mapTo(HashSet()) { it.id }
            val others = page.shapes.filter { it.id !in movingIds && !it.hidden }
            val threshold = 6f / st.scale.coerceAtLeast(0.01f)

            var bestX = threshold
            var bestCandX = 0f
            var bestAnchorX = 0f
            for (o2 in others) {
                for (cand in floatArrayOf(o2.x, o2.centerX, o2.right)) {
                    for (anchor in floatArrayOf(0f, nw / 2f, nw)) {
                        val diff = abs(nx + anchor - cand)
                        if (diff < bestX) {
                            bestX = diff; bestCandX = cand; bestAnchorX = anchor
                        }
                    }
                }
            }
            for (cand in floatArrayOf(0f, page.w / 2f, page.w)) {
                for (anchor in floatArrayOf(0f, nw / 2f, nw)) {
                    val diff = abs(nx + anchor - cand)
                    if (diff < bestX) {
                        bestX = diff; bestCandX = cand; bestAnchorX = anchor
                    }
                }
            }
            if (bestX < threshold) {
                nx += bestCandX - (nx + bestAnchorX)
                guideX = bestCandX
            }

            var bestY = threshold
            var bestCandY = 0f
            var bestAnchorY = 0f
            for (o2 in others) {
                for (cand in floatArrayOf(o2.y, o2.centerY, o2.bottom)) {
                    for (anchor in floatArrayOf(0f, nh / 2f, nh)) {
                        val diff = abs(ny + anchor - cand)
                        if (diff < bestY) {
                            bestY = diff; bestCandY = cand; bestAnchorY = anchor
                        }
                    }
                }
            }
            for (cand in floatArrayOf(0f, page.h / 2f, page.h)) {
                for (anchor in floatArrayOf(0f, nh / 2f, nh)) {
                    val diff = abs(ny + anchor - cand)
                    if (diff < bestY) {
                        bestY = diff; bestCandY = cand; bestAnchorY = anchor
                    }
                }
            }
            if (bestY < threshold) {
                ny += bestCandY - (ny + bestAnchorY)
                guideY = bestCandY
            }
        }

        val guides = ArrayList<Guide>(2)
        guideX?.let { guides.add(Guide(true, it)) }
        guideY?.let { guides.add(Guide(false, it)) }
        if (guides != st.guides) _ui.update { it.copy(guides = guides) }

        val sx = if (o.width > 0.01f) nw / o.width else 1f
        val sy = if (o.height > 0.01f) nh / o.height else 1f
        val originals = d.shapes
        val map = HashMap<String, Shape>(originals.size)
        for (s in originals) {
            map[s.id] = s.copy(
                x = nx + (s.x - o.left) * sx,
                y = ny + (s.y - o.top) * sy,
                w = max(1f, s.w * sx),
                h = max(1f, s.h * sy)
            )
        }
        replaceShapesLive(map)
    }

    private fun replaceShapesLive(map: Map<String, Shape>) {
        if (map.isEmpty()) return
        beginLive()
        liveEdit { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { map[it.id] ?: it })
            }
        }
    }

    fun endSelectDrag() {
        dragInfo = null
        _ui.update { it.copy(guides = emptyList()) }
        endLive()
    }

    fun cancelSelectDrag() {
        dragInfo = null
        _ui.update { it.copy(guides = emptyList(), marquee = null) }
        endLive()
    }

    // ---------- свойства ----------

    fun updateShapesLive(ids: Set<String>, transform: (Shape) -> Shape) {
        if (ids.isEmpty()) return
        beginLive()
        liveEdit { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id in ids) transform(it) else it })
            }
        }
    }

    private fun updateShapesCommit(ids: Set<String>, transform: (Shape) -> Shape) {
        if (ids.isEmpty()) return
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id in ids) transform(it) else it })
            }
        }
    }

    fun updateSelectionLive(transform: (Shape) -> Shape) {
        updateShapesLive(_ui.value.selection, transform)
    }

    fun updateSelectionCommit(transform: (Shape) -> Shape) {
        updateShapesCommit(_ui.value.selection, transform)
    }

    fun setBoundsX(value: Float) {
        val b = _ui.value.selectionBounds ?: return
        val delta = value - b.left
        if (abs(delta) < 0.001f) return
        updateSelectionLive { it.copy(x = it.x + delta) }
    }

    fun setBoundsY(value: Float) {
        val b = _ui.value.selectionBounds ?: return
        val delta = value - b.top
        if (abs(delta) < 0.001f) return
        updateSelectionLive { it.copy(y = it.y + delta) }
    }

    fun setBoundsW(value: Float) {
        val b = _ui.value.selectionBounds ?: return
        if (b.width < 0.01f) return
        val scale = value.coerceAtLeast(1f) / b.width
        updateSelectionLive {
            it.copy(x = b.left + (it.x - b.left) * scale, w = max(1f, it.w * scale))
        }
    }

    fun setBoundsH(value: Float) {
        val b = _ui.value.selectionBounds ?: return
        if (b.height < 0.01f) return
        val scale = value.coerceAtLeast(1f) / b.height
        updateSelectionLive {
            it.copy(y = b.top + (it.y - b.top) * scale, h = max(1f, it.h * scale))
        }
    }

    fun deleteSelected() {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        enteredGroups = emptyList()
        structural { doc ->
            doc.mapCurrentPage { page ->
                pruneGroups(page.copy(shapes = page.shapes.filterNot { it.id in ids }))
            }
        }
        _ui.update { it.copy(selection = emptySet()) }
    }

    fun duplicateSelected() {
        val st = _ui.value
        val ids = st.selection
        if (ids.isEmpty()) return
        val page = st.doc.page()
        val originals = page.shapes.filter { it.id in ids }
        if (originals.isEmpty()) return
        // Группа целиком → создаём новую группу-соседку с тем же родителем.
        // Отдельные объекты (в т.ч. внутри группы) → копии остаются в своей группе.
        val srcGroupId = st.selectedGroup
        val newGroup = srcGroupId?.let { gid ->
            val src = page.groups.firstOrNull { it.id == gid }
            GroupInfo(
                id = newId(),
                name = src?.name ?: "Группа",
                parent = src?.parent,
                collapsed = src?.collapsed ?: false
            )
        }
        val copies = originals.map { shape ->
            shape.copy(
                id = newId(),
                x = shape.x + 12f,
                y = shape.y + 12f,
                group = newGroup?.id ?: shape.group
            )
        }
        structural { doc ->
            doc.mapCurrentPage {
                it.copy(
                    shapes = it.shapes + copies,
                    groups = if (newGroup != null) it.groups + newGroup else it.groups
                )
            }
        }
        _ui.update { it.copy(selection = copies.mapTo(HashSet()) { it.id }) }
    }

    fun bringForward() = reorderSelection(forward = true)

    fun sendBackward() = reorderSelection(forward = false)

    private fun reorderSelection(forward: Boolean) {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        structural { doc ->
            doc.mapCurrentPage { page ->
                val list = page.shapes.toMutableList()
                if (forward) {
                    for (i in list.lastIndex - 1 downTo 0) {
                        if (list[i].id in ids && list[i + 1].id !in ids) {
                            val s = list.removeAt(i)
                            list.add(i + 1, s)
                        }
                    }
                } else {
                    for (i in 1..list.lastIndex) {
                        if (list[i].id in ids && list[i - 1].id !in ids) {
                            val s = list.removeAt(i)
                            list.add(i - 1, s)
                        }
                    }
                }
                page.copy(shapes = list)
            }
        }
    }

    fun bringToFront() = moveSelectionToEdge(top = true)

    fun sendToBack() = moveSelectionToEdge(top = false)

    private fun moveSelectionToEdge(top: Boolean) {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        structural { doc ->
            doc.mapCurrentPage { page ->
                val moving = page.shapes.filter { it.id in ids }
                val rest = page.shapes.filterNot { it.id in ids }
                page.copy(shapes = if (top) rest + moving else moving + rest)
            }
        }
    }

    fun moveShape(id: String, delta: Int) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                val list = page.shapes.toMutableList()
                val from = list.indexOfFirst { it.id == id }
                if (from < 0) return@mapCurrentPage page
                val to = (from + delta).coerceIn(0, list.lastIndex)
                if (to == from) return@mapCurrentPage page
                val s = list.removeAt(from)
                list.add(to, s)
                page.copy(shapes = list)
            }
        }
    }

    /** Перемещение группы как единого блока по z-порядку. */
    fun moveGroup(groupId: String, delta: Int) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                val ids = groupShapeIds(page, groupId)
                if (ids.isEmpty()) return@mapCurrentPage page
                val list = page.shapes.toMutableList()
                val groupShapes = list.filter { it.id in ids }
                val rest = list.filterNot { it.id in ids }
                val anchor = list.indexOfFirst { it.id in ids }.coerceAtLeast(0)
                val target = (anchor + delta).coerceIn(0, rest.size)
                val newList = rest.toMutableList()
                newList.addAll(target, groupShapes)
                page.copy(shapes = newList)
            }
        }
    }

    fun setHidden(id: String, hidden: Boolean) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id == id) it.copy(hidden = hidden) else it })
            }
        }
        if (hidden) _ui.update { it.copy(selection = it.selection - id) }
    }

    fun setLocked(id: String, locked: Boolean) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id == id) it.copy(locked = locked) else it })
            }
        }
    }

    fun setGroupHidden(groupId: String, hidden: Boolean) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                val ids = groupShapeIds(page, groupId)
                page.copy(shapes = page.shapes.map { if (it.id in ids) it.copy(hidden = hidden) else it })
            }
        }
        if (hidden) _ui.update { it.copy(selection = emptySet()) }
    }

    fun setGroupLocked(groupId: String, locked: Boolean) {
        structural { doc ->
            doc.mapCurrentPage { page ->
                val ids = groupShapeIds(page, groupId)
                page.copy(shapes = page.shapes.map { if (it.id in ids) it.copy(locked = locked) else it })
            }
        }
    }

    fun groupSelection() {
        val ids = _ui.value.selection
        if (ids.size < 2) return
        enteredGroups = emptyList()
        structural { doc ->
            doc.mapCurrentPage { page ->
                val selected = page.shapes.filter { it.id in ids }
                if (selected.size < 2) return@mapCurrentPage page
                val selectedGroupIds = selected.mapNotNull { it.group }.distinct()
                if (selectedGroupIds.size == 1 && selected.all { it.group == selectedGroupIds[0] }) {
                    return@mapCurrentPage page
                }
                val group = GroupInfo(name = nextGroupName(page))
                val byGroup = page.shapes.filter { it.group != null }.groupBy { it.group!! }
                val fullySelected = byGroup.filter { (_, list) -> list.all { it.id in ids } }.keys
                val shapes = page.shapes.map { s ->
                    when {
                        s.id !in ids -> s
                        s.group != null && s.group in fullySelected -> s
                        else -> s.copy(group = group.id)
                    }
                }
                val groups = page.groups.map { g ->
                    if (g.id in fullySelected) g.copy(parent = group.id) else g
                } + group
                page.copy(shapes = shapes, groups = groups)
            }
        }
    }

    fun ungroupSelection() {
        val st = _ui.value
        enteredGroups = emptyList()
        val page = st.doc.page()
        val gid = st.selectedGroup ?: return
        structural { doc ->
            doc.mapCurrentPage { p ->
                val group = p.groups.firstOrNull { it.id == gid } ?: return@mapCurrentPage p
                val parent = group.parent
                val shapes = p.shapes.map { if (it.group == gid) it.copy(group = parent) else it }
                val groups = p.groups
                    .filterNot { it.id == gid }
                    .map { g -> if (g.parent == gid) g.copy(parent = parent) else g }
                p.copy(shapes = shapes, groups = groups)
            }
        }
    }

    fun setGroupCollapsed(groupId: String, collapsed: Boolean) {
        mutateDoc { doc ->
            doc.mapCurrentPage { page ->
                page.copy(groups = page.groups.map { if (it.id == groupId) it.copy(collapsed = collapsed) else it })
            }
        }
    }

    fun renameGroup(groupId: String, name: String) {
        if (name.isBlank()) return
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(groups = page.groups.map { if (it.id == groupId) it.copy(name = name.trim()) else it })
            }
        }
    }

    private fun nextGroupName(page: Page): String {
        var n = page.groups.size + 1
        val names = page.groups.mapTo(HashSet()) { it.name }
        while ("Группа $n" in names) n++
        return "Группа $n"
    }

    fun alignSelection(mode: AlignMode) {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        val b = _ui.value.selectionBounds ?: return
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { s ->
                    if (s.id !in ids) s else when (mode) {
                        AlignMode.LEFT -> s.copy(x = b.left)
                        AlignMode.CENTER_H -> s.copy(x = b.centerX - s.w / 2f)
                        AlignMode.RIGHT -> s.copy(x = b.right - s.w)
                        AlignMode.TOP -> s.copy(y = b.top)
                        AlignMode.CENTER_V -> s.copy(y = b.centerY - s.h / 2f)
                        AlignMode.BOTTOM -> s.copy(y = b.bottom - s.h)
                    }
                })
            }
        }
    }

    fun distributeHorizontally() {
        val ids = _ui.value.selection
        val page = _ui.value.doc.page()
        val selected = page.shapes.filter { it.id in ids }.sortedBy { it.x }
        if (selected.size < 3) return
        val left = selected.first().x
        val right = selected.last().x + selected.last().w
        val totalW = selected.sumOf { it.w.toDouble() }.toFloat()
        val gap = ((right - left) - totalW) / (selected.size - 1)
        var cursor = left
        val targets = selected.associate { s ->
            val nx = cursor
            cursor += s.w + gap
            s.id to nx
        }
        structural { doc ->
            doc.mapCurrentPage { p ->
                p.copy(shapes = p.shapes.map { s -> targets[s.id]?.let { s.copy(x = it) } ?: s })
            }
        }
    }

    fun distributeVertically() {
        val ids = _ui.value.selection
        val page = _ui.value.doc.page()
        val selected = page.shapes.filter { it.id in ids }.sortedBy { it.y }
        if (selected.size < 3) return
        val top = selected.first().y
        val bottom = selected.last().y + selected.last().h
        val totalH = selected.sumOf { it.h.toDouble() }.toFloat()
        val gap = ((bottom - top) - totalH) / (selected.size - 1)
        var cursor = top
        val targets = selected.associate { s ->
            val ny = cursor
            cursor += s.h + gap
            s.id to ny
        }
        structural { doc ->
            doc.mapCurrentPage { p ->
                p.copy(shapes = p.shapes.map { s -> targets[s.id]?.let { s.copy(y = it) } ?: s })
            }
        }
    }

    fun makeSameWidth() {
        val ids = _ui.value.selection
        val page = _ui.value.doc.page()
        val ref = page.shapes.lastOrNull { it.id in ids } ?: return
        if (ids.size < 2) return
        structural { doc -> doc.mapCurrentPage { p -> p.copy(shapes = p.shapes.map { if (it.id in ids) it.copy(w = ref.w) else it }) } }
    }

    fun makeSameHeight() {
        val ids = _ui.value.selection
        val page = _ui.value.doc.page()
        val ref = page.shapes.lastOrNull { it.id in ids } ?: return
        if (ids.size < 2) return
        structural { doc -> doc.mapCurrentPage { p -> p.copy(shapes = p.shapes.map { if (it.id in ids) it.copy(h = ref.h) else it }) } }
    }

    fun clearPage() {
        structural { doc -> doc.mapCurrentPage { it.copy(shapes = emptyList(), groups = emptyList()) } }
        select(null)
    }

    // ---------- экраны ----------

    fun addPage(template: PageTemplate = PageTemplate.EMPTY) {
        structural { doc ->
            val n = doc.pages.size + 1
            val base = if (template == PageTemplate.EMPTY) "Экран $n" else template.title
            val taken = doc.pages.map { it.name }.toSet()
            val name = if (base !in taken) base else "$base $n"
            val old = doc.page()
            val shapes = buildTemplateShapes(template, old.w, old.h)
            val page = Page(name = name, w = old.w, h = old.h, shapes = shapes)
            doc.copy(pages = doc.pages + page, currentPage = doc.pages.size)
        }
        select(null)
        fitToScreen(1f)
    }

    /** Добавить фрейм на бесконечном холсте, не меняя текущий редактируемый экран. */
    fun addFrame(template: PageTemplate = PageTemplate.EMPTY) {
        structural { doc ->
            val n = doc.pages.size + 1
            val base = if (template == PageTemplate.EMPTY) "Экран $n" else template.title
            val taken = doc.pages.map { it.name }.toSet()
            val name = if (base !in taken) base else "$base $n"
            val ref = doc.pages.lastOrNull() ?: Page()
            val pos = doc.nextFramePos()
            val page = Page(
                name = name,
                w = ref.w,
                h = ref.h,
                shapes = buildTemplateShapes(template, ref.w, ref.h),
                frameX = pos.x,
                frameY = pos.y
            )
            doc.copy(pages = doc.pages + page)
        }
    }

    /** Переместить фрейм по бесконечному холсту (без записи в историю — это раскладка). */
    fun moveFrame(index: Int, x: Float, y: Float) {
        val doc = _ui.value.doc
        val page = doc.pages.getOrNull(index) ?: return
        if (page.frameX == x && page.frameY == y) return
        mutateDoc { d ->
            if (index !in d.pages.indices) d
            else d.copy(pages = d.pages.toMutableList().also {
                it[index] = it[index].copy(frameX = x, frameY = y)
            })
        }
    }

    /** Переместить фрейм в авто-раскладку (сбросить ручную позицию). */
    fun resetFramePosition(index: Int) {
        val doc = _ui.value.doc
        if (index !in doc.pages.indices) return
        mutateDoc { d ->
            d.copy(pages = d.pages.toMutableList().also {
                it[index] = it[index].copy(frameX = null, frameY = null)
            })
        }
    }

    fun prevPage() {
        val i = _ui.value.doc.safePageIndex()
        if (i > 0) selectPage(i - 1)
    }

    fun nextPage() {
        val i = _ui.value.doc.safePageIndex()
        if (i < _ui.value.doc.pages.lastIndex) selectPage(i + 1)
    }

    fun duplicatePage(index: Int) {
        val page = _ui.value.doc.pages.getOrNull(index) ?: return
        val pos = page.framePos(index)
        val copy = clonePage(page, "${page.name} копия").copy(
            frameX = pos.x + page.w + FRAME_GAP,
            frameY = pos.y
        )
        structural { doc ->
            val pages = doc.pages.toMutableList()
            val at = (index + 1).coerceIn(0, pages.size)
            pages.add(at, copy)
            doc.copy(pages = pages, currentPage = at)
        }
        select(null)
    }

    fun copyPage(index: Int) {
        val page = _ui.value.doc.pages.getOrNull(index) ?: return
        pageClipboard = clonePage(page, page.name)
    }

    /** Копирует экран в буфер и убирает его из текущего проекта (перенос в другой проект). */
    fun movePage(index: Int) {
        val doc = _ui.value.doc
        if (doc.pages.size <= 1) return
        copyPage(index)
        deletePage(index)
    }

    fun hasPageClipboard(): Boolean = pageClipboard != null

    fun pastePage() {
        val clip = pageClipboard ?: return
        val page = clonePage(clip, clip.name)
        structural { doc ->
            val pages = doc.pages.toMutableList()
            val at = (doc.currentPage + 1).coerceIn(0, pages.size)
            pages.add(at, page)
            doc.copy(pages = pages, currentPage = at)
        }
        select(null)
    }

    private fun clonePage(page: Page, name: String): Page {
        val shapeIds = HashMap<String, String>()
        for (s in page.shapes) shapeIds[s.id] = newId()
        val groupIds = HashMap<String, String>()
        for (g in page.groups) groupIds[g.id] = newId()
        val shapes = page.shapes.map { s ->
            s.copy(
                id = shapeIds[s.id] ?: newId(),
                group = s.group?.let { groupIds[it] }
            )
        }
        val groups = page.groups.map { g ->
            g.copy(
                id = groupIds[g.id] ?: newId(),
                parent = g.parent?.let { groupIds[it] }
            )
        }
        return Page(
            id = newId(),
            name = name,
            w = page.w,
            h = page.h,
            shapes = shapes,
            groups = groups,
            frameX = page.frameX,
            frameY = page.frameY
        )
    }

    fun selectPage(index: Int) {
        if (index !in _ui.value.doc.pages.indices) return
        endLive()
        _ui.update {
            it.copy(
                doc = it.doc.copy(currentPage = index),
                selection = emptySet(),
                marquee = null,
                guides = emptyList(),
                groupPath = emptyList(),
                textAt = null
            )
        }
        scheduleSave()
    }

    fun renamePage(index: Int, name: String) {
        if (name.isBlank() || index !in _ui.value.doc.pages.indices) return
        structural { doc ->
            doc.copy(pages = doc.pages.toMutableList().also { it[index] = it[index].copy(name = name.trim()) })
        }
    }

    fun deletePage(index: Int) {
        val doc = _ui.value.doc
        if (doc.pages.size <= 1 || index !in doc.pages.indices) return
        structural {
            val pages = doc.pages.toMutableList().also { it.removeAt(index) }
            val current = doc.currentPage.let { if (it > index) it - 1 else it }.coerceIn(0, pages.lastIndex)
            doc.copy(pages = pages, currentPage = current)
        }
        select(null)
    }

    // ---------- проекты ----------

    fun refreshProjects() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { store.list() }
            _ui.update { it.copy(projects = list) }
        }
    }

    fun openProject(id: String) {
        if (id == projectId) return
        viewModelScope.launch {
            saveCurrentNow()
            val doc = withContext(Dispatchers.IO) { store.load(id) } ?: return@launch
            projectId = id
            prefs.edit().putString(KEY_LAST, id).apply()
            past.clear()
            future.clear()
            liveBefore = null
            liveDirty = false
            dragInfo = null
            val list = withContext(Dispatchers.IO) { store.list() }
            _ui.update {
                it.copy(
                    currentProjectId = id,
                    doc = doc,
                    projects = list,
                    selection = emptySet(),
                    tool = Tool.DRAW,
                    marquee = null,
                    guides = emptyList(),
                    groupPath = emptyList(),
                    textAt = null
                )
            }
            refreshFlags()
            pendingFit = true
            resetView()
        }
    }

    fun newProject() {
        viewModelScope.launch {
            createProjectInternal("Проект ${_ui.value.projects.size + 1}")
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            val removedDoc = withContext(Dispatchers.IO) { store.load(id) }
            withContext(Dispatchers.IO) { store.delete(id) }
            cleanupLegacyImages(removedDoc)
            if (id == projectId) {
                projectId = null
                val list = withContext(Dispatchers.IO) { store.list() }
                if (list.isEmpty()) createProjectInternal("Проект 1") else openProject(list.first().id)
            } else {
                refreshProjects()
            }
        }
    }

    /** Удаляет старые скопированные картинки, если на них больше никто не ссылается. */
    private suspend fun cleanupLegacyImages(removed: Document?) {
        val refs = removed?.pages
            ?.flatMap { it.shapes }
            ?.mapNotNull { it.imagePath }
            ?.toSet()
            .orEmpty()
        if (refs.isEmpty()) return
        val remaining = withContext(Dispatchers.IO) {
            store.list().mapNotNull { store.load(it.id) }
        }
        val used = remaining
            .flatMap { it.pages }
            .flatMap { it.shapes }
            .mapNotNull { it.imagePath }
            .toSet()
        withContext(Dispatchers.IO) {
            refs.filterNot { it in used }.forEach { store.deleteImage(it) }
        }
    }

    fun renameProject(name: String) {
        if (name.isBlank()) return
        structural { it.copy(name = name.trim()) }
        _ui.update { st ->
            st.copy(projects = st.projects.map {
                if (it.id == projectId) it.copy(name = name.trim()) else it
            })
        }
    }

    companion object {
        private const val KEY_LAST = "last_project"
        private const val KEY_COLORS = "custom_colors"
        private const val KEY_THEME = "theme_mode"

        private fun readColors(raw: String?): List<Int> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
        }

        private fun readTheme(raw: String?): ThemeMode =
            runCatching { ThemeMode.valueOf(raw ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM)

        private fun readRecogMode(prefs: android.content.SharedPreferences): RecogMode {
            val raw = prefs.getString("recog_mode", null)
            if (raw != null) return runCatching { RecogMode.valueOf(raw) }.getOrDefault(RecogMode.MIXED)
            return if (prefs.getBoolean("freehand", false)) RecogMode.FREEHAND else RecogMode.MIXED
        }
    }
}

private fun Document.mapCurrentPage(block: (Page) -> Page): Document {
    if (pages.isEmpty()) return this
    val i = currentPage.coerceIn(0, pages.lastIndex)
    return copy(pages = pages.toMutableList().also { it[i] = block(it[i]) }, currentPage = i)
}
