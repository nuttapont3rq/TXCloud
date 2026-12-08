package com.txcloud.app

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LocalFileTransfer {
    suspend fun copyToCache(context: Context, uri: Uri, displayName: String): File = withContext(Dispatchers.IO) {
        val safeName = displayName.replace("/", "_").ifBlank { "upload_file" }
        val target = File(context.cacheDir, System.currentTimeMillis().toString() + "_" + safeName)
        val input = context.contentResolver.openInputStream(uri) ?: error("เปิดไฟล์ต้นทางไม่ได้: " + safeName)
        input.use { source -> target.outputStream().use { output -> source.copyTo(output) } }
        target
    }

    suspend fun zipFolder(context: Context, folder: DocumentFile): File = withContext(Dispatchers.IO) {
        require(folder.isDirectory) { "รายการที่เลือกไม่ใช่โฟลเดอร์" }
        val outputFile = File(context.cacheDir, folder.name.orEmpty().replace("/", "_") + "_" + System.currentTimeMillis() + ".zip")
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            fun add(directory: DocumentFile, prefix: String) {
                for (child in directory.listFiles()) {
                    val name = child.name?.replace("/", "_") ?: "unnamed"
                    val path = if (prefix.isEmpty()) name else prefix + "/" + name
                    if (child.isDirectory) {
                        zip.putNextEntry(ZipEntry(path.trimEnd('/') + "/"))
                        zip.closeEntry()
                        add(child, path)
                    } else {
                        zip.putNextEntry(ZipEntry(path))
                        context.contentResolver.openInputStream(child.uri)?.use { it.copyTo(zip) }
                            ?: error("อ่านไฟล์ไม่ได้: " + path)
                        zip.closeEntry()
                    }
                }
            }
            add(folder, folder.name.orEmpty().ifBlank { "folder" })
        }
        outputFile
    }
}
