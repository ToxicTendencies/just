package com.justdraw.wireframe.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.EditorUi
import com.justdraw.wireframe.EditorViewModel
import com.justdraw.wireframe.ThemeMode
import com.justdraw.wireframe.model.Tool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(vm: EditorViewModel) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val resolver = LocalFontFamilyResolver.current
    val measurer = remember(resolver) { TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr) }

    var replaceImageId by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val target = replaceImageId
            if (target != null) vm.replaceImageShape(target, uri) else vm.addImage(uri)
        }
        replaceImageId = null
    }

    fun pickImage() {
        replaceImageId = null
        imagePicker.launch(arrayOf("image/*"))
    }

    fun replaceImage(id: String) {
        replaceImageId = id
        imagePicker.launch(arrayOf("image/*"))
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    var showBlocks by remember { mutableStateOf(false) }
    var showProps by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showOverview by remember { mutableStateOf(false) }
    var zen by remember { mutableStateOf(false) }
    var zenHidden by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var renameProjectDialog by remember { mutableStateOf(false) }
    var renamePageIndex by remember { mutableStateOf<Int?>(null) }
    var pageMenuIndex by remember { mutableStateOf<Int?>(null) }
    var deletePageIndex by remember { mutableStateOf<Int?>(null) }
    var deleteProjectDialog by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var textDialogOpen by remember { mutableStateOf(false) }
    var textEditId by remember { mutableStateOf<String?>(null) }
    var textInitial by remember { mutableStateOf("Текст") }

    fun exitZen() {
        zen = false
        zenHidden = false
        vm.fitToScreen()
    }

    BackHandler(enabled = zen) {
        if (zenHidden) zenHidden = false else exitZen()
    }

    fun safeName(name: String): String =
        name.replace(Regex("[^A-Za-zА-Яа-я0-9_-]+"), "_").trim('_').ifBlank { "screen" }

    fun export(share: Boolean) {
        menuOpen = false
        val page = ui.doc.page()
        val pageColor = ui.doc.pageColor
        scope.launch {
            try {
                val bitmap = renderPageBitmap(page, measurer, pageColor = pageColor)
                val fileName = "JustDraw_${safeName(page.name)}.png"
                if (share) {
                    val file = exportToCache(context, bitmap, fileName)
                    shareFile(context, file)
                } else {
                    val ok = saveToGallery(context, bitmap, fileName)
                    snackbar.showSnackbar(if (ok) "PNG сохранён в галерею" else "Не удалось сохранить в галерею")
                }
            } catch (t: Throwable) {
                snackbar.showSnackbar("Ошибка экспорта: ${t.message ?: "неизвестная"}")
            }
        }
    }

    fun exportAll(share: Boolean) {
        menuOpen = false
        val pages = ui.doc.pages
        val pageColor = ui.doc.pageColor
        scope.launch {
            try {
                val files = withContext(Dispatchers.Default) {
                    pages.mapIndexed { i, p ->
                        val bitmap = renderPageBitmap(p, measurer, pageColor = pageColor)
                        val name = "JustDraw_${i + 1}_${safeName(p.name)}.png"
                        bitmap to name
                    }
                }
                if (share) {
                    val out = withContext(Dispatchers.IO) {
                        files.map { (bmp, name) -> exportToCache(context, bmp, name) }
                    }
                    shareFiles(context, out)
                } else {
                    val ok = withContext(Dispatchers.IO) {
                        files.count { (bmp, name) -> saveToGallery(context, bmp, name) }
                    }
                    snackbar.showSnackbar("Сохранено экранов: $ok из ${pages.size}")
                }
            } catch (t: Throwable) {
                snackbar.showSnackbar("Ошибка экспорта: ${t.message ?: "неизвестная"}")
            }
        }
    }

    fun exportPdfFile(share: Boolean) {
        menuOpen = false
        val pages = ui.doc.pages
        val pageColor = ui.doc.pageColor
        scope.launch {
            try {
                val file = exportPdf(context, pages, measurer, pageColor)
                if (share) {
                    sharePdf(context, file)
                } else {
                    val ok = savePdfToDownloads(context, file, "JustDraw.pdf")
                    snackbar.showSnackbar(
                        if (ok) "PDF сохранён в Загрузки/JustDraw" else "Не удалось сохранить PDF"
                    )
                }
            } catch (t: Throwable) {
                snackbar.showSnackbar("Ошибка PDF: ${t.message ?: "неизвестная"}")
            }
        }
    }

    if (showOverview) {
        PagesOverview(
            vm = vm,
            ui = ui,
            measurer = measurer,
            onClose = { showOverview = false }
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ProjectsDrawer(
                ui = ui,
                onOpen = { id -> vm.openProject(id) },
                onNew = {
                    vm.newProject()
                    scope.launch { drawerState.close() }
                },
                onDelete = { id -> vm.deleteProject(id) },
                onClose = { scope.launch { drawerState.close() } }
            )
        }
    ) {
        if (!ui.loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (zen) {
            Box(Modifier.fillMaxSize()) {
                EditorCanvas(vm, ui, measurer, Modifier.fillMaxSize())
                if (zenHidden) {
                    // Интерфейс скрыт: тап по экрану возвращает кнопки.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.none { it.pressed }) break
                                        ev.changes.forEach { it.consume() }
                                    }
                                    zenHidden = false
                                }
                            }
                    )
                } else {
                    ZenOverlay(
                        ui = ui,
                        pageIndex = ui.doc.safePageIndex(),
                        pageCount = ui.doc.pages.size,
                        onNewPage = {
                            vm.addPage()
                            vm.fitToScreen(1f)
                        },
                        onPrevPage = {
                            vm.prevPage()
                            vm.fitToScreen(1f)
                        },
                        onNextPage = {
                            vm.nextPage()
                            vm.fitToScreen(1f)
                        },
                        onExit = { exitZen() },
                        onBlocks = {
                            showBlocks = true
                            showProps = false
                            showLayers = false
                        },
                        onDraw = { vm.setTool(Tool.DRAW) },
                        onSelect = { vm.setTool(Tool.SELECT) },
                        onText = {
                            textEditId = null
                            textInitial = "Текст"
                            textDialogOpen = true
                        },
                        onLayers = {
                            showLayers = true
                            showBlocks = false
                            showProps = false
                        },
                        onForward = { vm.bringForward() },
                        onBackward = { vm.sendBackward() },
                        onHide = { zenHidden = true }
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = {
                                vm.refreshProjects()
                                scope.launch { drawerState.open() }
                            }) {
                                Icon(Icons.Default.Menu, contentDescription = "Проекты")
                            }
                        },
                        title = {
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { renameProjectDialog = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    ui.doc.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    ui.doc.page().name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { vm.undo() }, enabled = ui.canUndo) {
                                Icon(UndoIcon, contentDescription = "Отменить")
                            }
                            IconButton(onClick = { vm.redo() }, enabled = ui.canRedo) {
                                Icon(RedoIcon, contentDescription = "Повторить")
                            }
                            IconButton(onClick = {
                                zen = true
                                zenHidden = false
                                vm.fitToScreen(1f)
                            }) {
                                Icon(FullscreenIcon, contentDescription = "Полный экран")
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Ещё")
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    MenuItem("Все экраны…") {
                                        menuOpen = false
                                        showOverview = true
                                    }
                                    MenuItem("Полный экран") {
                                        menuOpen = false
                                        zen = true
                                        zenHidden = false
                                        vm.fitToScreen(1f)
                                    }
                                    MenuItem("Вписать в экран") {
                                        menuOpen = false
                                        vm.resetView()
                                    }
                                    MenuItem("Холст и сетка…") {
                                        menuOpen = false
                                        showSettings = true
                                    }
                                    MenuItem("Слои…") {
                                        menuOpen = false
                                        showLayers = true
                                    }
                                    MenuItem("Выделить всё") {
                                        menuOpen = false
                                        vm.selectAll()
                                    }
                                    MenuItem("Вставить фото…") {
                                        menuOpen = false
                                        pickImage()
                                    }
                                    HorizontalDivider()
                                    MenuItem("Поделиться PNG") { export(true) }
                                    MenuItem("Сохранить в галерею") { export(false) }
                                    MenuItem("Поделиться всеми экранами") { exportAll(true) }
                                    MenuItem("Сохранить все экраны") { exportAll(false) }
                                    MenuItem("Поделиться PDF") { exportPdfFile(true) }
                                    MenuItem("Сохранить PDF в Загрузки") { exportPdfFile(false) }
                                    MenuItem("Вставить экран", enabled = vm.hasPageClipboard()) {
                                        menuOpen = false
                                        vm.pastePage()
                                    }
                                    MenuItem("Очистить экран") {
                                        menuOpen = false
                                        clearDialog = true
                                    }
                                    HorizontalDivider()
                                    MenuCheckItem("Сетка", ui.grid) {
                                        vm.setGrid(!ui.grid)
                                        menuOpen = false
                                    }
                                    MenuCheckItem("Привязка к сетке", ui.snap) {
                                        vm.setSnap(!ui.snap)
                                        menuOpen = false
                                    }
                                    MenuCheckItem("Рисовать от руки", ui.freehand) {
                                        vm.setFreehand(!ui.freehand)
                                        menuOpen = false
                                    }
                                    HorizontalDivider()
                                    MenuCheckItem("Тема: системная", ui.themeMode == ThemeMode.SYSTEM) {
                                        vm.setThemeMode(ThemeMode.SYSTEM)
                                        menuOpen = false
                                    }
                                    MenuCheckItem("Светлая тема", ui.themeMode == ThemeMode.LIGHT) {
                                        vm.setThemeMode(ThemeMode.LIGHT)
                                        menuOpen = false
                                    }
                                    MenuCheckItem("Тёмная тема", ui.themeMode == ThemeMode.DARK) {
                                        vm.setThemeMode(ThemeMode.DARK)
                                        menuOpen = false
                                    }
                                    HorizontalDivider()
                                    MenuItem("Переименовать проект") {
                                        menuOpen = false
                                        renameProjectDialog = true
                                    }
                                    MenuItem("Удалить проект") {
                                        menuOpen = false
                                        deleteProjectDialog = true
                                    }
                                    MenuItem("О приложении") {
                                        menuOpen = false
                                        aboutDialog = true
                                    }
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 10.dp
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            if (ui.selection.isNotEmpty()) {
                                QuickActions(
                                    canGroup = ui.canGroupSelection(),
                                    canUngroup = ui.selectedGroup != null,
                                    onProps = {
                                        showProps = true
                                        showBlocks = false
                                    },
                                    onDuplicate = { vm.duplicateSelected() },
                                    onForward = { vm.bringForward() },
                                    onBackward = { vm.sendBackward() },
                                    onGroup = { vm.groupSelection() },
                                    onUngroup = { vm.ungroupSelection() },
                                    onDelete = { vm.deleteSelected() }
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                ToolButton(PencilIcon, "Рисовать", ui.tool == Tool.DRAW) {
                                    vm.setTool(Tool.DRAW)
                                }
                                ToolButton(CursorIcon, "Выбор", ui.tool == Tool.SELECT) {
                                    vm.setTool(Tool.SELECT)
                                }
                                ToolButton(TextIcon, "Текст", false) {
                                    textEditId = null
                                    textInitial = "Текст"
                                    textDialogOpen = true
                                }
                                ToolButton(BlocksIcon, "Блоки", false) {
                                    showBlocks = true
                                    showProps = false
                                    showLayers = false
                                    showSettings = false
                                }
                                ToolButton(LayersIcon, "Слои", false) {
                                    showLayers = true
                                    showBlocks = false
                                    showProps = false
                                    showSettings = false
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    PagesRow(
                        ui = ui,
                        onSelect = { vm.selectPage(it) },
                        onAdd = { vm.addPage() },
                        onAll = { showOverview = true },
                        onLongPress = { pageMenuIndex = it }
                    )
                    EditorCanvas(vm, ui, measurer, Modifier.weight(1f))
                }
            }
        }
    }

    if (showBlocks) {
        BlocksSheet(
            measurer = measurer,
            onPick = { def -> vm.addBlock(def) },
            onPickImage = { pickImage() },
            onDismiss = { showBlocks = false }
        )
    }

    if (showProps) {
        PropertiesSheet(
            vm = vm,
            ui = ui,
            onReplaceImage = { id -> replaceImage(id) },
            onDismiss = { showProps = false }
        )
    }

    if (showLayers) {
        LayersSheet(vm = vm, ui = ui, onDismiss = { showLayers = false })
    }

    if (showSettings) {
        CanvasSettingsSheet(vm = vm, ui = ui, onDismiss = { showSettings = false })
    }

    if (renameProjectDialog) {
        TextInputDialog(
            title = "Название проекта",
            label = "Проект",
            initial = ui.doc.name,
            onDismiss = { renameProjectDialog = false },
            onConfirm = {
                vm.renameProject(it)
                renameProjectDialog = false
            }
        )
    }

    if (textDialogOpen) {
        val editId = textEditId
        TextInputDialog(
            title = if (editId == null) "Добавить текст" else "Изменить текст",
            label = "Текст",
            initial = textInitial,
            onDismiss = { textDialogOpen = false },
            onConfirm = { value ->
                if (editId == null) vm.addText(value) else vm.updateShapeText(editId, value)
                textDialogOpen = false
            }
        )
    }

    renamePageIndex?.let { index ->
        val page = ui.doc.pages.getOrNull(index)
        if (page == null) {
            renamePageIndex = null
        } else {
            TextInputDialog(
                title = "Название экрана",
                label = "Экран",
                initial = page.name,
                onDismiss = { renamePageIndex = null },
                onConfirm = {
                    vm.renamePage(index, it)
                    renamePageIndex = null
                }
            )
        }
    }

    pageMenuIndex?.let { index ->
        val page = ui.doc.pages.getOrNull(index)
        if (page == null) {
            pageMenuIndex = null
        } else {
            AlertDialog(
                onDismissRequest = { pageMenuIndex = null },
                title = { Text(page.name) },
                text = {
                    Column {
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.selectPage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Открыть") }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            renamePageIndex = index
                        }, modifier = Modifier.fillMaxWidth()) { Text("Переименовать") }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.duplicatePage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Дублировать") }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.copyPage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Копировать") }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.movePage(index)
                        }, modifier = Modifier.fillMaxWidth(), enabled = ui.doc.pages.size > 1) {
                            Text("Перенести в другой проект")
                        }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.selectPage(index)
                            vm.pastePage()
                        }, modifier = Modifier.fillMaxWidth(), enabled = vm.hasPageClipboard()) {
                            Text("Вставить после")
                        }
                        if (ui.doc.pages.size > 1) {
                            TextButton(onClick = {
                                pageMenuIndex = null
                                deletePageIndex = index
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("Удалить экран", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pageMenuIndex = null }) { Text("Закрыть") }
                }
            )
        }
    }

    deletePageIndex?.let { index ->
        ConfirmDialog(
            title = "Удалить экран?",
            text = "Все фигуры на этом экране будут удалены.",
            onDismiss = { deletePageIndex = null },
            onConfirm = {
                vm.deletePage(index)
                deletePageIndex = null
            }
        )
    }

    if (deleteProjectDialog) {
        ConfirmDialog(
            title = "Удалить проект?",
            text = "«${ui.doc.name}» будет удалён без возможности восстановления.",
            onDismiss = { deleteProjectDialog = false },
            onConfirm = {
                deleteProjectDialog = false
                ui.currentProjectId?.let { vm.deleteProject(it) }
            }
        )
    }

    if (clearDialog) {
        ConfirmDialog(
            title = "Очистить экран?",
            text = "Все фигуры на текущем экране будут удалены. Отменить можно кнопкой «Отменить».",
            confirmLabel = "Очистить",
            onDismiss = { clearDialog = false },
            onConfirm = {
                clearDialog = false
                vm.clearPage()
            }
        )
    }

    if (aboutDialog) {
        AlertDialog(
            onDismissRequest = { aboutDialog = false },
            title = { Text("JustDraw") },
            text = {
                Text(
                    "Быстрые вайрфреймы на телефоне.\n\n" +
                        "Рисуйте пальцем: линии, прямоугольники, круги и многоугольники распознаются на лету. " +
                        "Тап по фигуре сразу включает «Выбор». Двойной тап и протяжка по пустому месту — рамка выделения. " +
                        "Двумя пальцами — масштаб и сдвиг холста. " +
                        "При перетаскивании появляются красные направляющие по другим объектам. " +
                        "Слои и группы вложены друг в друга, как в Figma. " +
                        "«Все экраны» — обзор, копирование и вставка экранов. " +
                        "Всё сохраняется на устройстве автоматически."
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutDialog = false }) { Text("Понятно") }
            }
        )
    }
}

/**
 * Полноэкранный оверлей по эскизу: сверху управление холстами,
 * слева инструменты и порядок фигур, справа слои и скрытие интерфейса.
 */
@Composable
private fun ZenOverlay(
    ui: EditorUi,
    pageIndex: Int,
    pageCount: Int,
    onNewPage: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onExit: () -> Unit,
    onBlocks: () -> Unit,
    onDraw: () -> Unit,
    onSelect: () -> Unit,
    onText: () -> Unit,
    onLayers: () -> Unit,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onHide: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        // Верх слева: новый / предыдущий / следующий холст
        Row(
            Modifier.align(Alignment.TopStart).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ZenBtn(Icons.Default.Add, "Новый холст", onClick = onNewPage)
            ZenBtn(
                Icons.Default.KeyboardArrowLeft,
                "Предыдущий холст",
                enabled = pageIndex > 0,
                onClick = onPrevPage
            )
            ZenBtn(
                Icons.Default.KeyboardArrowRight,
                "Следующий холст",
                enabled = pageIndex < pageCount - 1,
                onClick = onNextPage
            )
        }

        // Верх справа: выход из полного экрана
        ZenBtn(
            FullscreenExitIcon,
            "Выйти из полного экрана",
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            onClick = onExit
        )

        // Левая колонка: инструменты сверху, порядок фигур ниже
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 64.dp, bottom = 24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ZenBtn(BlocksIcon, "Блоки", onClick = onBlocks)
                ZenBtn(PencilIcon, "Рисовать", active = ui.tool == Tool.DRAW, onClick = onDraw)
                ZenBtn(CursorIcon, "Выбор", active = ui.tool == Tool.SELECT, onClick = onSelect)
                ZenBtn(TextIcon, "Текст", onClick = onText)
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ZenBtn(Icons.Default.KeyboardArrowUp, "Вперёд", onClick = onForward)
                ZenBtn(Icons.Default.KeyboardArrowDown, "Назад", onClick = onBackward)
            }
            Spacer(Modifier.weight(1.4f))
        }

        // Правая колонка: слои (высокая кнопка) и скрытие интерфейса
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 8.dp, top = 64.dp, bottom = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .width(44.dp)
                    .height(194.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onLayers)
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(LayersIcon, contentDescription = "Слои", modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            ZenBtn(EyeOffIcon, "Скрыть интерфейс", onClick = onHide)
            Spacer(Modifier.weight(1.4f))
        }
    }
}

@Composable
private fun ZenBtn(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.35f)
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun QuickActions(
    canGroup: Boolean,
    canUngroup: Boolean,
    onProps: () -> Unit,
    onDuplicate: () -> Unit,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickActionButton("Свойства", onProps)
        QuickActionButton("Копия", onDuplicate)
        QuickActionButton("Выше", onForward)
        QuickActionButton("Ниже", onBackward)
        if (canGroup) QuickActionButton("Группа", onGroup)
        if (canUngroup) QuickActionButton("Разгруппировать", onUngroup)
        QuickActionButton("Удалить", onDelete, destructive = true)
        Spacer(Modifier.size(4.dp))
    }
}

@Composable
private fun QuickActionButton(text: String, onClick: () -> Unit, destructive: Boolean = false) {
    TextButton(onClick = onClick) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PagesRow(
    ui: EditorUi,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onAll: () -> Unit,
    onLongPress: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val current = ui.doc.safePageIndex()
        ui.doc.pages.forEachIndexed { index, page ->
            val selected = index == current
            Surface(
                shape = RoundedCornerShape(50),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                shadowElevation = if (selected) 0.dp else 1.dp,
                modifier = Modifier.combinedClickable(
                    onClick = { onSelect(index) },
                    onLongClick = { onLongPress(index) }
                )
            ) {
                Text(
                    page.name,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.clickable(onClick = onAdd)
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = "Добавить экран",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(7.dp).size(16.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.clickable(onClick = onAll)
        ) {
            Icon(
                ScreensIcon,
                contentDescription = "Все экраны",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(7.dp).size(16.dp)
            )
        }
    }
}

@Composable
private fun MenuItem(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, fontSize = 14.sp) },
        onClick = onClick,
        enabled = enabled
    )
}

@Composable
private fun MenuCheckItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, fontSize = 14.sp) },
        onClick = onClick,
        trailingIcon = {
            if (checked) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    )
}
