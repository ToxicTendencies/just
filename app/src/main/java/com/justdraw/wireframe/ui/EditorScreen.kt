package com.justdraw.wireframe.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    var layersOpen by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showOverview by remember { mutableStateOf(false) }
    var zen by remember { mutableStateOf(false) }
    var zenHidden by remember { mutableStateOf(false) }
    var zenLayersOpen by remember { mutableStateOf(false) }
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

    // Тап по холсту в режиме «Текст»: точка уже запомнена в vm (ui.textAt) — открываем диалог.
    LaunchedEffect(ui.textAt) {
        if (ui.textAt != null) {
            textEditId = null
            textInitial = "Текст"
            textDialogOpen = true
        }
    }

    fun openTextEditor(id: String, current: String) {
        textEditId = id
        textInitial = current.ifBlank { "Текст" }
        textDialogOpen = true
    }

    fun exitZen() {
        zen = false
        zenHidden = false
        zenLayersOpen = false
        vm.fitToScreen()
    }

    BackHandler(enabled = zen) {
        if (zenHidden) zenHidden = false else exitZen()
    }

    // «Назад» в обычном режиме: сначала закрываем панель слоёв, затем выходим из группы.
    BackHandler(enabled = !zen && !drawerState.isOpen && (layersOpen || ui.groupPath.isNotEmpty())) {
        if (layersOpen) layersOpen = false else vm.exitGroupContext()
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
                EditorCanvas(
                    vm = vm,
                    ui = ui,
                    measurer = measurer,
                    modifier = Modifier.fillMaxSize(),
                    onEdgeSwipe = if (zenHidden) ({ zenHidden = false }) else null,
                    onEditText = { id ->
                        val shape = ui.doc.page().shapes.firstOrNull { it.id == id }
                        if (shape != null) openTextEditor(id, shape.text)
                    },
                    showGroupChip = !zenHidden,
                    groupChipZen = true
                )
                ZenOverlay(
                    ui = ui,
                    pageIndex = ui.doc.safePageIndex(),
                    pageCount = ui.doc.pages.size,
                    historyOnly = zenHidden,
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
                    },
                    onDraw = { vm.setTool(Tool.DRAW) },
                    onSelect = { vm.setTool(Tool.SELECT) },
                    onText = { vm.setTool(Tool.TEXT) },
                    onUndo = { vm.undo() },
                    onRedo = { vm.redo() },
                    onGroup = { vm.groupSelection() },
                    onUngroup = { vm.ungroupSelection() },
                    onHide = {
                        zenHidden = true
                        zenLayersOpen = false
                    }
                )
                if (!zenHidden) {
                    ZenLayersPanel(
                        vm = vm,
                        ui = ui,
                        expanded = zenLayersOpen,
                        onExpand = { zenLayersOpen = true },
                        onCollapse = { zenLayersOpen = false },
                        modifier = if (zenLayersOpen) {
                            Modifier.align(Alignment.CenterEnd).padding(top = 56.dp, bottom = 8.dp)
                        } else {
                            Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = 8.dp)
                        }
                    )
                    if (!zenLayersOpen && ui.selection.isNotEmpty()) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp)
                        ) {
                            SelectionBar(
                                canGroup = ui.canGroupSelection(),
                                canUngroup = ui.selectedGroup != null,
                                onProps = { showProps = true },
                                onDuplicate = { vm.duplicateSelected() },
                                onForward = { vm.bringForward() },
                                onBackward = { vm.sendBackward() },
                                onGroup = { vm.groupSelection() },
                                onUngroup = { vm.ungroupSelection() },
                                onDelete = { vm.deleteSelected() }
                            )
                        }
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopBarButton(Icons.Default.Menu, "Проекты") {
                            vm.refreshProjects()
                            scope.launch { drawerState.open() }
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { renameProjectDialog = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                ui.doc.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                ui.doc.page().name,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TopBarButton(UndoIcon, "Отменить", enabled = ui.canUndo) { vm.undo() }
                        TopBarButton(RedoIcon, "Повторить", enabled = ui.canRedo) { vm.redo() }
                        TopBarButton(FullscreenIcon, "Полный экран") {
                            layersOpen = false
                            zen = true
                            zenHidden = false
                            vm.fitToScreen(1f)
                        }
                        Box {
                            TopBarButton(Icons.Default.MoreVert, "Ещё") { menuOpen = true }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                MenuItem("Все экраны…") {
                                    menuOpen = false
                                    showOverview = true
                                }
                                MenuItem("Полный экран") {
                                    menuOpen = false
                                    layersOpen = false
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
                                    layersOpen = true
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
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Column(Modifier.fillMaxSize()) {
                        PagesRow(
                            ui = ui,
                            onSelect = { vm.selectPage(it) },
                            onAdd = { vm.addPage() },
                            onAll = { showOverview = true },
                            onLongPress = { pageMenuIndex = it }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        EditorCanvas(
                            vm = vm,
                            ui = ui,
                            measurer = measurer,
                            modifier = Modifier.weight(1f),
                            onEditText = { id ->
                                val shape = ui.doc.page().shapes.firstOrNull { it.id == id }
                                if (shape != null) openTextEditor(id, shape.text)
                            }
                        )
                    }

                    // Плавающий док инструментов (как в Figma) и контекстные действия выделения.
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (ui.selection.isNotEmpty()) {
                            SelectionBar(
                                canGroup = ui.canGroupSelection(),
                                canUngroup = ui.selectedGroup != null,
                                onProps = { showProps = true },
                                onDuplicate = { vm.duplicateSelected() },
                                onForward = { vm.bringForward() },
                                onBackward = { vm.sendBackward() },
                                onGroup = { vm.groupSelection() },
                                onUngroup = { vm.ungroupSelection() },
                                onDelete = { vm.deleteSelected() }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        EditorDock(
                            tool = ui.tool,
                            layersOpen = layersOpen,
                            onDraw = { vm.setTool(Tool.DRAW) },
                            onSelect = { vm.setTool(Tool.SELECT) },
                            onText = { vm.setTool(Tool.TEXT) },
                            onBlocks = { showBlocks = true },
                            onLayers = { layersOpen = !layersOpen }
                        )
                    }

                    // Боковая панель слоёв (как в Figma/Illustrator), а не нижняя шторка.
                    if (layersOpen) {
                        ZenLayersPanel(
                            vm = vm,
                            ui = ui,
                            expanded = true,
                            onExpand = {},
                            onCollapse = { layersOpen = false },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(
                                    top = 44.dp,
                                    bottom = if (ui.selection.isNotEmpty()) 152.dp else 88.dp
                                )
                        )
                    }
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
            onDismiss = {
                textDialogOpen = false
                if (textEditId == null) vm.clearTextAt()
            },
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
                        "Снизу — плавающий док инструментов, а над ним при выделении — быстрые действия: свойства, дублирование, порядок, группа и удаление. " +
                        "Слои и группы вложены друг в друга, как в Figma, и открываются боковой панелью справа. " +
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
    historyOnly: Boolean,
    onNewPage: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onExit: () -> Unit,
    onBlocks: () -> Unit,
    onDraw: () -> Unit,
    onSelect: () -> Unit,
    onText: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onHide: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        if (!historyOnly) {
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
        }

        // Левая колонка: инструменты сверху, история (отмена/повтор) ниже.
        // При скрытом интерфейсе остаются только отмена и повтор.
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 64.dp, bottom = 24.dp)
        ) {
            if (!historyOnly) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZenBtn(BlocksIcon, "Блоки", onClick = onBlocks)
                    ZenBtn(PencilIcon, "Рисовать", active = ui.tool == Tool.DRAW, onClick = onDraw)
                    ZenBtn(CursorIcon, "Выбор", active = ui.tool == Tool.SELECT, onClick = onSelect)
                    ZenBtn(TextIcon, "Текст", active = ui.tool == Tool.TEXT, onClick = onText)
                    if (ui.canGroupSelection()) {
                        ZenBtn(GroupIcon, "Группировать", onClick = onGroup)
                    }
                    if (ui.selectedGroup != null) {
                        ZenBtn(UngroupIcon, "Разгруппировать", onClick = onUngroup)
                    }
                }
            } else {
                Spacer(Modifier.height(194.dp))
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ZenBtn(UndoIcon, "Отменить", enabled = ui.canUndo, onClick = onUndo)
                ZenBtn(RedoIcon, "Повторить", enabled = ui.canRedo, onClick = onRedo)
            }
            Spacer(Modifier.weight(1.4f))
        }

        // Правая колонка: скрытие интерфейса (слои — отдельной полосой сверху)
        if (!historyOnly) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(end = 8.dp, top = 64.dp, bottom = 24.dp)
            ) {
                Spacer(Modifier.height(194.dp))
                Spacer(Modifier.weight(1f))
                ZenBtn(EyeOffIcon, "Скрыть интерфейс", onClick = onHide)
                Spacer(Modifier.weight(1.4f))
            }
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

/** Контекстная панель над доком: действия с выделением (как в Figma). */
@Composable
private fun SelectionBar(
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
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BarAction(TuneIcon, "Свойства", onClick = onProps)
        BarAction(DuplicateIcon, "Дублировать", onClick = onDuplicate)
        BarDivider()
        BarAction(ForwardIcon, "На передний план", onClick = onForward)
        BarAction(BackwardIcon, "На задний план", onClick = onBackward)
        if (canGroup) BarAction(GroupIcon, "Группировать", onClick = onGroup)
        if (canUngroup) BarAction(UngroupIcon, "Разгруппировать", onClick = onUngroup)
        BarDivider()
        BarAction(
            DeleteIcon,
            "Удалить",
            tint = MaterialTheme.colorScheme.error,
            onClick = onDelete
        )
    }
}

@Composable
private fun BarAction(
    icon: ImageVector,
    description: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BarDivider() {
    Box(
        Modifier
            .padding(horizontal = 3.dp)
            .width(1.dp)
            .height(24.dp)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    )
}

/** Плавающий нижний док инструментов (как в Figma). */
@Composable
private fun EditorDock(
    tool: Tool,
    layersOpen: Boolean,
    onDraw: () -> Unit,
    onSelect: () -> Unit,
    onText: () -> Unit,
    onBlocks: () -> Unit,
    onLayers: () -> Unit
) {
    Row(
        Modifier
            .shadow(12.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockButton(PencilIcon, "Рисовать", tool == Tool.DRAW, onDraw)
        DockButton(CursorIcon, "Выбор", tool == Tool.SELECT, onSelect)
        DockButton(TextIcon, "Текст", tool == Tool.TEXT, onText)
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .width(1.dp)
                .height(28.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        )
        DockButton(BlocksIcon, "Блоки", false, onBlocks)
        DockButton(LayersIcon, "Слои", layersOpen, onLayers)
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .width(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 10.sp,
            maxLines = 1,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = fg
        )
    }
}

@Composable
private fun TopBarButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .size(40.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                RoundedCornerShape(11.dp)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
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
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val current = ui.doc.safePageIndex()
        val listState = rememberLazyListState()
        LaunchedEffect(current, ui.doc.pages.size) {
            if (ui.doc.pages.isEmpty()) return@LaunchedEffect
            // Дожидаемся первой раскладки, чтобы не дёргать строку без нужды.
            if (listState.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { }
            val target = current.coerceIn(0, ui.doc.pages.lastIndex)
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            if (info == null) {
                listState.animateScrollToItem(target)
            } else {
                val start = listState.layoutInfo.viewportStartOffset
                val end = listState.layoutInfo.viewportEndOffset
                val delta = when {
                    info.offset < start -> info.offset - start
                    info.offset + info.size > end -> info.offset + info.size - end
                    else -> 0
                }
                if (delta != 0) listState.animateScrollBy(delta.toFloat())
            }
        }
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(ui.doc.pages, key = { _, page -> page.id }) { index, page ->
                val selected = index == current
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent
                        )
                        .combinedClickable(
                            onClick = { onSelect(index) },
                            onLongClick = { onLongPress(index) }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        page.name,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        PageIconButton(Icons.Default.Add, "Добавить экран", onClick = onAdd)
        Spacer(Modifier.width(4.dp))
        PageIconButton(ScreensIcon, "Все экраны", onClick = onAll)
    }
}

@Composable
private fun PageIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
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
