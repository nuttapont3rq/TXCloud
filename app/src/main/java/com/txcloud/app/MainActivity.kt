package com.txcloud.app

import android.os.Bundle
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TXCloudApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TXCloudApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var currentFolder by remember { mutableStateOf<DocumentFile?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val telegramController = remember { TelegramClientController(context) }
    var showTelegramDialog by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) { }
            currentFolder = DocumentFile.fromTreeUri(context, uri)
            refreshKey++
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("TXCloud", fontWeight = FontWeight.Bold) },
                    actions = {
                        TextButton(onClick = { showTelegramDialog = true }) {
                            Text("Telegram")
                        }
                        IconButton(onClick = { refreshKey++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                )
            },
            snackbarHost = {
                SnackbarHost(hostState = remember { SnackbarHostState() })
            }
        ) { padding ->
            Row(
                modifier = Modifier.fillMaxSize().padding(padding).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CloudPane(Modifier.weight(1f))
                LocalPane(
                    modifier = Modifier.weight(1f),
                    currentFolder = currentFolder,
                    refreshKey = refreshKey,
                    onChooseFolder = { folderPicker.launch(null) },
                    onOpenFolder = { currentFolder = it },
                    onGoUp = {
                        val parent = currentFolder?.parentFile
                        if (parent != null) currentFolder = parent
                    },
                    onRefresh = { refreshKey++ },
                    onMessage = { message = it }
                )
            }
            if (showTelegramDialog) {
                TelegramConnectDialog(
                    controller = telegramController,
                    onDismiss = { showTelegramDialog = false }
                )
            }
            if (message != null) {
                AlertDialog(
                    onDismissRequest = { message = null },
                    confirmButton = { TextButton(onClick = { message = null }) { Text("ตกลง") } },
                    title = { Text("TXCloud") },
                    text = { Text(message.orEmpty()) }
                )
            }
        }
    }
}

private data class CloudEntry(
    val name: String,
    val path: String,
    val type: String,
    val size: Long,
    val downloadUrl: String?
)

@Composable
private fun CloudPane(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var path by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<CloudEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<CloudEntry?>(null) }
    var downloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val item = pendingDownload
        if (uri != null && item?.downloadUrl != null) {
            scope.launch {
                downloading = true
                error = null
                try {
                    withContext(Dispatchers.IO) {
                        val connection = URL(item.downloadUrl).openConnection() as HttpURLConnection
                        connection.connectTimeout = 15000
                        connection.readTimeout = 30000
                        connection.setRequestProperty("User-Agent", "TXCloud-Android")
                        try {
                            connection.inputStream.use { input ->
                                context.contentResolver.openOutputStream(uri)?.use { output ->
                                    input.copyTo(output)
                                } ?: throw IllegalStateException("เปิดไฟล์ปลายทางไม่ได้")
                            }
                        } finally {
                            connection.disconnect()
                        }
                    }
                } catch (e: Exception) {
                    error = "ดาวน์โหลดไม่สำเร็จ: ${e.message ?: "เกิดข้อผิดพลาด"}"
                } finally {
                    downloading = false
                    pendingDownload = null
                }
            }
        } else {
            pendingDownload = null
        }
    }

    LaunchedEffect(path, refreshKey) {
        loading = true
        error = null
        try {
            entries = withContext(Dispatchers.IO) {
                val encodedPath = path.split("/").filter { it.isNotEmpty() }
                    .joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                val apiUrl = "https://api.github.com/repos/nuttapont3rq/TXCloud/contents/" +
                    encodedPath + "?ref=main"
                val connection = URL(apiUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "TXCloud-Android")
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        throw IllegalStateException("GitHub HTTP $code ${detail.take(180)}")
                    }
                    val json = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                    (0 until json.length()).map { i ->
                        val obj = json.getJSONObject(i)
                        CloudEntry(
                            name = obj.optString("name"),
                            path = obj.optString("path"),
                            type = obj.optString("type"),
                            size = obj.optLong("size"),
                            downloadUrl = obj.optString("download_url").takeIf { it.isNotBlank() && it != "null" }
                        )
                    }.sortedWith(compareByDescending<CloudEntry> { it.type == "dir" }.thenBy { it.name.lowercase() })
                } finally {
                    connection.disconnect()
                }
            }
        } catch (e: Exception) {
            entries = emptyList()
            error = "โหลดรายการ GitHub ไม่สำเร็จ: ${e.message ?: "ตรวจสอบอินเทอร์เน็ต"}"
        } finally {
            loading = false
        }
    }

    Card(modifier = modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null)
                Spacer(Modifier.width(5.dp))
                Text("Cloud Files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { refreshKey++ }, enabled = !loading) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
            }
            Text("GitHub: nuttapont3rq/TXCloud", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    path = path.substringBeforeLast("/", "")
                }, enabled = path.isNotEmpty() && !loading) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "ย้อนกลับ")
                }
                Text(if (path.isBlank()) "/ (main)" else path, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            HorizontalDivider(Modifier.padding(vertical = 5.dp))
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (error != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("ไม่มีไฟล์ในโฟลเดอร์นี้", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn {
                    items(entries, key = { it.path }) { item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (item.type == "dir") Icons.Default.Folder else Icons.Default.FolderOpen,
                                contentDescription = null
                            )
                            Column(
                                Modifier.weight(1f).clickable(enabled = item.type == "dir") {
                                    path = item.path
                                }.padding(start = 6.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(item.name, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    if (item.type == "dir") "โฟลเดอร์" else formatSize(item.size),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (item.type == "file") {
                                IconButton(
                                    onClick = {
                                        pendingDownload = item
                                        saveFile.launch(item.name)
                                    },
                                    enabled = !downloading && item.downloadUrl != null
                                ) {
                                    Icon(Icons.Default.Cloud, contentDescription = "ดาวน์โหลด")
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
            if (downloading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("กำลังดาวน์โหลด...", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun LocalPane(
    modifier: Modifier = Modifier,
    currentFolder: DocumentFile?,
    refreshKey: Int,
    onChooseFolder: () -> Unit,
    onOpenFolder: (DocumentFile) -> Unit,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onMessage: (String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var selectedItem by remember { mutableStateOf<DocumentFile?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameValue by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val entries = remember(currentFolder, refreshKey) {
        currentFolder?.listFiles()?.sortedWith(
            compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() }
        )?.toList().orEmpty()
    }

    Card(modifier = modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Local", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onGoUp, enabled = currentFolder?.parentFile != null) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "ขึ้น")
                }
            }
            Text(
                currentFolder?.name ?: "ยังไม่ได้เลือกโฟลเดอร์",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onChooseFolder, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("เลือกโฟลเดอร์")
            }
            OutlinedButton(
                onClick = { createName = ""; showCreateDialog = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = currentFolder != null
            ) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("สร้างโฟลเดอร์")
            }
            HorizontalDivider(Modifier.padding(vertical = 5.dp))
            if (currentFolder == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("เลือกโฟลเดอร์เพื่อเริ่มจัดการไฟล์", style = MaterialTheme.typography.bodySmall)
                }
            } else if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("โฟลเดอร์ว่าง", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn {
                    items(entries, key = { it.uri.toString() }) { file ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (file.isDirectory) Icons.Default.Folder else Icons.Default.FolderOpen,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(
                                Modifier.weight(1f).clickable(enabled = file.isDirectory) {
                                    onOpenFolder(file)
                                }.padding(vertical = 5.dp)
                            ) {
                                Text(file.name ?: "ไม่มีชื่อ", maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    if (file.isDirectory) "โฟลเดอร์" else formatSize(file.length()),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            IconButton(onClick = {
                                selectedItem = file
                                renameValue = file.name.orEmpty()
                                showRenameDialog = true
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "เปลี่ยนชื่อ")
                            }
                            IconButton(onClick = {
                                selectedItem = file
                                showDeleteDialog = true
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "ลบ")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("สร้างโฟลเดอร์") },
            text = {
                OutlinedTextField(
                    value = createName,
                    onValueChange = { createName = it },
                    label = { Text("ชื่อโฟลเดอร์") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = createName.trim()
                    val result = if (name.isNotBlank() && !name.contains("/")) currentFolder?.createDirectory(name) else null
                    onMessage(if (result != null) "สร้างโฟลเดอร์สำเร็จ" else "สร้างโฟลเดอร์ไม่สำเร็จ ตรวจสอบชื่อและสิทธิ์")
                    showCreateDialog = false
                    onRefresh()
                }) { Text("สร้าง") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("ยกเลิก") } }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("เปลี่ยนชื่อ") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("ชื่อใหม่") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = renameValue.trim()
                    val ok = name.isNotBlank() && !name.contains("/") && selectedItem?.renameTo(name) == true
                    onMessage(if (ok) "เปลี่ยนชื่อสำเร็จ" else "เปลี่ยนชื่อไม่สำเร็จ")
                    showRenameDialog = false
                    onRefresh()
                }) { Text("บันทึก") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("ยกเลิก") } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("ยืนยันการลบ") },
            text = { Text("ต้องการลบ “${selectedItem?.name}” หรือไม่?") },
            confirmButton = {
                TextButton(onClick = {
                    val ok = selectedItem?.delete() == true
                    onMessage(if (ok) "ลบสำเร็จ" else "ลบไม่สำเร็จ")
                    showDeleteDialog = false
                    onRefresh()
                }) { Text("ลบ") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("ยกเลิก") } }
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
