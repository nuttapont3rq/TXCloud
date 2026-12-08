package com.txcloud.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// MT Manager Dark Palette
private val MtBgMain = Color(0xFF181A1F)
private val MtBgPane = Color(0xFF1E2127)
private val MtBgPaneActive = Color(0xFF232730)
private val MtBgHeader = Color(0xFF21252B)
private val MtBgPath = Color(0xFF1A1D23)
private val MtBgDock = Color(0xFF16181D)
private val MtBorder = Color(0xFF2C313C)
private val MtAccentBlue = Color(0xFF4D88FF)
private val MtAccentCyan = Color(0xFF56B6C2)
private val MtAccentYellow = Color(0xFFE5C07B)
private val MtAccentPurple = Color(0xFFC678DD)
private val MtAccentGreen = Color(0xFF98C379)
private val MtTextPrimary = Color(0xFFABB2BF)
private val MtTextBright = Color(0xFFE6EFFF)
private val MtTextMuted = Color(0xFF5C6370)
private val MtSelectBg = Color(0x384D88FF)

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
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    // Left = Local Storage (/sdcard), Right = Cloud Workspace
    val prefs = remember { context.getSharedPreferences("txcloud_storage", Context.MODE_PRIVATE) }
    var leftFolder by remember {
        mutableStateOf(prefs.getString("local_tree_uri", null)?.let { saved ->
            runCatching { DocumentFile.fromTreeUri(context, Uri.parse(saved)) }.getOrNull()
        })
    }
    val cloudRoot = remember { DocumentFile.fromFile(File(context.filesDir, "workspace").apply { mkdirs() }) }
    var rightFolder by remember { mutableStateOf<DocumentFile?>(cloudRoot) }

    var activePane by remember { mutableIntStateOf(0) } // 0 = Left (L), 1 = Right (C)
    var refreshKey by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    // Selection states per pane
    var leftSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var rightSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Search & Sort states
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableIntStateOf(0) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Clipboard & Transfer states
    var sharedClipboard by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var sharedCut by remember { mutableStateOf(false) }
    var transferBusy by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }

    // Dialog states
    var showCreateDialog by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var showActionDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<List<DocumentFile>?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) { }
            leftFolder = DocumentFile.fromTreeUri(context, uri)
            leftSelected = emptySet()
            prefs.edit().putString("local_tree_uri", uri.toString()).apply()
            refreshKey++
        }
    }

    val leftFiles = remember(leftFolder, refreshKey) { leftFolder?.listFiles()?.toList().orEmpty() }
    val rightFiles = remember(rightFolder, refreshKey) { rightFolder?.listFiles()?.toList().orEmpty() }

    val activeSelectedCount = if (activePane == 0) leftSelected.size else rightSelected.size
    val activeChosenFiles = remember(activePane, leftFiles, rightFiles, leftSelected, rightSelected) {
        if (activePane == 0) leftFiles.filter { it.uri.toString() in leftSelected }
        else rightFiles.filter { it.uri.toString() in rightSelected }
    }

    // Storage calculation for Drawer bar
    val usedBytes = remember(refreshKey) {
        File(context.filesDir, "workspace").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = MtAccentBlue,
            secondary = MtAccentCyan,
            background = MtBgMain,
            surface = MtBgPane,
            surfaceVariant = MtBgHeader
        )
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color(0x94000000),
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier.width(275.dp),
                    drawerContainerColor = MtBgPane,
                    drawerShape = RoundedCornerShape(0.dp)
                ) {
                    // Drawer Header (MT Manager Style)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF232936), Color(0xFF191D24))
                                )
                            )
                            .drawBehind {
                                drawLine(
                                    color = MtBorder,
                                    start = Offset(0f, size.height),
                                    end = Offset(size.width, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MtAccentBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "TX",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("TXCloud", color = MtTextBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("Cloud & Dual-Pane Manager", color = MtAccentCyan, fontSize = 11.sp)
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Storage Bar Box
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x40000000))
                                .border(1.dp, Color(0x0DFFFFFF), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("TXCloud Storage", color = MtTextPrimary, fontSize = 11.sp)
                                Text("${formatSize(usedBytes)} / 100 GB", color = MtTextPrimary, fontSize = 11.sp)
                            }
                            Spacer(Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MtBorder)
                            ) {
                                val ratio = (usedBytes.toFloat() / (100f * 1024f * 1024f * 1024f)).coerceIn(0.04f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MtAccentBlue)
                                )
                            }
                        }
                    }

                    // Drawer Menu Items
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            "STORAGE",
                            color = MtTextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.Cloud,
                            label = "TXCloud Drive (Left Pane)",
                            active = activePane == 1,
                            onClick = {
                                activePane = 1
                                rightFolder = cloudRoot
                                scope.launch { drawerState.close() }
                            }
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.Smartphone,
                            label = "Internal Storage (Right Pane)",
                            active = activePane == 0,
                            onClick = {
                                activePane = 0
                                scope.launch { drawerState.close() }
                                folderPicker.launch(null)
                            }
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.Bookmark,
                            label = "Create folder in active pane",
                            active = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                createName = ""
                                showCreateDialog = true
                            }
                        )

                        HorizontalDivider(color = MtBorder, modifier = Modifier.padding(vertical = 6.dp))

                        Text(
                            "TOOLS",
                            color = MtTextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.SwapHoriz,
                            label = "Manage selected (${activeSelectedCount})",
                            active = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                if (activeChosenFiles.isNotEmpty()) showActionDialog = true
                                else message = "Tap file icons to select items first"
                            }
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.Refresh,
                            label = "Refresh both panes",
                            active = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                refreshKey++
                            }
                        )
                        DrawerMenuItem(
                            icon = Icons.Default.Settings,
                            label = "Change file sorting",
                            active = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                sortMode = (sortMode + 1) % 4
                                message = "Sort by: " + when (sortMode) {
                                    1 -> "Name (Z → A)"
                                    2 -> "File size"
                                    3 -> "Last modified"
                                    else -> "Name (A → Z)"
                                }
                            }
                        )
                    }
                }
            }
        ) {
            Scaffold(
                containerColor = MtBgMain,
                topBar = {
                    Column {
                        // 1. TOP APP BAR (64.dp with a roomier MT Manager-style header)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .background(MtBgHeader)
                                .drawBehind {
                                    drawLine(
                                        color = MtBorder,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.offset(y = 25.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Hamburger menu button
                                CompactTopIconButton(
                                    icon = Icons.Default.Menu,
                                    contentDescription = "Open navigation drawer",
                                    buttonSize = 48.dp,
                                    iconSize = 25.dp,
                                    onClick = { scope.launch { drawerState.open() } }
                                )
                                Spacer(Modifier.width(4.dp))
                                Column {
                                    Text(
                                        text = "TXCloud",
                                        color = MtTextBright,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 18.sp
                                    )
                                    val sideText = if (activePane == 0) "Right pane (L)" else "Left pane (C)"
                                    val subText = if (activeSelectedCount > 0) "$sideText • $activeSelectedCount selected"
                                    else "$sideText • Ready"
                                    Text(
                                        text = subText,
                                        color = MtAccentCyan,
                                        fontSize = 10.5.sp,
                                        lineHeight = 12.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.offset(y = 25.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactTopIconButton(
                                    icon = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = if (showSearchBar || searchQuery.isNotEmpty()) MtAccentBlue else MtTextBright,
                                    onClick = {
                                        showSearchBar = !showSearchBar
                                        if (!showSearchBar) searchQuery = ""
                                    }
                                )
                                CompactTopIconButton(
                                    icon = Icons.Default.Refresh,
                                    contentDescription = "Refresh",
                                    onClick = { refreshKey++ }
                                )
                                Box {
                                    CompactTopIconButton(
                                        icon = Icons.Default.MoreVert,
                                        contentDescription = "More options",
                                        onClick = { showMoreMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false },
                                        containerColor = MtBgHeader
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Choose local folder (L)", color = MtTextBright, fontSize = 13.sp) },
                                            onClick = { showMoreMenu = false; folderPicker.launch(null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Create new folder", color = MtTextBright, fontSize = 13.sp) },
                                            onClick = { showMoreMenu = false; createName = ""; showCreateDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Select all in this pane", color = MtTextBright, fontSize = 13.sp) },
                                            onClick = {
                                                showMoreMenu = false
                                                if (activePane == 0) leftSelected = leftFiles.map { it.uri.toString() }.toSet()
                                                else rightSelected = rightFiles.map { it.uri.toString() }.toSet()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Clear selection", color = MtTextBright, fontSize = 13.sp) },
                                            onClick = {
                                                showMoreMenu = false
                                                leftSelected = emptySet()
                                                rightSelected = emptySet()
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Optional Compact Search Bar
                        if (showSearchBar) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .background(MtBgPath)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicSearchInput(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    modifier = Modifier.weight(1f)
                                )
                                if (searchQuery.isNotEmpty()) {
                                    TextButton(
                                        onClick = { searchQuery = "" },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text("Clear", color = MtAccentCyan, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        // 2. PATH BAR (32.dp exact height with active underline indicator)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .background(MtBgPath)
                                .drawBehind {
                                    drawLine(
                                        color = MtBorder,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                        ) {
                            // Left Path Segment (C:)
                            PathBarSegment(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                badge = "C:",
                                pathText = buildDisplayPath(rightFolder, "/TXCloud/Root"),
                                isActive = activePane == 1,
                                onClick = { activePane = 1 }
                            )                            // Right Path Segment (L:)
                            PathBarSegment(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .drawBehind {
                                        drawLine(
                                            color = MtBorder,
                                            start = Offset(size.width, 0f),
                                            end = Offset(size.width, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    },
                                badge = "L:",
                                pathText = buildDisplayPath(leftFolder, "/sdcard (tap to select)"),
                                isActive = activePane == 0,
                                onClick = {
                                    activePane = 0
                                    if (leftFolder == null) folderPicker.launch(null)
                                }
                            )


                        }

                        // Transfer / Clipboard Status Strip (only visible when active)
                        if (transferBusy) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                                color = MtAccentBlue,
                                trackColor = MtBgPath
                            )
                            if (progressText.isNotEmpty()) {
                                Text(
                                    text = progressText,
                                    color = MtAccentCyan,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MtBgPath)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        } else if (sharedClipboard.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .background(Color(0xFF1F2736))
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${if (sharedCut) "Cut" else "Copy"} ${sharedClipboard.size} items",
                                    color = MtTextBright,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Paste here",
                                    color = MtAccentBlue,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable {
                                            val destFolder = if (activePane == 0) leftFolder else rightFolder
                                            if (destFolder == null) {
                                                message = "Choose a destination folder first"
                                            } else if (!transferBusy) {
                                                val clip = sharedClipboard
                                                scope.launch {
                                                    transferBusy = true
                                                    try {
                                                        val created = mutableListOf<DocumentFile>()
                                                        try {
                                                            clip.forEachIndexed { idx, item ->
                                                                progressText = "Pasting ${idx + 1}/${clip.size}: ${item.name}"
                                                                val copied = withContext(Dispatchers.IO) { copyDocument(context, item, destFolder) }
                                                                created.add(copied)
                                                            }
                                                        } catch (e: Exception) {
                                                            withContext(Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                                                            throw e
                                                        }
                                                        if (sharedCut) {
                                                            progressText = "Removing originals"
                                                            val remaining = withContext(Dispatchers.IO) { clip.filterNot { deleteDocumentRecursively(it) } }
                                                            sharedClipboard = remaining
                                                            sharedCut = remaining.isNotEmpty()
                                                        } else {
                                                            sharedClipboard = emptyList()
                                                            sharedCut = false
                                                        }
                                                        refreshKey++
                                                        message = "Completed ${created.size} items"
                                                    } catch (e: Exception) {
                                                        message = "Paste failed: ${e.message ?: "An error occurred"}"
                                                    } finally {
                                                        transferBusy = false
                                                        progressText = ""
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 8.dp)
                                )
                                Text(
                                    text = "Clear",
                                    color = MtTextMuted,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier
                                        .clickable {
                                            sharedClipboard = emptyList()
                                            sharedCut = false
                                        }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    Column {
                        // Reserved extension area for future tools
                        Spacer(Modifier.fillMaxWidth().height(34.dp).background(MtBgMain))
                        // 4. BOTTOM ACTION DOCK (58.dp reserved modular space with +Fn slots)
                        Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .background(MtBgDock)
                            .drawBehind {
                                drawLine(
                                    color = MtBorder,
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, 0f),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Primary Transfer Action Slot
                        DockSlotButton(
                            modifier = Modifier.weight(1f),
                            tag = "⇄ Transfer",
                            subtitle = if (activeSelectedCount > 0) "Transfer ($activeSelectedCount)" else "Local ↔ Cloud",
                            isPrimary = true,
                            onClick = {
                                if (activeChosenFiles.isEmpty()) {
                                    message = "Tap file icons to select items before transferring"
                                } else {
                                    showActionDialog = true
                                }
                            }
                        )

                        // Reserved Custom Function Slots (+Fn 1, +Fn 2, +Fn 3)
                        DockSlotButton(
                            modifier = Modifier.weight(1f),
                            tag = "+Fn 1",
                            subtitle = "Reserved",
                            isPrimary = false,
                            onClick = { message = "Function slot 1 (+Fn 1) is reserved for a future action" }
                        )
                        DockSlotButton(
                            modifier = Modifier.weight(1f),
                            tag = "+Fn 2",
                            subtitle = "Reserved",
                            isPrimary = false,
                            onClick = { message = "Function slot 2 (+Fn 2) is reserved for a future action" }
                        )
                        DockSlotButton(
                            modifier = Modifier.weight(1f),
                            tag = "+Fn 3",
                            subtitle = "Reserved",
                            isPrimary = false,
                            onClick = { message = "Function slot 3 (+Fn 3) is reserved for a future action" }
                        )
                    }
                    }
                }
            ) { innerPadding ->
                // 3. DUAL-PANE FILE LISTS (44.dp per row)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Left Pane (TXCloud)
                    MtFilePane(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxHeight(),
                        isActive = activePane == 1,
                        currentFolder = rightFolder,
                        canGoUp = rightFolder != null && rightFolder?.uri != cloudRoot.uri && rightFolder?.parentFile != null,
                        files = rightFiles,
                        selectedUris = rightSelected,
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        emptyHint = "TXCloud Workspace\nEmpty folder",
                        onPaneFocus = { activePane = 1 },
                        onEmptyAction = {
                            activePane = 1
                            createName = ""
                            showCreateDialog = true
                        },
                        onGoUp = {
                            activePane = 1
                            if (rightFolder?.uri != cloudRoot.uri) {
                                rightFolder?.parentFile?.let {
                                    rightFolder = it
                                    rightSelected = emptySet()
                                }
                            }
                        },
                        onOpenFolder = { folder ->
                            activePane = 1
                            rightFolder = folder
                            rightSelected = emptySet()
                        },
                        onOpenFile = { file ->
                            activePane = 1
                            openDocument(context, file)
                        },
                        onToggleSelect = { uriKey ->
                            activePane = 1
                            rightSelected = if (uriKey in rightSelected) rightSelected - uriKey else rightSelected + uriKey
                        },
                        onLongPressFile = { uriKey ->
                            activePane = 1
                            rightSelected = rightSelected + uriKey
                            showActionDialog = true
                        }
                    )                    // Fixed center divider keeps both panes exactly equal in width.
                    Spacer(
                        modifier = Modifier
                            .width(0.5.dp)
                            .fillMaxHeight()
                            .background(MtBorder)
                    )

                    // Right Pane (Local)
                    MtFilePane(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxHeight(),
                        isActive = activePane == 0,
                        currentFolder = leftFolder,
                        canGoUp = leftFolder?.parentFile != null,
                        files = leftFiles,
                        selectedUris = leftSelected,
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        emptyHint = "Tap to choose a folder\non this device (/sdcard)",
                        onPaneFocus = { activePane = 0 },
                        onEmptyAction = { folderPicker.launch(null) },
                        onGoUp = {
                            activePane = 0
                            leftFolder?.parentFile?.let {
                                leftFolder = it
                                leftSelected = emptySet()
                            }
                        },
                        onOpenFolder = { folder ->
                            activePane = 0
                            leftFolder = folder
                            leftSelected = emptySet()
                        },
                        onOpenFile = { file ->
                            activePane = 0
                            openDocument(context, file)
                        },
                        onToggleSelect = { uriKey ->
                            activePane = 0
                            leftSelected = if (uriKey in leftSelected) leftSelected - uriKey else leftSelected + uriKey
                        },
                        onLongPressFile = { uriKey ->
                            activePane = 0
                            leftSelected = leftSelected + uriKey
                            showActionDialog = true
                        }
                    )


                }
            }
        }

        // Action Menu Dialog for Multi-selected Files
        if (showActionDialog && activeChosenFiles.isNotEmpty()) {
            val destFolder = if (activePane == 0) rightFolder else leftFolder
            AlertDialog(
                onDismissRequest = { showActionDialog = false },
                containerColor = MtBgHeader,
                title = { Text("Manage ${activeChosenFiles.size} items", color = MtTextBright, fontSize = 16.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        DialogActionRow("Copy to other pane (${if (activePane == 0) "C:" else "L:"})") {
                            showActionDialog = false
                            if (destFolder == null) {
                                message = "Choose a destination folder in the other pane first"
                            } else if (!transferBusy) {
                                val itemsToCopy = activeChosenFiles
                                scope.launch {
                                    transferBusy = true
                                    val created = mutableListOf<DocumentFile>()
                                    try {
                                        itemsToCopy.forEachIndexed { idx, item ->
                                            progressText = "Copying ${idx + 1}/${itemsToCopy.size}: ${item.name}"
                                            val copied = withContext(Dispatchers.IO) { copyDocument(context, item, destFolder) }
                                            created.add(copied)
                                        }
                                        if (activePane == 0) leftSelected = emptySet() else rightSelected = emptySet()
                                        refreshKey++
                                        message = "Copied ${created.size} items"
                                    } catch (e: Exception) {
                                        withContext(Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                                        message = "Copy failed: ${e.message ?: "An error occurred"}"
                                    } finally {
                                        transferBusy = false
                                        progressText = ""
                                    }
                                }
                            }
                        }
                        DialogActionRow("Move to other pane (${if (activePane == 0) "C:" else "L:"})") {
                            showActionDialog = false
                            if (destFolder == null) {
                                message = "Choose a destination folder in the other pane first"
                            } else if (!transferBusy) {
                                val itemsToMove = activeChosenFiles
                                scope.launch {
                                    transferBusy = true
                                    val created = mutableListOf<DocumentFile>()
                                    try {
                                        itemsToMove.forEachIndexed { idx, item ->
                                            progressText = "Moving ${idx + 1}/${itemsToMove.size}: ${item.name}"
                                            val copied = withContext(Dispatchers.IO) { copyDocument(context, item, destFolder) }
                                            created.add(copied)
                                        }
                                        val remaining = withContext(Dispatchers.IO) { itemsToMove.filterNot { deleteDocumentRecursively(it) } }
                                        if (activePane == 0) leftSelected = emptySet() else rightSelected = emptySet()
                                        refreshKey++
                                        message = if (remaining.isEmpty()) "Moved ${itemsToMove.size} items"
                                        else "Copied, but could not delete originals ${remaining.size} items"
                                    } catch (e: Exception) {
                                        withContext(Dispatchers.IO) { created.asReversed().forEach { deleteDocumentRecursively(it) } }
                                        message = "Move failed: ${e.message ?: "An error occurred"}"
                                    } finally {
                                        transferBusy = false
                                        progressText = ""
                                    }
                                }
                            }
                        }
                        DialogActionRow("Copy to clipboard") {
                            sharedClipboard = activeChosenFiles
                            sharedCut = false
                            showActionDialog = false
                            message = "Copied ${activeChosenFiles.size} items to clipboard"
                        }
                        DialogActionRow("Cut to clipboard") {
                            sharedClipboard = activeChosenFiles
                            sharedCut = true
                            showActionDialog = false
                            message = "${activeChosenFiles.size} items are ready to move. Use Paste in the destination folder."
                        }
                        DialogActionRow("Rename") {
                            showActionDialog = false
                            if (activeChosenFiles.size != 1) {
                                message = "Rename one item at a time"
                            } else {
                                renameTarget = activeChosenFiles.first()
                                renameValue = renameTarget?.name.orEmpty()
                                showRenameDialog = true
                            }
                        }
                        DialogActionRow("Share") {
                            showActionDialog = false
                            if (activeChosenFiles.size == 1) shareDocument(context, activeChosenFiles.first())
                            else message = "Share one item at a time"
                        }
                        DialogActionRow("Delete selected items", textColor = Color(0xFFE06C75)) {
                            pendingDelete = activeChosenFiles
                            showActionDialog = false
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showActionDialog = false }) {
                        Text("Close", color = MtAccentCyan)
                    }
                }
            )
        }

        // Delete Confirmation Dialog
        if (pendingDelete != null) {
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = MtBgHeader,
                title = { Text("Confirm deletion", color = MtTextBright) },
                text = { Text("Delete ${pendingDelete!!.size} items?", color = MtTextPrimary) },
                confirmButton = {
                    TextButton(onClick = {
                        val targets = pendingDelete.orEmpty()
                        pendingDelete = null
                        if (!transferBusy) {
                            scope.launch {
                                transferBusy = true
                                try {
                                    val removed = withContext(Dispatchers.IO) { targets.count { deleteDocumentRecursively(it) } }
                                    if (activePane == 0) leftSelected = emptySet() else rightSelected = emptySet()
                                    refreshKey++
                                    message = "Deleted $removed/${targets.size} items"
                                } catch (e: Exception) {
                                    message = "Delete failed: ${e.message}"
                                } finally {
                                    transferBusy = false
                                }
                            }
                        }
                    }) { Text("Delete", color = Color(0xFFE06C75)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = MtTextPrimary) }
                }
            )
        }

        // Create Folder Dialog
        if (showCreateDialog) {
            val targetDir = if (activePane == 0) leftFolder else rightFolder
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                containerColor = MtBgHeader,
                title = { Text("Create new folder", color = MtTextBright) },
                text = {
                    OutlinedTextField(
                        value = createName,
                        onValueChange = { createName = it },
                        label = { Text("Folder name") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val ok = createName.isNotBlank() && !createName.contains("/") &&
                                targetDir?.createDirectory(createName.trim()) != null
                        message = if (ok) "Folder created" else "Could not create folder. Check that a destination folder is selected."
                        showCreateDialog = false
                        refreshKey++
                    }) { Text("Create", color = MtAccentBlue) }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = MtTextPrimary) }
                }
            )
        }

        // Rename Dialog
        if (showRenameDialog) {
            AlertDialog(
                onDismissRequest = { showRenameDialog = false },
                containerColor = MtBgHeader,
                title = { Text("Rename", color = MtTextBright) },
                text = {
                    OutlinedTextField(
                        value = renameValue,
                        onValueChange = { renameValue = it },
                        label = { Text("New name") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val ok = renameValue.isNotBlank() && !renameValue.contains("/") &&
                                renameTarget?.renameTo(renameValue.trim()) == true
                        message = if (ok) "Rename successful" else "Rename failed"
                        showRenameDialog = false
                        if (activePane == 0) leftSelected = emptySet() else rightSelected = emptySet()
                        refreshKey++
                    }) { Text("Save", color = MtAccentBlue) }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = MtTextPrimary) }
                }
            )
        }

        // Status Toast / Alert Dialog
        if (message != null) {
            AlertDialog(
                onDismissRequest = { message = null },
                containerColor = MtBgHeader,
                title = { Text("TXCloud", color = MtTextBright, fontSize = 15.sp) },
                text = { Text(message.orEmpty(), color = MtTextPrimary, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = { message = null }) {
                        Text("OK", color = MtAccentBlue)
                    }
                }
            )
        }
    }
}

@Composable
private fun CompactTopIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = MtTextBright,
    buttonSize: androidx.compose.ui.unit.Dp = 38.dp,
    iconSize: androidx.compose.ui.unit.Dp = 21.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun PathBarSegment(
    modifier: Modifier,
    badge: String,
    pathText: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .background(if (isActive) Color(0x144D88FF) else Color.Transparent)
            .drawBehind {
                if (isActive) {
                    drawLine(
                        color = MtAccentBlue,
                        start = Offset(0f, size.height - 1.dp.toPx()),
                        end = Offset(size.width, size.height - 1.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(if (isActive) MtAccentBlue else Color(0x14FFFFFF))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(
                text = badge,
                color = if (isActive) Color.White else MtAccentCyan,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 11.sp
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = pathText,
            color = if (isActive) MtTextBright else MtTextMuted,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MtFilePane(
    modifier: Modifier,
    isActive: Boolean,
    currentFolder: DocumentFile?,
    canGoUp: Boolean,
    files: List<DocumentFile>,
    selectedUris: Set<String>,
    searchQuery: String,
    sortMode: Int,
    emptyHint: String,
    onPaneFocus: () -> Unit,
    onEmptyAction: () -> Unit,
    onGoUp: () -> Unit,
    onOpenFolder: (DocumentFile) -> Unit,
    onOpenFile: (DocumentFile) -> Unit,
    onToggleSelect: (String) -> Unit,
    onLongPressFile: (String) -> Unit
) {
    val sortedFiles = remember(files, searchQuery, sortMode) {
        files.filter { searchQuery.isBlank() || (it.name ?: "").contains(searchQuery.trim(), ignoreCase = true) }
            .sortedWith(Comparator { first, second ->
                val dirOrder = second.isDirectory.compareTo(first.isDirectory)
                if (dirOrder != 0) dirOrder else when (sortMode) {
                    1 -> (second.name ?: "").compareTo(first.name ?: "", ignoreCase = true)
                    2 -> second.length().compareTo(first.length())
                    3 -> second.lastModified().compareTo(first.lastModified())
                    else -> (first.name ?: "").compareTo(second.name ?: "", ignoreCase = true)
                }
            })
    }

    Box(
        modifier = modifier
            .background(if (isActive) MtBgPaneActive else MtBgPane)
            .clickable { onPaneFocus() }
    ) {
        if (currentFolder == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onEmptyAction() }
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emptyHint,
                    color = MtTextMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                // Parent Directory ".." Row (44.dp exact height)
                if (canGoUp) {
                    item(key = "parent_dir_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .drawBehind {
                                    drawLine(
                                        color = Color(0x732C313C),
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                                .clickable { onGoUp() }
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0x0DFFFFFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Reply,
                                    contentDescription = "Go up",
                                    tint = MtTextMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("..", color = MtTextBright, fontSize = 12.5.sp, lineHeight = 15.sp)
                                Text("Go to parent folder", color = MtTextMuted, fontSize = 10.sp, lineHeight = 12.sp)
                            }
                        }
                    }
                }

                // File & Folder Rows (44.dp exact height)
                items(sortedFiles, key = { it.uri.toString() }) { file ->
                    val uriKey = file.uri.toString()
                    val isSelected = uriKey in selectedUris
                    val name = file.name ?: "Unnamed"
                    val (iconVec, iconTint, iconBg) = resolveFileVisuals(file)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(if (isSelected) MtSelectBg else Color.Transparent)
                            .drawBehind {
                                if (isSelected) {
                                    drawRect(
                                        color = MtAccentBlue,
                                        topLeft = Offset.Zero,
                                        size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)
                                    )
                                }
                                drawLine(
                                    color = Color(0x732C313C),
                                    start = Offset(0f, size.height),
                                    end = Offset(size.width, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            .combinedClickable(
                                onClick = {
                                    if (selectedUris.isNotEmpty()) {
                                        onToggleSelect(uriKey)
                                    } else if (file.isDirectory) {
                                        onOpenFolder(file)
                                    } else {
                                        onOpenFile(file)
                                    }
                                },
                                onLongClick = { onLongPressFile(uriKey) }
                            )
                            .padding(horizontal = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Compact file icon leaves more room for filenames in narrow panes.
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelected) MtAccentBlue else iconBg)
                                .clickable { onToggleSelect(uriKey) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconVec,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else iconTint,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        Spacer(Modifier.width(2.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                color = MtTextBright,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                            val metaText = if (file.isDirectory) {
                                "Folder • ${formatTime(file.lastModified())}"
                            } else {
                                "${formatSize(file.length())} • ${formatTime(file.lastModified())}"
                            }
                            Text(
                                text = metaText,
                                color = MtTextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockSlotButton(
    modifier: Modifier,
    tag: String,
    subtitle: String,
    isPrimary: Boolean,
    onClick: () -> Unit
) {
    val strokeColor = if (isPrimary) Color(0x664D88FF) else Color(0xFF3B4252)
    val bgColor = if (isPrimary) Color(0x1A4D88FF) else Color(0x05FFFFFF)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .drawBehind {
                val strokeWidth = 1.dp.toPx()
                drawRoundRect(
                    color = strokeColor,
                    size = size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = strokeWidth,
                        pathEffect = if (isPrimary) null else PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                )
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = tag,
                color = MtAccentCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 13.sp
            )
            Text(
                text = subtitle,
                color = if (isPrimary) MtTextBright else MtTextMuted,
                fontSize = 10.sp,
                lineHeight = 12.sp
            )
        }
    }
}

@Composable
private fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(if (active) Color(0x244D88FF) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) MtAccentBlue else MtTextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = if (active) MtAccentBlue else MtTextPrimary,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DialogActionRow(
    label: String,
    textColor: Color = MtTextBright,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
    ) {
        Text(text = label, color = textColor, fontSize = 13.5.sp)
    }
}

@Composable
private fun BasicSearchInput(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = MtTextBright, fontSize = 12.5.sp),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MtAccentBlue),
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MtBgPane)
            .border(1.dp, MtBorder, RoundedCornerShape(5.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        decorationBox = { innerTextField ->
            if (query.isEmpty()) {
                Text("Search file names...", color = MtTextMuted, fontSize = 12.sp)
            }
            innerTextField()
        }
    )
}

private fun resolveFileVisuals(file: DocumentFile): Triple<ImageVector, Color, Color> {
    if (file.isDirectory) {
        return Triple(Icons.Default.Folder, MtAccentYellow, Color(0x1FE5C07B))
    }
    val ext = file.name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return when (ext) {
        "zip", "rar", "7z", "tar", "gz", "apk" ->
            Triple(Icons.Default.FolderZip, MtAccentPurple, Color(0x1FC678DD))
        "mp4", "mkv", "avi", "mov", "mp3", "wav", "flac" ->
            Triple(Icons.Default.PlayArrow, MtAccentGreen, Color(0x1F98C379))
        else ->
            Triple(Icons.Default.Description, MtAccentCyan, Color(0x1F56B6C2))
    }
}

private fun buildDisplayPath(folder: DocumentFile?, fallback: String): String {
    if (folder == null) return fallback
    val uriPath = folder.uri.path
    if (folder.uri.scheme == "file" && uriPath != null) {
        val idx = uriPath.indexOf("/workspace")
        return if (idx >= 0) "/TXCloud" + uriPath.substring(idx + "/workspace".length).ifEmpty { "/Root" }
        else uriPath
    }
    val lastSeg = folder.uri.lastPathSegment
    if (lastSeg != null && lastSeg.contains(':')) {
        val sub = lastSeg.substringAfter(':')
        return if (sub.isEmpty()) "/sdcard" else "/sdcard/$sub"
    }
    return "/${folder.name ?: "Root"}"
}

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return "-"
    return SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(millis))
}

private fun copyDocument(context: Context, source: DocumentFile, destination: DocumentFile): DocumentFile {
    require(source.uri != destination.uri) { "Cannot copy a folder into itself" }
    var ancestor: DocumentFile? = destination
    while (ancestor != null) {
        require(ancestor.uri != source.uri) { "Cannot copy a folder into its own subfolder" }
        ancestor = ancestor.parentFile
    }
    val requestedName = source.name ?: "item"
    val name = uniqueDocumentName(destination, requestedName)
    if (source.isDirectory) {
        val target = destination.createDirectory(name) ?: error("Could not create folder: $name")
        try {
            source.listFiles().forEach { child -> copyDocument(context, child, target) }
            return target
        } catch (e: Exception) {
            deleteDocumentRecursively(target)
            throw e
        }
    } else {
        val target = destination.createFile(source.type ?: "application/octet-stream", name) ?: error("Could not create file: $name")
        try {
            val input = context.contentResolver.openInputStream(source.uri) ?: error("Could not read file: $name")
            input.use { src ->
                val output = context.contentResolver.openOutputStream(target.uri) ?: error("Could not write file: $name")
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

private fun openDocument(context: Context, file: DocumentFile) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.uri, file.type ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (_: Exception) { }
}

private fun shareDocument(context: Context, file: DocumentFile) {
    try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = file.type ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share file"))
    } catch (_: Exception) { }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
