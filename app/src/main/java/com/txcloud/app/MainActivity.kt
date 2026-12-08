package com.txcloud.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TXCloudApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TXCloudApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudRoot = remember { DocumentFile.fromFile(File(context.filesDir, "workspace").apply { mkdirs() }) }
    var cloudFolder by remember { mutableStateOf<DocumentFile?>(cloudRoot) }
    val prefs = remember { context.getSharedPreferences("txcloud_storage", android.content.Context.MODE_PRIVATE) }
    var currentFolder by remember {
        mutableStateOf(prefs.getString("local_tree_uri", null)?.let { saved ->
            runCatching { DocumentFile.fromTreeUri(context, android.net.Uri.parse(saved)) }.getOrNull()
        })
    }
    var refreshKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var sharedClipboard by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var sharedCut by remember { mutableStateOf(false) }
    var transferBusy by remember { mutableStateOf(false) }
    val telegramController = remember { TelegramClientController(context) }
    var showTelegramDialog by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
            currentFolder = DocumentFile.fromTreeUri(context, uri)
            prefs.edit().putString("local_tree_uri", uri.toString()).apply()
            refreshKey++
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF78B9F2), secondary = Color(0xFF83C9B5),
        background = Color(0xFF10151D), surface = Color(0xFF1A222D),
        surfaceVariant = Color(0xFF263342)
    )) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
            TopAppBar(title = {
                Column {
                    Text("TXCloud", fontWeight = FontWeight.Bold)
                    Text("Dual-pane file manager", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, actions = {
                IconButton(onClick = { showTelegramDialog = true }) { Icon(Icons.Default.Cloud, contentDescription = "Telegram") }
                IconButton(onClick = { refreshKey++ }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF151D27)))
        }) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 5.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LocalPane(Modifier.weight(1f), cloudFolder, refreshKey, 
                    onChooseFolder = null, onOpenFolder = { cloudFolder = it },
                    onGoUp = { cloudFolder?.parentFile?.let { cloudFolder = it } },
                    onRefresh = { refreshKey++ }, onMessage = { message = it },
                    otherFolder = currentFolder, paneTitle = "CLOUD", paneSubtitle = "พื้นที่ภายในแอป", clipboard = sharedClipboard, onClipboardChange = { sharedClipboard = it }, cutClipboard = sharedCut, onCutClipboardChange = { sharedCut = it }, transferBusy = transferBusy, onTransferBusyChange = { transferBusy = it })
                VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
                LocalPane(Modifier.weight(1f), currentFolder, refreshKey, 
                    onChooseFolder = { folderPicker.launch(null) }, onOpenFolder = { currentFolder = it },
                    onGoUp = { currentFolder?.parentFile?.let { currentFolder = it } },
                    onRefresh = { refreshKey++ }, onMessage = { message = it },
                    otherFolder = cloudFolder, paneTitle = "LOCAL", paneSubtitle = "พื้นที่ในอุปกรณ์", clipboard = sharedClipboard, onClipboardChange = { sharedClipboard = it }, cutClipboard = sharedCut, onCutClipboardChange = { sharedCut = it }, transferBusy = transferBusy, onTransferBusyChange = { transferBusy = it })
            }
            if (showTelegramDialog) TelegramConnectDialog(controller = telegramController, onDismiss = { showTelegramDialog = false })
            if (message != null) AlertDialog(onDismissRequest = { message = null }, title = { Text("TXCloud") },
                text = { Text(message.orEmpty()) }, confirmButton = { TextButton(onClick = { message = null }) { Text("ตกลง") } })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalPane(modifier: Modifier, currentFolder: DocumentFile?, refreshKey: Int, onChooseFolder: (() -> Unit)?, onOpenFolder: (DocumentFile) -> Unit, onGoUp: () -> Unit, onRefresh: () -> Unit, onMessage: (String) -> Unit, otherFolder: DocumentFile?, paneTitle: String, paneSubtitle: String, clipboard: List<DocumentFile>, onClipboardChange: (List<DocumentFile>) -> Unit, cutClipboard: Boolean, onCutClipboardChange: (Boolean) -> Unit, transferBusy: Boolean, onTransferBusyChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var progressText by remember { mutableStateOf("") }
    var transferProgress by remember { mutableFloatStateOf(0f) }
    var transferJob by remember { mutableStateOf<Job?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var showRename by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<List<DocumentFile>?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableIntStateOf(0) }
    val allEntries = remember(currentFolder, refreshKey) { currentFolder?.listFiles()?.toList().orEmpty() }
    val entries = remember(allEntries, searchQuery, sortMode) {
        allEntries.filter { searchQuery.isBlank() || (it.name ?: "").contains(searchQuery.trim(), ignoreCase = true) }
            .sortedWith(Comparator { first, second ->
                val directoryOrder = second.isDirectory.compareTo(first.isDirectory)
                if (directoryOrder != 0) directoryOrder else when (sortMode) {
                    1 -> (second.name ?: "").compareTo(first.name ?: "", ignoreCase = true)
                    2 -> second.length().compareTo(first.length())
                    3 -> second.lastModified().compareTo(first.lastModified())
                    else -> (first.name ?: "").compareTo(second.name ?: "", ignoreCase = true)
                }
            })
    }
    val chosen = allEntries.filter { it.uri.toString() in selected }
    Card(modifier.fillMaxHeight(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202B28)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF83C9B5))
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(paneTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(paneSubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = onGoUp, enabled = currentFolder?.parentFile != null) { Icon(Icons.Default.ArrowBack, contentDescription = "ขึ้น") }
            }
            Text(currentFolder?.name ?: "ยังไม่ได้เลือกโฟลเดอร์", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onChooseFolder?.invoke() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null); Spacer(Modifier.width(3.dp)); Text("เปิด", maxLines = 1)
                }
                OutlinedButton(onClick = { createName = ""; showCreate = true }, modifier = Modifier.weight(1f), enabled = currentFolder != null, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null); Spacer(Modifier.width(3.dp)); Text("สร้าง", maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    placeholder = { Text("ค้นหาไฟล์", style = MaterialTheme.typography.bodySmall) }
                )
                TextButton(onClick = { sortMode = (sortMode + 1) % 4 }) {
                    Text(when (sortMode) { 1 -> "ชื่อ ↓"; 2 -> "ขนาด"; 3 -> "วันที่"; else -> "ชื่อ ↑" }, maxLines = 1)
                }
            }
            if (selectionMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("เลือก ${selected.size}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { selected = entries.map { it.uri.toString() }.toSet() }) { Text("ทั้งหมด") }
                    TextButton(onClick = { selected = entries.map { it.uri.toString() }.filterNot { it in selected }.toSet() }) { Text("กลับรายการ") }
                    TextButton(onClick = { if (selected.isNotEmpty()) showMenu = true }) { Text("จัดการ") }
                    TextButton(onClick = { selected = emptySet(); selectionMode = false }) { Text("ยกเลิก") }
                }
            }
            if (clipboard.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${if (cutClipboard) "ตัด" else "คัดลอก"} ${clipboard.size} รายการ", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = {
                        val clip = clipboard
                        if (currentFolder == null) onMessage("เลือกโฟลเดอร์ปลายทางก่อน")
                        else if (!transferBusy) transferJob = scope.launch {
                            onTransferBusyChange(true)
                            try {
                                val created = mutableListOf<DocumentFile>()
                                try {
                                    clip.forEachIndexed { index, item ->
                                        currentCoroutineContext().ensureActive()
                                        progressText = "กำลังวาง ${index + 1}/${clip.size}: ${item.name}"
                                        val copied = withContext(Dispatchers.IO) { copyDocument(context, item, currentFolder) }
                                        created.add(copied)
                                        transferProgress = (index + 1).toFloat() / clip.size.coerceAtLeast(1)
                                    }
                                } catch (e: Exception) {
                                    withContext(NonCancellable + Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                                    throw e
                                }
                                if (cutClipboard) {
                                    progressText = "กำลังลบต้นฉบับ"
                                    val remaining = withContext(Dispatchers.IO) { clip.filterNot { deleteDocumentRecursively(it) } }
                                    onClipboardChange(remaining)
                                    onCutClipboardChange(remaining.isNotEmpty())
                                    onRefresh()
                                    onMessage(if (remaining.isEmpty()) "ย้ายรายการสำเร็จ" else "คัดลอกสำเร็จ เหลือต้นฉบับ ${remaining.size} รายการในคลิปบอร์ด กดวางอีกครั้งเพื่อจัดการต่อ")
                                } else {
                                    onClipboardChange(emptyList())
                                    onCutClipboardChange(false)
                                    onRefresh()
                                    onMessage("คัดลอก ${created.size} รายการสำเร็จ")
                                }
                            } catch (e: CancellationException) { onMessage("ยกเลิกการวางแล้ว รายการต้นฉบับยังอยู่ในคลิปบอร์ด") }
                            catch (e: Exception) { onMessage("วางไม่สำเร็จ: ${e.message ?: "เกิดข้อผิดพลาด"}") }
                            finally { onTransferBusyChange(false); progressText = ""; transferProgress = 0f; transferJob = null }
                        }
                    }, enabled = currentFolder != null && !transferBusy) { Text("วางที่นี่") }
                    TextButton(onClick = { onClipboardChange(emptyList()); onCutClipboardChange(false) }, enabled = !transferBusy) { Text("ล้าง") }
                }
            }
            if (transferBusy) {
                LinearProgressIndicator(progress = transferProgress, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${(transferProgress * 100).toInt()}% • $progressText", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    TextButton(onClick = { transferJob?.cancel() }, enabled = transferJob?.isActive == true) { Text("ยกเลิก") }
                }
            }
            HorizontalDivider()
            if (currentFolder == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (paneTitle == "CLOUD") "พื้นที่ภายในแอป" else "เลือกโฟลเดอร์เพื่อเริ่มใช้งาน") }
            else LazyColumn(Modifier.weight(1f)) {
                items(entries, key = { it.uri.toString() }) { file ->
                    val key = file.uri.toString()
                    val isSelected = key in selected
                    Row(Modifier.fillMaxWidth().combinedClickable(
                        onClick = { if (selectionMode) selected = if (isSelected) selected - key else selected + key else if (file.isDirectory) onOpenFolder(file) else openDocument(context, file) },
                        onLongClick = { selectionMode = true; selected = selected + key; showMenu = true }
                    ).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (file.isDirectory) Icons.Default.Folder else Icons.Default.FolderOpen, contentDescription = null)
                        Column(Modifier.weight(1f).padding(start = 5.dp)) {
                            Text((if (isSelected) "✓ " else "") + (file.name ?: "ไม่มีชื่อ"), maxLines = 1)
                            Text(if (file.isDirectory) "โฟลเดอร์" else formatSize(file.length()), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    if (showMenu && chosen.isNotEmpty()) AlertDialog(
        onDismissRequest = { showMenu = false },
        title = { Text("จัดการ ${chosen.size} รายการ") },
        text = { Text("กดค้างเพื่อเลือกหลายไฟล์ แล้วเลือกคำสั่งที่ต้องการ") },
        confirmButton = {
            Column {
                TextButton(onClick = { onClipboardChange(chosen); onCutClipboardChange(false); showMenu = false; onMessage("คัดลอกไว้ในคลิปบอร์ดแล้ว") }) { Text("Copy") }
                TextButton(onClick = { onClipboardChange(chosen); onCutClipboardChange(true); showMenu = false; onMessage("เลือกย้ายแล้ว กดวางในตำแหน่งปลายทาง") }) { Text("Cut") }
                TextButton(onClick = {
                    if (chosen.size == 1) shareDocument(context, chosen.first()) else onMessage("แชร์ได้ครั้งละ 1 รายการ")
                    showMenu = false
                }) { Text("Share") }
                TextButton(onClick = {
                    if (otherFolder == null) onMessage("เลือกโฟลเดอร์ปลายทางอีกฝั่งก่อน")
                    else if (transferBusy) onMessage("กำลังทำงานอยู่ กรุณารอสักครู่")
                    else transferJob = scope.launch {
                        onTransferBusyChange(true)
                        val created = mutableListOf<DocumentFile>()
                        try {
                            chosen.forEachIndexed { index, item ->
                                currentCoroutineContext().ensureActive()
                                progressText = "กำลังคัดลอก ${index + 1}/${chosen.size}: ${item.name}"
                                val copied = withContext(Dispatchers.IO) { copyDocument(context, item, otherFolder) }
                                created.add(copied)
                                transferProgress = (index + 1).toFloat() / chosen.size.coerceAtLeast(1)
                            }
                            onMessage("คัดลอกไปอีกฝั่งสำเร็จ ${created.size} รายการ")
                            selected = emptySet(); selectionMode = false; onRefresh()
                        } catch (e: CancellationException) {
                            withContext(NonCancellable + Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                            onMessage("ยกเลิกแล้ว รายการต้นฉบับยังคงอยู่")
                        } catch (e: Exception) {
                            withContext(NonCancellable + Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                            onMessage("คัดลอกไม่สำเร็จ: ${e.message ?: "เกิดข้อผิดพลาด"} ลบรายการที่คัดลอกค้างไว้แล้ว")
                        } finally { onTransferBusyChange(false); progressText = ""; transferProgress = 0f; transferJob = null }
                    }
                    showMenu = false
                }) { Text("คัดลอกไปอีกฝั่ง") }
                TextButton(onClick = {
                    if (otherFolder == null) onMessage("เลือกโฟลเดอร์ปลายทางอีกฝั่งก่อน")
                    else if (transferBusy) onMessage("กำลังทำงานอยู่ กรุณารอสักครู่")
                    else transferJob = scope.launch {
                        onTransferBusyChange(true)
                        val created = mutableListOf<DocumentFile>()
                        try {
                            chosen.forEachIndexed { index, item ->
                                currentCoroutineContext().ensureActive()
                                progressText = "กำลังย้าย (คัดลอก) ${index + 1}/${chosen.size}: ${item.name}"
                                val copied = withContext(Dispatchers.IO) { copyDocument(context, item, otherFolder) }
                                created.add(copied)
                                transferProgress = (index + 1).toFloat() / chosen.size.coerceAtLeast(1)
                            }
                            progressText = "คัดลอกครบแล้ว กำลังลบต้นฉบับ"
                            val remaining = withContext(Dispatchers.IO) { chosen.filterNot { deleteDocumentRecursively(it) } }
                            onMessage(if (remaining.isEmpty()) "ย้ายสำเร็จ ${chosen.size} รายการ" else "คัดลอกครบแล้ว แต่ลบต้นฉบับไม่ได้ ${remaining.size} รายการ")
                            selected = emptySet(); selectionMode = false; onRefresh()
                        } catch (e: CancellationException) {
                            withContext(NonCancellable + Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                            onMessage("ยกเลิกการย้ายแล้ว ต้นฉบับยังคงอยู่")
                        } catch (e: Exception) {
                            withContext(NonCancellable + Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                            onMessage("ย้ายไม่สำเร็จ: ${e.message ?: "เกิดข้อผิดพลาด"} ต้นฉบับยังคงอยู่")
                        } finally { onTransferBusyChange(false); progressText = ""; transferProgress = 0f; transferJob = null }
                    }
                    showMenu = false
                }) { Text("ย้ายไปอีกฝั่ง") }
                TextButton(onClick = {
                    if (chosen.size != 1) onMessage("เปลี่ยนชื่อได้ครั้งละ 1 รายการ")
                    else { renameTarget = chosen.first(); renameValue = chosen.first().name.orEmpty(); showRename = true }
                    showMenu = false
                }) { Text("Rename") }
                TextButton(onClick = { pendingDelete = chosen; showMenu = false }) { Text("Delete") }
                TextButton(onClick = {
                    onMessage(chosen.joinToString("\n") { (it.name ?: "ไม่มีชื่อ") + " • " + if (it.isDirectory) "โฟลเดอร์" else formatSize(it.length()) }); showMenu = false
                }) { Text("Properties") }
            }
        },
        dismissButton = { TextButton(onClick = { showMenu = false }) { Text("ปิด") } }
    )
    if (pendingDelete != null) AlertDialog(
        onDismissRequest = { pendingDelete = null },
        title = { Text("ยืนยันการลบ") },
        text = { Text("ต้องการลบ ${pendingDelete!!.size} รายการใช่หรือไม่?") },
        confirmButton = {
            TextButton(onClick = {
                val itemsToDelete = pendingDelete.orEmpty()
                if (transferBusy) {
                    onMessage("กำลังทำงานอยู่ กรุณารอสักครู่")
                } else {
                    pendingDelete = null
                    scope.launch {
                        onTransferBusyChange(true)
                        try {
                            val removed = withContext(Dispatchers.IO) { itemsToDelete.count { deleteDocumentRecursively(it) } }
                            onMessage("ลบแล้ว $removed/${itemsToDelete.size} รายการ")
                            selected = emptySet(); selectionMode = false; onRefresh()
                        } catch (e: Exception) { onMessage("ลบไม่สำเร็จ: ${e.message}") }
                        finally { onTransferBusyChange(false) }
                    }
                }
            }, enabled = !transferBusy) { Text("ลบ") }
        },
        dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("ยกเลิก") } }
    )
    if (showCreate) AlertDialog(onDismissRequest = { showCreate = false }, title = { Text("สร้างโฟลเดอร์") },
        text = { OutlinedTextField(value = createName, onValueChange = { createName = it }, label = { Text("ชื่อโฟลเดอร์") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { val ok = createName.isNotBlank() && !createName.contains("/") && currentFolder?.createDirectory(createName.trim()) != null; onMessage(if (ok) "สร้างโฟลเดอร์สำเร็จ" else "สร้างโฟลเดอร์ไม่สำเร็จ"); showCreate = false; onRefresh() }) { Text("สร้าง") } },
        dismissButton = { TextButton(onClick = { showCreate = false }) { Text("ยกเลิก") } })
    if (showRename) AlertDialog(onDismissRequest = { showRename = false }, title = { Text("เปลี่ยนชื่อ") },
        text = { OutlinedTextField(value = renameValue, onValueChange = { renameValue = it }, label = { Text("ชื่อใหม่") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { val ok = renameValue.isNotBlank() && !renameValue.contains("/") && renameTarget?.renameTo(renameValue.trim()) == true; onMessage(if (ok) "เปลี่ยนชื่อสำเร็จ" else "เปลี่ยนชื่อไม่สำเร็จ"); showRename = false; onRefresh() }) { Text("บันทึก") } },
        dismissButton = { TextButton(onClick = { showRename = false }) { Text("ยกเลิก") } })
}

private fun copyDocument(context: android.content.Context, source: DocumentFile, destination: DocumentFile): DocumentFile {
    require(source.uri != destination.uri) { "ไม่สามารถคัดลอกโฟลเดอร์เข้าไปในตัวเอง" }
    var ancestor: DocumentFile? = destination
    while (ancestor != null) {
        require(ancestor.uri != source.uri) { "ไม่สามารถคัดลอกโฟลเดอร์เข้าไปในโฟลเดอร์ย่อยของตัวเอง" }
        ancestor = ancestor.parentFile
    }
    val requestedName = source.name ?: "item"
    val name = uniqueDocumentName(destination, requestedName)
    if (source.isDirectory) {
        val target = destination.createDirectory(name) ?: error("สร้างโฟลเดอร์ไม่ได้: $name")
        try {
            source.listFiles().forEach { child -> copyDocument(context, child, target) }
            return target
        } catch (e: Exception) {
            deleteDocumentRecursively(target)
            throw e
        }
    } else {
        val target = destination.createFile(source.type ?: "application/octet-stream", name) ?: error("สร้างไฟล์ไม่ได้: $name")
        try {
            val input = context.contentResolver.openInputStream(source.uri) ?: error("อ่านไฟล์ไม่ได้: $name")
            input.use { src ->
                val output = context.contentResolver.openOutputStream(target.uri) ?: error("เขียนไฟล์ไม่ได้: $name")
                output.use { dst -> src.copyTo(dst) }
            }
            return target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }
}

private fun deleteDocumentRecursively(document: DocumentFile): Boolean {
    if (document.isDirectory) {
        val children = document.listFiles()
        for (child in children) {
            if (!deleteDocumentRecursively(child)) return false
        }
    }
    return document.delete()
}

private fun uniqueDocumentName(folder: DocumentFile, requested: String): String {
    if (folder.findFile(requested) == null) return requested
    val dot = requested.lastIndexOf('.')
    val base = if (dot > 0) requested.substring(0, dot) else requested
    val ext = if (dot > 0) requested.substring(dot) else ""
    var index = 1
    while (folder.findFile("$base ($index)$ext") != null) index++
    return "$base ($index)$ext"
}

private fun openDocument(context: android.content.Context, file: DocumentFile) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.uri, file.type ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "เปิดด้วย"))
    } catch (_: Exception) { }
}

private fun shareDocument(context: android.content.Context, file: DocumentFile) {
    try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = file.type ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "แชร์ไฟล์"))
    } catch (_: Exception) { }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
