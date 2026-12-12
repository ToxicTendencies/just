package com.justdraw.wireframe

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.justdraw.wireframe.data.ProjectInfo
import com.justdraw.wireframe.data.ProjectStore
import com.justdraw.wireframe.model.Bounds
import com.justdraw.wireframe.model.BlockDef
import com.justdraw.wireframe.model.Document
import com.justdraw.wireframe.model.Handle
import com.justdraw.wireframe.model.Page
import com.justdraw.wireframe.model.Recognizer
import com.justdraw.wireframe.model.Shape
import com.justdraw.wireframe.model.Tool
import com.justdraw.wireframe.model.boundsOfShapes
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
import kotlin.math.round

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
    val freehand: Boolean = false,
    val customColors: List<Int> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
) {
    val selectionBounds: Bounds? get() = boundsOfShapes(selectedShapes())

    val selectedGroup: String? get() = selectedShapes().firstOrNull()?.group

    fun selectedShapes(): List<Shape> = doc.page().shapes.filter { it.id in selection }
}

private data class DragInfo(
    val shapes: List<Shape>,
    val bounds: Bounds,
    val handle: Handle,
    val startWorld: Offset
)

enum class AlignMode { LEFT, CENTER_H, RIGHT, TOP, CENTER_V, BOTTOM }

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ProjectStore(app)
    private val prefs = app.getSharedPreferences("justdraw", 0)
    private val _ui = MutableStateFlow(
        EditorUi(
            grid = prefs.getBoolean("grid", true),
            snap = prefs.getBoolean("snap", true),
            freehand = prefs.getBoolean("freehand", false),
            customColors = readColors(prefs.getString(KEY_COLORS, null))
        )
    )
    val ui = _ui.asStateFlow()

    private var projectId: String? = null
    private var saveJob: Job? = null
    private var viewInitialized = false
    private var pendingFit = false

    private val past = ArrayDeque<Document>()
    private val future = ArrayDeque<Document>()
    private var liveBefore: Document? = null
    private var liveDirty = false
    private var dragInfo: DragInfo? = null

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
                tool = Tool.DRAW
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
        val prev = past.removeLastOrNull() ?: return
        future.addLast(_ui.value.doc)
        _ui.update { it.copy(doc = prev, selection = emptySet()) }
        scheduleSave()
        refreshFlags()
    }

    fun redo() {
        endLive()
        val next = future.removeLastOrNull() ?: return
        past.addLast(_ui.value.doc)
        _ui.update { it.copy(doc = next, selection = emptySet()) }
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
        prefs.edit().putBoolean("freehand", value).apply()
        _ui.update { it.copy(freehand = value) }
    }

    fun setTool(tool: Tool) {
        endLive()
        _ui.update { it.copy(tool = tool) }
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
        val scale = fitScaleFor(page.w, page.h, st.canvasSize)
        val offset = pageOffsetFor(page.w, page.h, st.canvasSize, scale)
        _ui.update { it.copy(scale = scale, offset = offset) }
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
            return
        }
        val shape = Recognizer.recognize(world, _ui.value.freehand) ?: return
        addShape(shape)
    }

    fun addShape(shape: Shape) {
        structural { doc -> doc.mapCurrentPage { it.copy(shapes = it.shapes + shape) } }
        _ui.update { it.copy(selection = setOf(shape.id)) }
    }

    fun addBlock(def: BlockDef) {
        val st = _ui.value
        val page = st.doc.page()
        val center = toWorld(Offset(st.canvasSize.width / 2f, st.canvasSize.height / 2f))
        val shape = placeShape(def, center.x, center.y, page.w, page.h)
        addShape(shape)
        setTool(Tool.SELECT)
    }

    // ---------- выделение ----------

    fun select(id: String?) {
        val page = _ui.value.doc.page()
        if (id == null) {
            _ui.update { it.copy(selection = emptySet()) }
            return
        }
        val shape = page.shapes.firstOrNull { it.id == id }
        if (shape == null) {
            _ui.update { it.copy(selection = emptySet()) }
            return
        }
        _ui.update { it.copy(selection = expandGroup(shape, page.shapes)) }
    }

    fun setSelection(ids: Set<String>) {
        _ui.update { it.copy(selection = ids) }
    }

    fun toggleSelection(id: String) {
        val page = _ui.value.doc.page()
        val shape = page.shapes.firstOrNull { it.id == id } ?: return
        val ids = expandGroup(shape, page.shapes)
        _ui.update {
            val next = it.selection.toMutableSet()
            if (next.containsAll(ids)) next.removeAll(ids) else next.addAll(ids)
            it.copy(selection = next)
        }
    }

    fun selectAll() {
        val ids = _ui.value.doc.page().shapes.filter { !it.hidden && !it.locked }.map { it.id }.toSet()
        _ui.update { it.copy(selection = ids) }
    }

    private fun expandGroup(shape: Shape, all: List<Shape>): Set<String> {
        val g = shape.group ?: return setOf(shape.id)
        return all.filter { it.group == g && !it.hidden }.map { it.id }.toSet()
    }

    fun topmostAt(world: Offset): Shape? {
        val page = _ui.value.doc.page()
        return page.shapes.lastOrNull { !it.hidden && !it.locked && it.hitTest(world.x, world.y, 8f) }
    }

    // ---------- перемещение / ресайз ----------

    fun beginSelectDrag(screen: Offset) {
        val st = _ui.value
        val world = toWorld(screen)
        val page = st.doc.page()
        val selected = st.selection.mapNotNull { id -> page.shapes.firstOrNull { it.id == id } }
            .filter { !it.locked }
        val selectedBounds = boundsOfShapes(selected)
        if (selectedBounds != null) {
            val rect = screenRect(selectedBounds, st.scale, st.offset)
            val handle = handlePoints(rect)
                .firstOrNull { (_, p) -> (screen - p).getDistance() <= 30f }
                ?.first
            if (handle != null) {
                beginLive()
                dragInfo = DragInfo(selected, selectedBounds, handle, world)
                return
            }
        }
        val hit = topmostAt(world)
        if (hit == null) {
            select(null)
            dragInfo = null
            return
        }
        val ids = expandGroup(hit, page.shapes)
        if (ids != st.selection) _ui.update { it.copy(selection = ids) }
        val shapes = page.shapes.filter { it.id in ids }
        val b = boundsOfShapes(shapes) ?: return
        beginLive()
        dragInfo = DragInfo(shapes, b, Handle.MOVE, world)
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

        var nx = o.left
        var ny = o.top
        var nw = o.width
        var nh = o.height

        when (d.handle) {
            Handle.MOVE -> {
                nx = o.left + dx
                ny = o.top + dy
                if (st.snap) {
                    nx = snapMoveX(nx, o.width, page.w)
                    ny = snapMoveY(ny, o.height, page.h)
                }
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
        }

        if (nw < 8f) {
            if (d.handle == Handle.TL || d.handle == Handle.BL || d.handle == Handle.L) nx = o.right - 8f
            nw = 8f
        }
        if (nh < 8f) {
            if (d.handle == Handle.TL || d.handle == Handle.T || d.handle == Handle.TR) ny = o.bottom - 8f
            nh = 8f
        }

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

    private fun snapMoveX(v: Float, w: Float, pageW: Float): Float {
        val step = _ui.value.doc.gridSize.coerceAtLeast(1f)
        var r = v.snapTo(step)
        if (abs(v) < 5f) r = 0f
        if (abs(v + w - pageW) < 5f) r = pageW - w
        if (abs(v + w / 2f - pageW / 2f) < 6f) r = pageW / 2f - w / 2f
        return r
    }

    private fun snapMoveY(v: Float, h: Float, pageH: Float): Float {
        val step = _ui.value.doc.gridSize.coerceAtLeast(1f)
        var r = v.snapTo(step)
        if (abs(v) < 5f) r = 0f
        if (abs(v + h - pageH) < 5f) r = pageH - h
        if (abs(v + h / 2f - pageH / 2f) < 6f) r = pageH / 2f - h / 2f
        return r
    }

    fun endSelectDrag() {
        dragInfo = null
        endLive()
    }

    fun cancelSelectDrag() {
        dragInfo = null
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
        structural { doc -> doc.mapCurrentPage { page -> page.copy(shapes = page.shapes.filterNot { it.id in ids }) } }
        _ui.update { it.copy(selection = emptySet()) }
    }

    fun duplicateSelected() {
        val st = _ui.value
        val ids = st.selection
        if (ids.isEmpty()) return
        val page = st.doc.page()
        val originals = page.shapes.filter { it.id in ids }
        if (originals.isEmpty()) return
        val groupMap = HashMap<String, String>()
        val copies = originals.map { shape ->
            val newGroup = shape.group?.let { g -> groupMap.getOrPut(g) { newId() } }
            shape.copy(id = newId(), x = shape.x + 12f, y = shape.y + 12f, group = newGroup)
        }
        structural { doc -> doc.mapCurrentPage { it.copy(shapes = it.shapes + copies) } }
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

    fun groupSelection() {
        val ids = _ui.value.selection
        if (ids.size < 2) return
        val groupId = newId()
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id in ids) it.copy(group = groupId) else it })
            }
        }
    }

    fun ungroupSelection() {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        structural { doc ->
            doc.mapCurrentPage { page ->
                page.copy(shapes = page.shapes.map { if (it.id in ids) it.copy(group = null) else it })
            }
        }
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

    fun clearPage() {
        structural { doc -> doc.mapCurrentPage { it.copy(shapes = emptyList()) } }
        select(null)
    }

    // ---------- экраны ----------

    fun addPage() {
        structural { doc ->
            val n = doc.pages.size + 1
            doc.copy(pages = doc.pages + Page(name = "Экран $n"), currentPage = doc.pages.size)
        }
        select(null)
    }

    fun selectPage(index: Int) {
        if (index !in _ui.value.doc.pages.indices) return
        endLive()
        _ui.update { it.copy(doc = it.doc.copy(currentPage = index), selection = emptySet()) }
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
                    tool = Tool.DRAW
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
            withContext(Dispatchers.IO) { store.delete(id) }
            if (id == projectId) {
                projectId = null
                val list = withContext(Dispatchers.IO) { store.list() }
                if (list.isEmpty()) createProjectInternal("Проект 1") else openProject(list.first().id)
            } else {
                refreshProjects()
            }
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

        private fun readColors(raw: String?): List<Int> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
        }
    }
}

private fun Document.mapCurrentPage(block: (Page) -> Page): Document {
    if (pages.isEmpty()) return this
    val i = currentPage.coerceIn(0, pages.lastIndex)
    return copy(pages = pages.toMutableList().also { it[i] = block(it[i]) }, currentPage = i)
}
