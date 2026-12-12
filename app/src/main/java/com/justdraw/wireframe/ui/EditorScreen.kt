package com.justdraw.wireframe.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.draw.clip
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
import com.justdraw.wireframe.model.Tool
import kotlinx.coroutines.launch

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

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    var showBlocks by remember { mutableStateOf(false) }
    var showProps by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var renameProjectDialog by remember { mutableStateOf(false) }
    var renamePageIndex by remember { mutableStateOf<Int?>(null) }
    var pageMenuIndex by remember { mutableStateOf<Int?>(null) }
    var deletePageIndex by remember { mutableStateOf<Int?>(null) }
    var deleteProjectDialog by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }

    fun export(share: Boolean) {
        menuOpen = false
        val page = ui.doc.page()
        scope.launch {
            try {
                val bitmap = renderPageBitmap(page, measurer, pageColor = ui.doc.pageColor)
                val safeName = page.name.replace(Regex("[^A-Za-zА-Яа-я0-9_-]+"), "_")
                    .trim('_').ifBlank { "screen" }
                val fileName = "JustDraw_$safeName.png"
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
                        IconButton(onClick = { export(true) }) {
                            Icon(Icons.Default.Share, contentDescription = "Поделиться PNG")
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Ещё")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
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
                                MenuItem("Поделиться PNG") { export(true) }
                                MenuItem("Сохранить в галерею") { export(false) }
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
                                canGroup = ui.selection.size > 1 && ui.selectedGroup == null,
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
            if (!ui.loaded) {
                Box(
                    Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                Column(Modifier.fillMaxSize().padding(padding)) {
                    PagesRow(
                        ui = ui,
                        onSelect = { vm.selectPage(it) },
                        onAdd = { vm.addPage() },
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
            onDismiss = { showBlocks = false }
        )
    }

    if (showProps) {
        PropertiesSheet(vm = vm, ui = ui, onDismiss = { showProps = false })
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
                            renamePageIndex = index
                        }, modifier = Modifier.fillMaxWidth()) { Text("Переименовать") }
                        if (ui.doc.pages.size > 1) {
                            TextButton(onClick = {
                                pageMenuIndex = null
                                deletePageIndex = index
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("Удалить экран", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        TextButton(onClick = {
                            pageMenuIndex = null
                            vm.selectPage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Открыть") }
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
                        "Двумя пальцами — масштаб и сдвиг холста. " +
                        "Переключитесь в «Выбор», чтобы двигать фигуры, менять размер и свойства. " +
                        "Библиотека блоков добавляет готовые элементы интерфейса. " +
                        "Всё сохраняется на устройстве автоматически."
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutDialog = false }) { Text("Понятно") }
            }
        )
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
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, fontSize = 14.sp) },
        onClick = onClick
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
