package com.txcloud.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun TelegramConnectDialog(
    controller: TelegramClientController,
    onDismiss: () -> Unit
) {
    val stage by controller.stage.collectAsState()
    val status by controller.status.collectAsState()
    val chats by controller.chats.collectAsState()
    val selectedChatId by controller.selectedChatId.collectAsState()
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Telegram Cloud") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status)
                when (stage) {
                    "NOT_CONFIGURED", "ERROR", "CLOSED" -> {
                        Text("กรอก API ID และ API Hash ของแอป Telegram เพื่อเริ่มเชื่อมต่อ")
                        OutlinedTextField(
                            value = apiId,
                            onValueChange = { apiId = it.filter(Char::isDigit) },
                            label = { Text("API ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = apiHash,
                            onValueChange = { apiHash = it },
                            label = { Text("API Hash") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "PHONE" -> OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("หมายเลขโทรศัพท์พร้อมรหัสประเทศ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    "CODE" -> OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit) },
                        label = { Text("รหัสยืนยัน Telegram") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    "PASSWORD" -> OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("รหัสผ่านยืนยันสองขั้นตอน") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    "READY" -> {
                        Text("เลือกห้องแชตส่วนตัวหรือกลุ่มที่ต้องการใช้เก็บไฟล์")
                        TextButton(onClick = { controller.refreshChats() }) {
                            Text("รีเฟรชรายการห้องแชต")
                        }
                        if (chats.isEmpty()) {
                            Text("ยังไม่มีรายการห้องแชต หรือกำลังโหลด...")
                        } else {
                            chats.take(8).forEach { chat ->
                                TextButton(
                                    onClick = { controller.selectChat(chat.id) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        (if (selectedChatId == chat.id) "✓ " else "") + chat.title,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (chats.size > 8) {
                                Text("แสดง 8 ห้องแรกจากทั้งหมด ${chats.size} ห้อง")
                            }
                        }
                    }
                    else -> Text("กำลังเชื่อมต่อ...")
                }
            }
        },
        confirmButton = {
            when (stage) {
                "NOT_CONFIGURED", "ERROR", "CLOSED" -> Button(
                    onClick = {
                        val id = apiId.toIntOrNull() ?: 0
                        controller.connect(id, apiHash.trim())
                    },
                    enabled = apiId.isNotBlank() && apiHash.isNotBlank()
                ) { Text("เชื่อมต่อ") }
                "PHONE" -> Button(
                    onClick = { controller.submitPhone(phone) },
                    enabled = phone.isNotBlank()
                ) { Text("ส่งรหัส") }
                "CODE" -> Button(
                    onClick = { controller.submitCode(code) },
                    enabled = code.isNotBlank()
                ) { Text("ยืนยันรหัส") }
                "PASSWORD" -> Button(
                    onClick = { controller.submitPassword(password) },
                    enabled = password.isNotBlank()
                ) { Text("ยืนยัน") }
                "READY" -> TextButton(onClick = onDismiss) { Text("เสร็จสิ้น") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ปิด") }
        }
    )
}
