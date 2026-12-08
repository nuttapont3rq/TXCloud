package com.txcloud.app

import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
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
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            currentFolder = DocumentFile.fromTreeUri(context, uri)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("TXCloud", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { refreshKey++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                )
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
                    onOpenFolder = { currentFolder = it }
                )
            }
        }
    }
}

@Composable
private fun CloudPane(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Cloud Files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("ยังไม่ได้เชื่อมต่อ Cloud")
                    Text(
                        "ขั้นตอนถัดไป: ตั้งค่า API ของพื้นที่จัดเก็บ",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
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
    onOpenFolder: (DocumentFile) -> Unit
) {
    val entries = remember(currentFolder, refreshKey) {
        currentFolder?.listFiles()?.sortedWith(
            compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() }
        )?.toList().orEmpty()
    }

    Card(modifier = modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Local Files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                currentFolder?.name ?: "ยังไม่ได้เลือกโฟลเดอร์",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onChooseFolder, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("เลือกโฟลเดอร์")
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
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
                            Modifier.fillMaxWidth()
                                .clickable(enabled = file.isDirectory) { onOpenFolder(file) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (file.isDirectory) Icons.Default.Folder else Icons.Default.FolderOpen,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(file.name ?: "ไม่มีชื่อ", maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (file.isDirectory) "โฟลเดอร์" else formatSize(file.length()),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
