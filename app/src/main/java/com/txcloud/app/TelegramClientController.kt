package com.txcloud.app

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import io.github.tdlibandroid.ktx.TdClient

/**
 * Owns the user-account TDLib session. Credentials and login codes are supplied
 * at runtime and are never written to source control or Android logs.
 */
class TelegramClientController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var client: TdClient? = null

    private val _stage = MutableStateFlow("NOT_CONFIGURED")
    val stage: StateFlow<String> = _stage.asStateFlow()

    private val _status = MutableStateFlow("ยังไม่ได้เชื่อมต่อ Telegram")
    val status: StateFlow<String> = _status.asStateFlow()

    data class ChatItem(val id: Long, val title: String)
    private val _chats = MutableStateFlow<List<ChatItem>>(emptyList())
    val chats: StateFlow<List<ChatItem>> = _chats.asStateFlow()
    private val _selectedChatId = MutableStateFlow<Long?>(null)
    val selectedChatId: StateFlow<Long?> = _selectedChatId.asStateFlow()

    fun connect(apiId: Int, apiHash: String) {
        if (apiId <= 0 || apiHash.isBlank()) {
            _stage.value = "NOT_CONFIGURED"
            _status.value = "กรุณาตรวจสอบ API ID และ API Hash"
            return
        }
        if (client != null) return

        scope.launch {
            try {
                _stage.value = "INITIALIZING"
                _status.value = "กำลังเริ่ม Telegram Client..."
                System.loadLibrary("tdjni")
                val td = TdClient(
                    filesDir = File(appContext.filesDir, "tdlib").absolutePath,
                    apiId = apiId,
                    apiHash = apiHash,
                    verbosityLevel = 1
                )
                client = td
                // Subscribe before init: TDLib updates use a hot flow without replay.
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    td.updates.collect { update ->
                    if (update is TdApi.UpdateAuthorizationState) {
                        when (update.authorizationState) {
                            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                                _status.value = "กำลังตั้งค่า Telegram..."
                            }
                            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                                _stage.value = "PHONE"
                                _status.value = "กรอกหมายเลขโทรศัพท์ Telegram"
                            }
                            is TdApi.AuthorizationStateWaitCode -> {
                                _stage.value = "CODE"
                                _status.value = "กรอกรหัสยืนยันที่ Telegram ส่งให้"
                            }
                            is TdApi.AuthorizationStateWaitPassword -> {
                                _stage.value = "PASSWORD"
                                _status.value = "บัญชีนี้เปิดการยืนยันสองขั้นตอน"
                            }
                            is TdApi.AuthorizationStateReady -> {
                                _stage.value = "READY"
                                _status.value = "เชื่อมต่อ Telegram สำเร็จ กำลังโหลดห้องแชต..."
                                scope.launch { loadChats(td) }
                            }
                            is TdApi.AuthorizationStateLoggingOut,
                            is TdApi.AuthorizationStateClosing,
                            is TdApi.AuthorizationStateClosed -> {
                                _stage.value = "CLOSED"
                                _status.value = "Telegram Client ปิดการเชื่อมต่อ"
                            }
                        }
                    }
                    }
                }
                td.init()
            } catch (_: Exception) {
                _stage.value = "ERROR"
                _status.value = "เริ่ม Telegram ไม่สำเร็จ ตรวจสอบการตั้งค่าและอินเทอร์เน็ต"
                client = null
            }
        }
    }


    private suspend fun loadChats(td: TdClient) {
        try {
            val result = td.send(TdApi.GetChats(TdApi.ChatListMain(), 100))
            val loaded = mutableListOf<ChatItem>()
            for (id in result.chatIds) {
                try {
                    val chat = td.send(TdApi.GetChat(id))
                    loaded.add(ChatItem(chat.id, chat.title))
                } catch (_: Exception) {
                    // Skip a chat that could not be fetched; continue loading others.
                }
            }
            _chats.value = loaded
            _status.value = if (loaded.isEmpty()) {
                "เชื่อมต่อแล้ว แต่ยังไม่พบห้องแชตในรายการหลัก"
            } else {
                "โหลดห้องแชตแล้ว ${loaded.size} ห้อง"
            }
        } catch (_: Exception) {
            _status.value = "เชื่อมต่อแล้ว แต่โหลดรายการห้องแชตไม่สำเร็จ"
        }
    }

    fun refreshChats() {
        val td = client ?: return
        scope.launch { loadChats(td) }
    }

    fun selectChat(chatId: Long) {
        _selectedChatId.value = chatId
    }

    fun submitPhone(phone: String) {
        val td = client ?: return
        scope.launch {
            try {
                td.send(TdApi.SetAuthenticationPhoneNumber(phone.trim(), null))
            } catch (_: Exception) {
                _status.value = "ส่งหมายเลขไม่สำเร็จ กรุณาตรวจสอบหมายเลข"
            }
        }
    }

    fun submitCode(code: String) {
        val td = client ?: return
        scope.launch {
            try {
                td.send(TdApi.CheckAuthenticationCode(code.trim()))
            } catch (_: Exception) {
                _status.value = "รหัสไม่ถูกต้องหรือหมดอายุ กรุณาลองใหม่"
            }
        }
    }

    fun submitPassword(password: String) {
        val td = client ?: return
        scope.launch {
            try {
                td.send(TdApi.CheckAuthenticationPassword(password))
            } catch (_: Exception) {
                _status.value = "รหัสผ่านยืนยันสองขั้นตอนไม่ถูกต้อง"
            }
        }
    }

    fun close() {
        scope.launch {
            try { client?.close() } catch (_: Exception) { }
            client = null
            _stage.value = "CLOSED"
            _status.value = "ตัดการเชื่อมต่อ Telegram แล้ว"
        }
    }
}
