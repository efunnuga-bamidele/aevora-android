package com.dele.ascend.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.AppEntry
import com.dele.ascend.BuildConfig
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.Mode

@Composable
private fun DialogTitle(text: String) {
    Text(text, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Caption(text: String) {
    Text(text, color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun CloseButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, color = Sys.Cyan) }
}

@Composable
fun FolderDialog(folder: String, vm: LauncherViewModel, onLong: (AppEntry) -> Unit, onAddApps: () -> Unit, onRename: () -> Unit, onDismiss: () -> Unit) {
    val apps = vm.ordered("folder_$folder", vm.appsIn(folder))
    val custom = folder in vm.customFolders
    val grid = vm.popupGrid("folder")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { DialogTitle(vm.folderName(folder)) }
                ViewToggle(grid) { vm.setPopupGrid("folder", it) }
                Spacer(Modifier.width(8.dp))
                Text("✎ Rename", color = Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Sys.Cyan.copy(alpha = 0.12f))
                        .clickable { onRename() }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (apps.isEmpty()) Text("This folder is empty. Tap “Add or remove apps”.", color = Sys.Dim, fontSize = 14.sp)
                if (grid) AppGrid(apps, onClick = { vm.launch(it); onDismiss() }, onLong = onLong, size = minOf(Sys.iconSize, 56), cols = 3,
                    onMove = { from, to -> vm.move("folder_$folder", apps, from, to) })
                else apps.forEach { app -> AppRow(app, onClick = { vm.launch(app); onDismiss() }, onLong = { onLong(app) }) }
                Spacer(Modifier.height(6.dp))
                ActionLine("Add or remove apps", color = Sys.Cyan) { onAddApps() }
                if (custom) ActionLine("Delete this folder", color = Sys.Warn) { vm.deleteFolder(folder); onDismiss() }
            }
        },
        confirmButton = { CloseButton("Close", onDismiss) },
    )
}

/** Tick the apps that belong in a folder. Unticking sends an app back to its automatic folder. */
@Composable
fun AppPickerDialog(folder: String, vm: LauncherViewModel, onDismiss: () -> Unit) {
    val grid = vm.popupGrid("picker")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { DialogTitle("Apps in “${vm.folderName(folder)}”") }
                ViewToggle(grid) { vm.setPopupGrid("picker", it) }
            }
        },
        text = {
            if (grid) androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                androidx.compose.foundation.lazy.grid.GridCells.Adaptive(96.dp), Modifier.heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vm.apps.size, key = { vm.apps[it].key }) { i ->
                    val app = vm.apps[i]
                    val inside = app.folder == folder
                    Column(Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (inside) Sys.Cyan.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { vm.setFolder(app, if (inside) null else folder) }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Image(app.icon, contentDescription = null, modifier = Modifier.size(48.dp))
                            if (inside) Text("●", color = Sys.Cyan, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd))
                        }
                        Text(app.label, color = Sys.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(vm.apps, key = { it.key }) { app ->
                    val inside = app.folder == folder
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { vm.setFolder(app, if (inside) null else folder) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(app.icon, contentDescription = null, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(app.label, color = Sys.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        Text(if (inside) "●" else "○", color = if (inside) Sys.Cyan else Sys.Dim, fontSize = 18.sp)
                    }
                }
            }
        },
        confirmButton = { CloseButton("Done", onDismiss) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppActionsDialog(app: AppEntry, vm: LauncherViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val grid = vm.popupGrid("appactions")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(27.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(app.icon, contentDescription = null, modifier = Modifier.size(38.dp))
                Box(Modifier.weight(1f)) { DialogTitle(app.label) }
                ViewToggle(grid) { vm.setPopupGrid("appactions", it) }
            }
        },
        text = {
            PopupBody(grid, Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()).fillMaxWidth()) {
                val mode = vm.currentMode(java.time.LocalDateTime.now())
                ActionLine(if (vm.isOnHome(mode, app)) "Remove from home screen" else "Add to home screen") { vm.toggleHome(mode, app); onDismiss() }
                ActionLine(if (vm.inDock(app)) "Remove from dock" else "Add to dock") { vm.toggleDock(app); onDismiss() }
                ActionLine("⧉ Split screen with…") { vm.splitFirst = app; onDismiss() }
                Mode.entries.forEach { m ->
                    val pinned = vm.isPinned(m, app)
                    val name = m.name.lowercase()
                    ActionLine(if (pinned) "Unpin from $name loadout" else "Pin to $name loadout") { vm.togglePin(m, app) }
                }
                Box(Modifier.fillMaxWidth()) { Caption("Move to folder") }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.folderNames().forEach { f ->
                        Chip(vm.folderName(f), highlight = f == app.folder) { vm.setFolder(app, f); onDismiss() }
                    }
                }
                ActionLine("App info") {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    onDismiss()
                }
                ActionLine("Uninstall", color = Sys.Warn) {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    onDismiss()
                }
            }
        },
        confirmButton = { CloseButton("Close", onDismiss) },
    )
}

@Composable
fun PlacesDialog(vm: LauncherViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        title = { DialogTitle("Saved places") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (vm.places.isEmpty()) Text("No saved places.", color = Sys.Dim, fontSize = 14.sp)
                vm.places.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(p.address, color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("Remove", color = Sys.Warn, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.removePlace(p) }.padding(8.dp))
                    }
                }
            }
        },
        confirmButton = { CloseButton("Done", onDismiss) },
    )
}


/** One app as a list row: icon and name; tap to open, long-press for options. */
@Composable
private fun AppRow(app: AppEntry, onClick: () -> Unit, onLong: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .pointerInput(app.key) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLong() }) }
        .padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(14.dp))
        Text(app.label, color = Sys.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
