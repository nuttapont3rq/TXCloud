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
import kotlinx.coroutines.Dispatchers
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
    val controller = remember { TelegramClientController(context) }
    var currentFolder by remember { mutableStateOf<DocumentFile?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var showTelegramDialog by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
            currentFolder = DocumentFile.fromTreeUri(context, uri)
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
                    Text("Telegram  •  Local file manager", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, actions = {
                TextButton(onClick = { showTelegramDialog = true }) { Text("บัญชี") }
                IconButton(onClick = { refreshKey++ }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF151D27)))
        }) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 5.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TelegramPane(Modifier.weight(1f), controller, currentFolder, onConnect = { showTelegramDialog = true }, onMessage = { message = it })
                VerticalDivider(Modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant)
                LocalPane(Modifier.weight(1f), currentFolder, refreshKey, controller,
                    onChooseFolder = { folderPicker.launch(null) },
                    onOpenFolder = { currentFolder = it },
                    onGoUp = { currentFolder?.parentFile?.let { currentFolder = it } },
                    onRefresh = { refreshKey++ },
                    onMessage = { message = it })
            }
            if (showTelegramDialog) TelegramConnectDialog(controller, onDismiss = { showTelegramDialog = false })
            if (message != null) AlertDialog(onDismissRequest = { message = null }, title = { Text("TXCloud") },
                text = { Text(message.orEmpty()) }, confirmButton = { TextButton(onClick = { message = null }) { Text("ตกลง") } })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelegramPane(modifier: Modifier, controller: TelegramClientController, currentFolder: DocumentFile?, onConnect: () -> Unit, onMessage: (String) -> Unit) {
    val stage by controller.stage.collectAsState()
    val status by controller.status.collectAsState()
    val chats by controller.chats.collectAsState()
    val files by controller.files.collectAsState()
    val selectedChatId by controller.selectedChatId.collectAsState()
    val loading by controller.loadingFiles.collectAsState()
    val transfer by controller.transferStatus.collectAsState()
    var activeFile by remember { mutableStateOf<TelegramClientController.ChatFileItem?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    val selectedChat = chats.firstOrNull { it.id == selectedChatId }
    Card(modifier.fillMaxHeight(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF192A3A)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = Color(0xFF78B9F2))
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text("CLOUD", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("Telegram storage", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = { controller.refreshChats() }, enabled = stage == "READY") { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
            }
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            if (stage != "READY") {
                Spacer(Modifier.height(8.dp))
                Text("เชื่อมต่อบัญชี Telegram เพื่อดูห้องที่คุณเป็นเจ้าของ")
                Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("เข้าสู่ระบบ Telegram") }
            } else {
                Text("เลือกห้องแชต", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.fillMaxWidth().weight(0.34f)) {
                    items(chats, key = { it.id }) { chat ->
                        Row(Modifier.fillMaxWidth().clickable { controller.selectChat(chat.id) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Folder, contentDescription = null)
                            Text((if (selectedChatId == chat.id) "✓ " else "") + chat.title, modifier = Modifier.padding(start = 5.dp), maxLines = 1)
                        }
                    }
                }
                HorizontalDivider()
                Text(selectedChat?.title ?: "เลือกห้อง Telegram", fontWeight = FontWeight.Bold, maxLines = 1)
                Text("ไฟล์ในห้อง", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f)) {
                    items(files, key = { it.messageId }) { file ->
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { activeFile = file }, onLongClick = { activeFile = file; showMenu = true }).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Column(Modifier.weight(1f).padding(start = 5.dp)) {
                                Text(file.name, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                                Text(file.kind + " • " + formatSize(file.size), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        HorizontalDivider()
                    }
                }
                if (transfer.isNotBlank()) {
                    Text(transfer, style = MaterialTheme.typography.labelSmall)
                    if (transfer.startsWith("กำลัง")) LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = { controller.cancelTransfer() }) { Text("ยกเลิกงานโอนย้าย") }
                }
            }
        }
    }
    if (showMenu && activeFile != null) AlertDialog(
        onDismissRequest = { showMenu = false },
        title = { Text(activeFile!!.name) },
        text = { Text("เลือกการทำงานกับไฟล์ Cloud") },
        confirmButton = {
            Column {
                TextButton(onClick = {
                    val folder = currentFolder
                    if (folder == null) onMessage("เลือกโฟลเดอร์ปลายทางในช่อง Local ก่อน")
                    else controller.downloadFiles(listOf(activeFile!!), folder) { onMessage(it) }
                    showMenu = false
                }) { Text("ดาวน์โหลดไปยัง Local") }
                TextButton(onClick = { controller.deleteFile(activeFile!!); showMenu = false }) { Text("ลบข้อความไฟล์จาก Telegram") }
                TextButton(onClick = { onMessage("ชื่อ: " + activeFile!!.name + "\nขนาด: " + formatSize(activeFile!!.size) + "\nชนิด: " + activeFile!!.kind); showMenu = false }) { Text("Properties") }
            }
        },
        dismissButton = { TextButton(onClick = { showMenu = false }) { Text("ปิด") } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalPane(modifier: Modifier, currentFolder: DocumentFile?, refreshKey: Int, controller: TelegramClientController, onChooseFolder: () -> Unit, onOpenFolder: (DocumentFile) -> Unit, onGoUp: () -> Unit, onRefresh: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selectedChatId by controller.selectedChatId.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectionMode by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var showRename by remember { mutableStateOf(false) }
    val entries = remember(currentFolder, refreshKey) { currentFolder?.listFiles()?.sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() })?.toList().orEmpty() }
    val chosen = entries.filter { it.uri.toString() in selected }
    Card(modifier.fillMaxHeight(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202B28)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF83C9B5))
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text("LOCAL", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Device storage", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = onGoUp, enabled = currentFolder?.parentFile != null) { Icon(Icons.Default.ArrowBack, contentDescription = "ขึ้น") }
            }
            Text(currentFolder?.name ?: "ยังไม่ได้เลือกโฟลเดอร์", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = onChooseFolder, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null); Spacer(Modifier.width(3.dp)); Text("เปิด", maxLines = 1)
                }
                OutlinedButton(onClick = { createName = ""; showCreate = true }, modifier = Modifier.weight(1f), enabled = currentFolder != null, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null); Spacer(Modifier.width(3.dp)); Text("สร้าง", maxLines = 1)
                }
            }
            if (selectionMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("เลือก ${selected.size}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { selected = entries.map { it.uri.toString() }.toSet() }) { Text("ทั้งหมด") }
                    TextButton(onClick = { if (selected.isNotEmpty()) showMenu = true }) { Text("จัดการ") }
                    TextButton(onClick = { selected = emptySet(); selectionMode = false }) { Text("ยกเลิก") }
                }
            }
            HorizontalDivider()
            if (currentFolder == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("เลือกโฟลเดอร์เพื่อเริ่มใช้งาน") }
            else LazyColumn(Modifier.weight(1f)) {
                items(entries, key = { it.uri.toString() }) { file ->
                    val key = file.uri.toString()
                    val isSelected = key in selected
                    Row(Modifier.fillMaxWidth().combinedClickable(
                        onClick = { if (selectionMode) selected = if (isSelected) selected - key else selected + key else if (file.isDirectory) onOpenFolder(file) else { selected = setOf(key); selectionMode = true } },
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
                TextButton(onClick = {
                    val chatId = selectedChatId
                    if (chatId == null) onMessage("เลือกห้อง Telegram ในช่อง Cloud ก่อน")
                    else scope.launch {
                        try {
                            val staged = withContext(Dispatchers.IO) {
                                chosen.map { item -> if (item.isDirectory) LocalFileTransfer.zipFolder(context, item) else LocalFileTransfer.copyToCache(context, item.uri, item.name ?: "upload_file") }
                            }
                            controller.uploadFiles(chatId, staged)
                            onMessage("เริ่มอัปโหลด ${staged.size} รายการไปยัง Telegram")
                        } catch (e: Exception) { onMessage("เตรียมไฟล์ไม่สำเร็จ: ${e.message}") }
                    }
                    showMenu = false; selected = emptySet(); selectionMode = false
                }) { Text("อัปโหลดไปยัง Telegram") }
                TextButton(onClick = {
                    if (currentFolder == null) onMessage("ไม่พบโฟลเดอร์ปัจจุบัน")
                    else scope.launch { try {
                        val zips = withContext(Dispatchers.IO) { chosen.map { item -> if (item.isDirectory) LocalFileTransfer.zipFolder(context, item) else LocalFileTransfer.copyToCache(context, item.uri, item.name ?: "file") } }
                        zips.forEach { zip ->
                            val target = currentFolder.createFile("application/zip", zip.name)
                                ?: throw IllegalStateException("สร้าง ZIP ในโฟลเดอร์ไม่ได้")
                            context.contentResolver.openOutputStream(target.uri)?.use { out -> zip.inputStream().use { it.copyTo(out) } }
                                ?: throw IllegalStateException("เขียน ZIP ไม่สำเร็จ")
                        }
                        onMessage("บีบอัด/คัดลอกเป็น ZIP สำเร็จ ${zips.size} รายการ"); onRefresh()
                    } catch (e: Exception) { onMessage("บีบอัดไม่สำเร็จ: ${e.message}") } }
                    showMenu = false
                }) { Text("Compress / ZIP") }
                TextButton(onClick = {
                    if (chosen.size != 1) onMessage("เปลี่ยนชื่อได้ครั้งละ 1 รายการ")
                    else { renameTarget = chosen.first(); renameValue = chosen.first().name.orEmpty(); showRename = true }
                    showMenu = false
                }) { Text("Rename") }
                TextButton(onClick = {
                    val count = chosen.count { it.delete() }; onMessage("ลบแล้ว $count/${chosen.size} รายการ"); onRefresh()
                    selected = emptySet(); selectionMode = false; showMenu = false
                }) { Text("Delete") }
                TextButton(onClick = {
                    onMessage(chosen.joinToString("\n") { (it.name ?: "ไม่มีชื่อ") + " • " + if (it.isDirectory) "โฟลเดอร์" else formatSize(it.length()) }); showMenu = false
                }) { Text("Properties") }
            }
        },
        dismissButton = { TextButton(onClick = { showMenu = false }) { Text("ปิด") } }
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

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
