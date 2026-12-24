package com.justdraw.wireframe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justdraw.wireframe.EditorUi
import com.justdraw.wireframe.EditorViewModel
import com.justdraw.wireframe.model.Page

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PagesOverview(
    vm: EditorViewModel,
    ui: EditorUi,
    measurer: TextMeasurer,
    onClose: () -> Unit
) {
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    var renameIndex by remember { mutableStateOf<Int?>(null) }
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    var templateOpen by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                }
                Column(Modifier.weight(1f)) {
                    Text("Все экраны", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${ui.doc.pages.size} экран(ов) · долгое нажатие — действия",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { vm.pastePage() }, enabled = vm.hasPageClipboard()) {
                    Text("Вставить")
                }
                IconButton(onClick = { templateOpen = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Новый экран")
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(ui.doc.pages) { index, page ->
                    PageCard(
                        page = page,
                        pageColor = ui.doc.pageColor,
                        measurer = measurer,
                        selected = index == ui.doc.currentPage,
                        onClick = {
                            vm.selectPage(index)
                            onClose()
                        },
                        onLongClick = { menuIndex = index }
                    )
                }
            }
        }
    }

    menuIndex?.let { index ->
        val page = ui.doc.pages.getOrNull(index)
        if (page == null) {
            menuIndex = null
        } else {
            AlertDialog(
                onDismissRequest = { menuIndex = null },
                title = { Text(page.name) },
                text = {
                    Column {
                        TextButton(onClick = {
                            menuIndex = null
                            vm.selectPage(index)
                            onClose()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Открыть") }
                        TextButton(onClick = {
                            menuIndex = null
                            renameIndex = index
                        }, modifier = Modifier.fillMaxWidth()) { Text("Переименовать") }
                        TextButton(onClick = {
                            menuIndex = null
                            vm.duplicatePage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Дублировать") }
                        TextButton(onClick = {
                            menuIndex = null
                            vm.copyPage(index)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Копировать") }
                        TextButton(onClick = {
                            menuIndex = null
                            vm.movePage(index)
                        }, modifier = Modifier.fillMaxWidth(), enabled = ui.doc.pages.size > 1) {
                            Text("Перенести в другой проект")
                        }
                        TextButton(onClick = {
                            menuIndex = null
                            vm.copyPage(index)
                            vm.pastePage()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Копировать и вставить") }
                        if (ui.doc.pages.size > 1) {
                            TextButton(onClick = {
                                menuIndex = null
                                deleteIndex = index
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("Удалить экран", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { menuIndex = null }) { Text("Закрыть") }
                }
            )
        }
    }

    renameIndex?.let { index ->
        val page = ui.doc.pages.getOrNull(index)
        if (page == null) {
            renameIndex = null
        } else {
            TextInputDialog(
                title = "Название экрана",
                label = "Экран",
                initial = page.name,
                onDismiss = { renameIndex = null },
                onConfirm = {
                    vm.renamePage(index, it)
                    renameIndex = null
                }
            )
        }
    }

    deleteIndex?.let { index ->
        ConfirmDialog(
            title = "Удалить экран?",
            text = "Все фигуры на этом экране будут удалены.",
            onDismiss = { deleteIndex = null },
            onConfirm = {
                vm.deletePage(index)
                deleteIndex = null
            }
        )
    }

    if (templateOpen) {
        TemplatePickerDialog(
            onDismiss = { templateOpen = false },
            onPick = { template ->
                templateOpen = false
                vm.addPage(template)
                onClose()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageCard(
    page: Page,
    pageColor: Int,
    measurer: TextMeasurer,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(pageColor)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val s = minOf(
                    size.width * 0.94f / page.w.coerceAtLeast(1f),
                    size.height * 0.94f / page.h.coerceAtLeast(1f)
                )
                val tx = (size.width - page.w * s) / 2f
                val ty = (size.height - page.h * s) / 2f
                withTransform({
                    translate(tx, ty)
                    scale(s, s, Offset.Zero)
                }) {
                    drawPageContent(
                        page = page,
                        measurer = measurer,
                        grid = false,
                        columns = 0,
                        pageColor = pageColor
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                page.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Text(
                    "открыт",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Text(
            "${fmtNumber(page.w)} × ${fmtNumber(page.h)}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
