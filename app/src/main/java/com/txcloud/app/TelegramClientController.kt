package com.txcloud.app
import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.drinkless.tdlib.TdApi
import io.github.tdlibandroid.ktx.TdClient

class TelegramClientController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var client: TdClient? = null
    private val _stage = MutableStateFlow("NOT_CONFIGURED")
    val stage: StateFlow<String> = _stage.asStateFlow()
    private val _status = MutableStateFlow("ยังไม่ได้เชื่อมต่อ Telegram")
    val status: StateFlow<String> = _status.asStateFlow()
    data class ChatItem(val id: Long, val title: String)
    data class ChatFileItem(val messageId: Long, val fileId: Int, val name: String, val size: Long, val kind: String)
    private val _chats = MutableStateFlow<List<ChatItem>>(emptyList())
    val chats: StateFlow<List<ChatItem>> = _chats.asStateFlow()
    private val _selectedChatId = MutableStateFlow<Long?>(null)
    val selectedChatId: StateFlow<Long?> = _selectedChatId.asStateFlow()
    private val _files = MutableStateFlow<List<ChatFileItem>>(emptyList())
    val files: StateFlow<List<ChatFileItem>> = _files.asStateFlow()
    private val _loadingFiles = MutableStateFlow(false)
    val loadingFiles: StateFlow<Boolean> = _loadingFiles.asStateFlow()

    fun connect(apiId: Int, apiHash: String) {
        if (apiId <= 0 || apiHash.isBlank()) { _stage.value = "NOT_CONFIGURED"; _status.value = "กรุณาตรวจสอบ API ID และ API Hash"; return }
        if (client != null) return
        scope.launch {
            try {
                _stage.value = "INITIALIZING"
                System.loadLibrary("tdjni")
                val td = TdClient(filesDir = File(appContext.filesDir, "tdlib").absolutePath, apiId = apiId, apiHash = apiHash, verbosityLevel = 1)
                client = td
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    td.updates.collect { update ->
                        if (update is TdApi.UpdateAuthorizationState) when (update.authorizationState) {
                            is TdApi.AuthorizationStateWaitTdlibParameters -> _status.value = "กำลังตั้งค่า Telegram..."
                            is TdApi.AuthorizationStateWaitPhoneNumber -> { _stage.value = "PHONE"; _status.value = "กรอกหมายเลขโทรศัพท์ Telegram" }
                            is TdApi.AuthorizationStateWaitCode -> { _stage.value = "CODE"; _status.value = "กรอกรหัสยืนยันที่ Telegram ส่งให้" }
                            is TdApi.AuthorizationStateWaitPassword -> { _stage.value = "PASSWORD"; _status.value = "บัญชีนี้เปิดการยืนยันสองขั้นตอน" }
                            is TdApi.AuthorizationStateReady -> { _stage.value = "READY"; _status.value = "กำลังค้นหาห้องที่คุณเป็นเจ้าของ..."; scope.launch { loadOwnedChats(td) } }
                            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing, is TdApi.AuthorizationStateClosed -> { _stage.value = "CLOSED"; _status.value = "Telegram Client ปิดการเชื่อมต่อ" }
                        }
                    }
                }
                td.init()
            } catch (_: Exception) { _stage.value = "ERROR"; _status.value = "เริ่ม Telegram ไม่สำเร็จ ตรวจสอบการตั้งค่าและอินเทอร์เน็ต"; client = null }
        }
    }

    private suspend fun loadOwnedChats(td: TdClient) {
        try {
            val me = td.send(TdApi.GetMe())
            val result = td.send(TdApi.GetChats(TdApi.ChatListMain(), 200))
            val owned = mutableListOf<ChatItem>()
            for (id in result.chatIds) try {
                val chat = td.send(TdApi.GetChat(id))
                if (chat.type !is TdApi.ChatTypeBasicGroup && chat.type !is TdApi.ChatTypeSupergroup) continue
                val member = td.send(TdApi.GetChatMember(id, TdApi.MessageSenderUser(me.id)))
                if (member.status is TdApi.ChatMemberStatusCreator) owned.add(ChatItem(chat.id, chat.title))
            } catch (_: Exception) { }
            _chats.value = owned
            _status.value = if (owned.isEmpty()) "เข้าสู่ระบบแล้ว แต่ไม่พบกลุ่มหรือช่องที่บัญชีนี้เป็นเจ้าของ" else "พบห้องที่คุณเป็นเจ้าของ " + owned.size + " ห้อง"
        } catch (_: Exception) { _status.value = "เข้าสู่ระบบแล้ว แต่ตรวจสอบเจ้าของห้องไม่สำเร็จ" }
    }
    fun refreshChats() { val td = client ?: return; scope.launch { loadOwnedChats(td) } }
    fun selectChat(chatId: Long) { _selectedChatId.value = chatId; _files.value = emptyList(); val td = client ?: return; scope.launch { loadChatFiles(td, chatId) } }
    fun refreshFiles() { val id = _selectedChatId.value ?: return; val td = client ?: return; scope.launch { loadChatFiles(td, id) } }

    private suspend fun loadChatFiles(td: TdClient, chatId: Long) {
        _loadingFiles.value = true
        try {
            val history = td.send(TdApi.GetChatHistory(chatId, 0, 0, 100, false))
            val found = mutableListOf<ChatFileItem>()
            for (m in history.messages) when (val c = m.content) {
                is TdApi.MessageDocument -> found.add(ChatFileItem(m.id, c.document.document.id, c.document.fileName, c.document.document.size.toLong(), "ไฟล์"))
                is TdApi.MessageVideo -> found.add(ChatFileItem(m.id, c.video.video.id, c.video.fileName.ifBlank { "video_" + m.id + ".mp4" }, c.video.video.size.toLong(), "วิดีโอ"))
                is TdApi.MessageAudio -> found.add(ChatFileItem(m.id, c.audio.audio.id, c.audio.fileName.ifBlank { "audio_" + m.id }, c.audio.audio.size.toLong(), "เสียง"))
                is TdApi.MessageAnimation -> found.add(ChatFileItem(m.id, c.animation.animation.id, c.animation.fileName.ifBlank { "animation_" + m.id }, c.animation.animation.size.toLong(), "ภาพเคลื่อนไหว"))
                is TdApi.MessagePhoto -> { val f = c.photo.sizes.lastOrNull()?.photo; if (f != null) found.add(ChatFileItem(m.id, f.id, "photo_" + m.id + ".jpg", f.size.toLong(), "รูปภาพ")) }
            }
            _files.value = found
            _status.value = "พบไฟล์ในห้องนี้ " + found.size + " รายการ"
        } catch (_: Exception) { _files.value = emptyList(); _status.value = "โหลดรายการไฟล์จากห้องนี้ไม่สำเร็จ" }
        finally { _loadingFiles.value = false }
    }
    private val _transferStatus = MutableStateFlow("")
    val transferStatus: StateFlow<String> = _transferStatus.asStateFlow()
    private var transferJob: Job? = null

    fun uploadFiles(chatId: Long, sourceFiles: List<File>) {
        val td = client ?: run { _transferStatus.value = "ยังไม่ได้เชื่อมต่อ Telegram"; return }
        if (sourceFiles.isEmpty()) return
        transferJob?.cancel()
        transferJob = scope.launch {
            var sent = 0
            try {
                for (file in sourceFiles) {
                    ensureActive()
                    if (!file.exists() || !file.isFile) continue
                    _transferStatus.value = "กำลังอัปโหลด " + file.name + " (" + (sent + 1) + "/" + sourceFiles.size + ")"
                    val document = TdApi.InputDocument(TdApi.InputFileLocal(file.absolutePath), null, true)
                    val input = TdApi.InputMessageDocument(document, null)
                    td.send(TdApi.SendMessage(chatId, null, null, null, null, input))
                    sent++
                }
                _transferStatus.value = "อัปโหลดสำเร็จ " + sent + "/" + sourceFiles.size + " ไฟล์"
                loadChatFiles(td, chatId)
            } catch (e: CancellationException) {
                _transferStatus.value = "ยกเลิกการอัปโหลดแล้ว"
                throw e
            } catch (e: Exception) {
                _transferStatus.value = "อัปโหลดไม่สำเร็จ: " + (e.message ?: "ตรวจสอบการเชื่อมต่อ")
            }
        }
    }

    fun downloadFiles(fileItems: List<ChatFileItem>, destination: DocumentFile, onFinished: (String) -> Unit) {
        val td = client ?: run { onFinished("ยังไม่ได้เชื่อมต่อ Telegram"); return }
        if (fileItems.isEmpty()) return
        transferJob?.cancel()
        transferJob = scope.launch {
            var saved = 0
            try {
                for ((index, item) in fileItems.withIndex()) {
                    ensureActive()
                    _transferStatus.value = "กำลังดาวน์โหลด " + item.name + " (" + (index + 1) + "/" + fileItems.size + ")"
                    val downloaded = td.send(TdApi.DownloadFile(item.fileId, 32, 0, 0, true))
                    val source = File(downloaded.local.path)
                    if (!source.exists() || !source.isFile) throw IllegalStateException("ไม่พบไฟล์ที่ดาวน์โหลด: " + item.name)
                    val safeName = item.name.replace("/", "_").ifBlank { "file_" + item.messageId }
                    val extension = safeName.substringAfterLast(".", "").lowercase()
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
                    val target = destination.findFile(safeName) ?: destination.createFile(mime, safeName)
                        ?: throw IllegalStateException("สร้างไฟล์ปลายทางไม่ได้: " + safeName)
                    val output = appContext.contentResolver.openOutputStream(target.uri)
                        ?: throw IllegalStateException("เปิดไฟล์ปลายทางไม่ได้: " + safeName)
                    source.inputStream().use { input -> output.use { out -> input.copyTo(out) } }
                    saved++
                }
                _transferStatus.value = "ดาวน์โหลดสำเร็จ " + saved + "/" + fileItems.size + " ไฟล์"
                withContext(Dispatchers.Main) { onFinished(_transferStatus.value) }
            } catch (e: CancellationException) {
                _transferStatus.value = "ยกเลิกการดาวน์โหลดแล้ว"
                throw e
            } catch (e: Exception) {
                _transferStatus.value = "ดาวน์โหลดไม่สำเร็จ: " + (e.message ?: "ตรวจสอบพื้นที่จัดเก็บ")
                withContext(Dispatchers.Main) { onFinished(_transferStatus.value) }
            }
        }
    }

    fun deleteFile(item: ChatFileItem) {
        val td = client ?: return
        val chatId = _selectedChatId.value ?: return
        scope.launch {
            try {
                td.send(TdApi.DeleteMessages(chatId, longArrayOf(item.messageId), true))
                _transferStatus.value = "ลบข้อความไฟล์แล้ว"
                loadChatFiles(td, chatId)
            } catch (e: Exception) { _transferStatus.value = "ลบไม่สำเร็จ: " + (e.message ?: "ไม่ทราบสาเหตุ") }
        }
    }

    fun cancelTransfer() { transferJob?.cancel(); transferJob = null }

    fun submitPhone(phone: String) { val td = client ?: return; scope.launch { try { td.send(TdApi.SetAuthenticationPhoneNumber(phone.trim(), null)) } catch (_: Exception) { _status.value = "ส่งหมายเลขไม่สำเร็จ กรุณาตรวจสอบหมายเลข" } } }
    fun submitCode(code: String) { val td = client ?: return; scope.launch { try { td.send(TdApi.CheckAuthenticationCode(code.trim())) } catch (_: Exception) { _status.value = "รหัสไม่ถูกต้องหรือหมดอายุ กรุณาลองใหม่" } } }
    fun submitPassword(password: String) { val td = client ?: return; scope.launch { try { td.send(TdApi.CheckAuthenticationPassword(password)) } catch (_: Exception) { _status.value = "รหัสผ่านยืนยันสองขั้นตอนไม่ถูกต้อง" } } }
    fun close() { scope.launch { try { client?.close() } catch (_: Exception) { }; client = null; _chats.value = emptyList(); _files.value = emptyList(); _selectedChatId.value = null; _stage.value = "CLOSED"; _status.value = "ตัดการเชื่อมต่อ Telegram แล้ว" } }
}
