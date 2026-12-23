package com.neofiles.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val NeoRed = Color(0xFFE53935)
private val NeoAccents = listOf(Color(0xFFE53935), Color(0xFF00A8A8), Color(0xFF7C4DFF), Color(0xFF2979FF), Color(0xFFFF8F00), Color(0xFFEC407A), Color(0xFF43A047), Color(0xFF607D8B))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NeoFilesApp() }
    }
}

@Composable
private fun NeoFilesApp() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("neo_files", android.content.Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(preferences.getBoolean("dark_theme", false)) }
    var accentIndex by remember { mutableIntStateOf(context.getSharedPreferences("neo_files", 0).getInt("accent", 0).coerceIn(0, 7)) }
    val accent = NeoAccents[accentIndex]
    var systemTheme by remember { mutableStateOf(preferences.getBoolean("system_theme", true)) }
    var dynamicColor by remember { mutableStateOf(preferences.getBoolean("dynamic_color", false)) }
    var rootDir by remember { mutableStateOf<DocumentFile?>(null) }
    var allFilesAccess by remember { mutableStateOf(Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()) }
    var currentDir by remember { mutableStateOf<DocumentFile?>(null) }
    var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var libraryFiles by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("Все") }
    var favoriteUris by remember { mutableStateOf(preferences.getStringSet("favorites", null)?.toSet() ?: emptySet()) }
    var recentUris by remember { mutableStateOf(preferences.getStringSet("recent", null)?.toSet() ?: emptySet()) }
    var recentOrder by remember { mutableStateOf(preferences.getString("recent_order", "").orEmpty().split("\n").filter { it.isNotBlank() }) }
    var grid by remember { mutableStateOf(false) }
    var iconSize by remember { mutableIntStateOf(preferences.getInt("icon_size", 28).coerceIn(20, 48)) }
    var monochromeIcons by remember { mutableStateOf(preferences.getBoolean("monochrome_icons", false)) }
    var showBottomLabels by remember { mutableStateOf(preferences.getBoolean("bottom_labels", true)) }
    var bottomCompact by remember { mutableStateOf(preferences.getBoolean("bottom_compact", false)) }
    var animateTabs by remember { mutableStateOf(preferences.getBoolean("animate_tabs", true)) }
    var animationSpeed by remember { mutableIntStateOf(preferences.getInt("animation_speed", 3).coerceIn(1, 5)) }
    var glassAlpha by remember { mutableIntStateOf(preferences.getInt("glass_alpha", 82).coerceIn(20, 100)) }
    var glassEnabled by remember { mutableStateOf(preferences.getBoolean("glass_enabled", true)) }
    var showCreate by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var storageStats by remember { mutableStateOf<StorageStats?>(null) }
    var scanningStorage by remember { mutableStateOf(false) }
    var scanVersion by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var appUnlocked by remember { mutableStateOf(!preferences.getBoolean("app_lock", false)) }
    var unlockPin by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(preferences.getBoolean("confirm_delete", true)) }
    var pendingDeleteUris by remember { mutableStateOf<Set<String>?>(null) }
    var pendingDeleteFile by remember { mutableStateOf<DocumentFile?>(null) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf("Имя") }
    var detailsText by remember { mutableStateOf<String?>(null) }
    var transferItems by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var transferOperation by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val isDark = if (systemTheme) androidx.compose.foundation.isSystemInDarkTheme() else dark

    fun refresh() {
        val dir = currentDir ?: return
        entries = dir.listFiles().sortedWith(compareBy<DocumentFile>({ !it.isDirectory }, { it.name?.lowercase(Locale.getDefault()) ?: "" }))
    }

    val allFilesAccessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        allFilesAccess = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
        if (allFilesAccess) {
            val storageRoot = DocumentFile.fromFile(Environment.getExternalStorageDirectory())
            rootDir = storageRoot
            currentDir = storageRoot
            selectedTab = 1
            message = "Доступ ко всему общему хранилищу включён"
        }
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            allFilesAccessLauncher.launch(intent)
        } else {
            val storageRoot = DocumentFile.fromFile(Environment.getExternalStorageDirectory())
            rootDir = storageRoot
            currentDir = storageRoot
            selectedTab = 1
        }
    }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val selected = DocumentFile.fromTreeUri(context, uri)
            rootDir = selected
            currentDir = if (selectedTab == 6 && selected != null) (selected.findFile(".NEO_TRASH") ?: selected.createDirectory(".NEO_TRASH")) else selected
            if (selectedTab == 6) activeCategory = "Корзина"
        }
    }

    val destinationPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val destination = DocumentFile.fromTreeUri(context, uri)
            val operation = transferOperation
            val results = if (destination != null) transferItems.map { source ->
                val copied = copyDocument(context, source, destination)
                if (copied && operation == "move") source.delete() else copied
            } else emptyList()
            selectedUris = emptySet()
            refresh()
            message = if (results.isNotEmpty() && results.all { it }) {
                if (operation == "move") "Перемещение завершено" else "Копирование завершено"
            } else "Не все элементы удалось перенести"
        }
        transferOperation = null
        transferItems = emptyList()
    }

    LaunchedEffect(currentDir) { refresh() }
    LaunchedEffect(rootDir, scanVersion) {
        val root = rootDir
        libraryFiles = if (root == null) emptyList() else withContext(Dispatchers.IO) { scanAllFiles(root) }
    }
    LaunchedEffect(rootDir, scanVersion) {
        val selectedRoot = rootDir
        if (selectedRoot != null) {
            scanningStorage = true
            storageStats = withContext(Dispatchers.IO) { scanStorage(selectedRoot) }
            scanningStorage = false
        } else { scanningStorage = false; storageStats = null }
    }

    LaunchedEffect(message) {
        message?.let { snackbarHostState.showSnackbar(it); message = null }
    }

    val appColors = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        isDark -> darkColorScheme(primary = accent, secondary = accent.copy(alpha = .82f), surface = Color(0xFF101114), background = Color(0xFF090A0C))
        else -> lightColorScheme(primary = accent, secondary = accent.copy(alpha = .82f), surface = Color(0xFFF6F6F8), background = Color(0xFFF1F1F4))
    }
    MaterialTheme(colorScheme = appColors) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = if (glassEnabled) glassAlpha / 100f else 1f), tonalElevation = 8.dp, shadowElevation = 12.dp) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val destinations = listOf(
                            Triple("Главная", Icons.Default.Home, 0), Triple("Файлы", Icons.Default.Folder, 1),
                            Triple("Фото", Icons.Default.Image, 2), Triple("Видео", Icons.Default.VideoLibrary, 3),
                            Triple("Музыка", Icons.Default.MusicNote, 4), Triple("Загрузки", Icons.Default.Download, 5),
                            Triple("Корзина", Icons.Default.DeleteOutline, 6), Triple("Анализ", Icons.Default.PieChart, 7),
                            Triple("Настройки", Icons.Default.Settings, 8)
                        )
                        destinations.forEach { (label, icon, index) ->
                            val active = selectedTab == index
                            Surface(onClick = {
                                selectedTab = index
                                activeCategory = when (index) { 2 -> "Изображения"; 3 -> "Видео"; 4 -> "Музыка"; 5 -> "Загрузки"; 6 -> "Корзина"; else -> "Все" }
                                if (index == 6) {
                                    activeCategory = "Корзина"
                                    val root = rootDir
                                    if (root == null) treePicker.launch(null)
                                    else {
                                        val trash = root.findFile(".NEO_TRASH") ?: root.createDirectory(".NEO_TRASH")
                                        currentDir = trash
                                    }
                                } else if (index in 1..5) {
                                    activeCategory = when (index) { 2 -> "Изображения"; 3 -> "Видео"; 4 -> "Музыка"; 5 -> "Загрузки"; else -> "Все" }
                                    if (currentDir?.name == ".NEO_TRASH") currentDir = rootDir
                                    if (rootDir == null) treePicker.launch(null)
                                } else if (index == 0 && currentDir?.name == ".NEO_TRASH") currentDir = rootDir
                            }, shape = RoundedCornerShape(18.dp), color = if (active) accent.copy(alpha = .16f) else Color.Transparent,
                                border = if (active) androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .45f)) else null) {
                                Row(Modifier.padding(horizontal = if (bottomCompact) 8.dp else 12.dp, vertical = if (bottomCompact) 5.dp else 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(icon, null, tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                    if (showBottomLabels) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(label, color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (selectedTab in 1..5 && currentDir != null) {
                    FloatingActionButton(onClick = { showCreate = true }, containerColor = NeoRed, contentColor = Color.White) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "Создать папку")
                    }
                }
            }
        ) { padding ->
            AnimatedContent(targetState = selectedTab, transitionSpec = {
                if (animateTabs) {
                    val duration = 420 - animationSpeed * 65
                    (fadeIn(androidx.compose.animation.core.tween(duration)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(duration)) { it / 12 })
                        .togetherWith(fadeOut(androidx.compose.animation.core.tween(duration)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(duration)) { -it / 12 })
                } else androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            }, label = "neo-tabs") { tab ->
            when (tab) {
                0 -> HomeScreen(
                    modifier = Modifier.padding(padding),
                    hasFolder = rootDir != null,
                    fileCount = libraryFiles.size,
                    recentFiles = recentOrder.mapNotNull { uri -> libraryFiles.firstOrNull { it.uri.toString() == uri } }.take(6),
                    favoriteFiles = libraryFiles.filter { it.uri.toString() in favoriteUris }.take(6),
                    onOpenFile = { file ->
                        runCatching {
                            val mime = file.type ?: "*/*"
                            context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(file.uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                            val ordered = (listOf(file.uri.toString()) + recentOrder.filterNot { it == file.uri.toString() }).take(40)
                            recentOrder = ordered
                            val updated = ordered.toSet()
                            recentUris = updated; preferences.edit().putStringSet("recent", updated).putString("recent_order", ordered.joinToString("\n")).apply()
                        }.onFailure { message = "Не удалось открыть файл" }
                    },
                    onBrowse = { selectedTab = 1; if (rootDir == null) treePicker.launch(null) },
                    onCategory = { category -> activeCategory = category; selectedTab = 1; if (rootDir == null) treePicker.launch(null) }
                )
                in 2..5 -> LibraryScreen(
                    modifier = Modifier.padding(padding),
                    title = when (tab) { 2 -> "Изображения"; 3 -> "Видео"; 4 -> "Музыка"; else -> "Загрузки" },
                    files = libraryFiles.filter { file ->
                        if (tab == 2) file.type.orEmpty().startsWith("image/")
                        else if (tab == 3) file.type.orEmpty().startsWith("video/")
                        else if (tab == 4) file.type.orEmpty().startsWith("audio/")
                        else isDownloadFile(file)
                    }.filter { showHidden || !it.name.orEmpty().startsWith(".") }.filter { it.name.orEmpty().contains(query, true) },
                    query = query,
                    onQuery = { query = it },
                    grid = grid,
                    onGrid = { grid = !grid },
                    onOpen = { file ->
                        runCatching {
                            val mime = file.type ?: "*/*"
                            context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(file.uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                            val ordered = (listOf(file.uri.toString()) + recentOrder.filterNot { it == file.uri.toString() }).take(40)
                            recentOrder = ordered
                            val updated = ordered.toSet()
                            recentUris = updated; preferences.edit().putStringSet("recent", updated).putString("recent_order", ordered.joinToString("\n")).apply()
                        }.onFailure { message = "Не удалось открыть файл" }
                    }
                )
                1, 6 -> FilesScreen(
                    modifier = Modifier.padding(padding),
                    entries = entries.filter { (selectedTab == 6 || showHidden || !it.name.orEmpty().startsWith(".")) && it.name.orEmpty().contains(query, true) && when (activeCategory) { "Избранное" -> it.uri.toString() in favoriteUris; "Недавние" -> it.uri.toString() in recentUris; "Корзина" -> selectedTab == 6; else -> matchesCategory(it, activeCategory) } }.let { list -> when (sortMode) { "Размер" -> list.sortedBy { it.length() }; "Сначала файлы" -> list.sortedBy { it.isDirectory }; "Сначала папки" -> list.sortedBy { !it.isDirectory }; else -> list.sortedBy { it.name.orEmpty().lowercase(Locale.getDefault()) } } },
                    query = query,
                    onQuery = { query = it },
                    category = activeCategory,
                    onCategory = { activeCategory = it },
                    favoriteUris = favoriteUris,
                    onToggleFavorite = { file ->
                        val key = file.uri.toString()
                        val updated = if (key in favoriteUris) favoriteUris - key else favoriteUris + key
                        favoriteUris = updated
                        preferences.edit().putStringSet("favorites", updated).apply()
                    },
                    grid = grid,
                    onGrid = { grid = !grid },
                    selectedUris = selectedUris,
                    onToggleSelect = { file -> selectedUris = if (file.uri.toString() in selectedUris) selectedUris - file.uri.toString() else selectedUris + file.uri.toString() },
                    onClearSelection = { selectedUris = emptySet() },
                    onTransferSelected = { operation -> transferItems = entries.filter { it.uri.toString() in selectedUris }; transferOperation = operation; destinationPicker.launch(null) },
                    onArchiveSelected = { selected ->
                        val chosen = entries.filter { it.uri.toString() in selected }
                        val created = currentDir?.createFile("application/zip", "NEO-Archive-${System.currentTimeMillis()}.zip")
                        val ok = created != null && runCatching { zipDocuments(context, chosen, created); true }.getOrDefault(false)
                        refresh(); selectedUris = emptySet(); message = if (ok) "ZIP-архив создан" else "Не удалось создать архив"
                    },
                    onDeleteSelected = { selected ->
                        if (confirmDelete) pendingDeleteUris = selected
                        else {
                            val chosen = selected.mapNotNull { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                            val ok = if (selectedTab == 6) chosen.all { it.delete() } else chosen.all { moveToNeoTrash(context, rootDir, it, preferences) }
                            selectedUris = emptySet(); refresh(); message = if (ok) { if (selectedTab == 6) "Удалено из корзины навсегда" else "Перемещено в корзину" } else "Не все элементы удалось обработать"
                        }
                    },
                    isTrash = selectedTab == 6,
                    onRestoreSelected = { selected ->
                        val chosen = selected.mapNotNull { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                        val ok = chosen.all { restoreFromNeoTrash(context, rootDir, it, preferences) }
                        selectedUris = emptySet(); refresh(); message = if (ok) "Файлы восстановлены в корень выбранной папки" else "Не все файлы удалось восстановить"
                    },
                    onRename = { file -> renameTarget = file; renameText = file.name.orEmpty() },
                    onDetails = { file -> detailsText = "Имя: ${file.name ?: "—"}\nТип: ${if (file.isDirectory) "Папка" else "Файл"}\nРазмер: ${formatSize(file.length())}\nИзменён: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified()))}" },
                    showHidden = showHidden,
                    onShowHidden = { showHidden = it },
                    sortMode = sortMode,
                    onSort = { sortMode = it },
                    iconSize = iconSize, monochromeIcons = monochromeIcons,
                    hasFolder = currentDir != null,
                    onChoose = { treePicker.launch(null) },
                    onOpen = { file ->
                        if (file.isDirectory) { selectedUris = emptySet(); currentDir = file }
                        else runCatching {
                            val updatedRecent = (listOf(file.uri.toString()) + recentUris.filterNot { it == file.uri.toString() }).take(40).toSet()
                            recentUris = updatedRecent
                            preferences.edit().putStringSet("recent", updatedRecent).apply()
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(file.uri, "*/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(intent)
                        }.onFailure { message = "Не удалось открыть файл" }
                    },
                    onShare = { file ->
                        runCatching {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "*/*"; putExtra(Intent.EXTRA_STREAM, file.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Поделиться файлом"))
                        }.onFailure { message = "Не удалось поделиться файлом" }
                    },
                    onDelete = { file ->
                        if (confirmDelete) pendingDeleteFile = file
                        else {
                            val ok = if (selectedTab == 6) file.delete() else moveToNeoTrash(context, rootDir, file, preferences)
                            if (ok) { refresh(); message = if (selectedTab == 6) "Удалено навсегда" else "Перемещено в корзину" } else message = "Не удалось удалить"
                        }
                    },
                    onBack = {
                        selectedUris = emptySet()
                        if (selectedTab == 6) {
                            selectedTab = 1
                            activeCategory = "Все"
                            currentDir = rootDir
                        } else {
                            val parent = currentDir?.parentFile
                            currentDir = if (parent != null) parent else rootDir
                        }
                    }
                )
                8 -> SettingsScreen(
                    modifier = Modifier.padding(padding),
                    dark = dark,
                    systemTheme = systemTheme,
                    allFilesAccess = allFilesAccess,
                    onRequestAllFilesAccess = { requestAllFilesAccess() },
                    onDark = { dark = it; systemTheme = false },
                    onSystem = { systemTheme = it },
                    accentIndex = accentIndex,
                    onAccent = { index -> accentIndex = index; preferences.edit().putInt("accent", index).apply() },
                    grid = grid, onGrid = { grid = it },
                    iconSize = iconSize, onIconSize = { iconSize = it; preferences.edit().putInt("icon_size", it).apply() },
                    monochromeIcons = monochromeIcons, onMonochromeIcons = { monochromeIcons = it; preferences.edit().putBoolean("monochrome_icons", it).apply() },
                    confirmDelete = confirmDelete, onConfirmDelete = { confirmDelete = it; preferences.edit().putBoolean("confirm_delete", it).apply() },
                    showBottomLabels = showBottomLabels, onBottomLabels = { showBottomLabels = it; preferences.edit().putBoolean("bottom_labels", it).apply() },
                    bottomCompact = bottomCompact, onBottomCompact = { bottomCompact = it; preferences.edit().putBoolean("bottom_compact", it).apply() },
                    animateTabs = animateTabs, onAnimateTabs = { animateTabs = it; preferences.edit().putBoolean("animate_tabs", it).apply() },
                    animationSpeed = animationSpeed, onAnimationSpeed = { animationSpeed = it; preferences.edit().putInt("animation_speed", it).apply() },
                    glassAlpha = glassAlpha, onGlassAlpha = { glassAlpha = it; preferences.edit().putInt("glass_alpha", it).apply() },
                    glassEnabled = glassEnabled, onGlassEnabled = { glassEnabled = it; preferences.edit().putBoolean("glass_enabled", it).apply() },
                    dynamicColor = dynamicColor, onDynamicColor = { dynamicColor = it; preferences.edit().putBoolean("dynamic_color", it).apply() },
                    showHidden = showHidden, onShowHidden = { showHidden = it },
                    sortMode = sortMode, onSort = { sortMode = it },
                    onPinConfigured = { appUnlocked = true }
                )
                else -> StorageScreen(
                    modifier = Modifier.padding(padding),
                    stats = storageStats,
                    scanning = scanningStorage,
                    hasFolder = rootDir != null,
                    onRefresh = { scanVersion++ },
                    onChooseFolder = { treePicker.launch(null) }
                )
            }
            }
        }

        if (renameTarget != null) {
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text("Переименовать") },
                text = {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        label = { Text("Новое имя") }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val target = renameTarget
                        val newName = renameText.trim()
                        val ok = newName.isNotEmpty() && target?.renameTo(newName) == true
                        renameTarget = null
                        refresh()
                        message = if (ok) "Переименовано" else "Не удалось переименовать"
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Отмена") } }
            )
        }
        detailsText?.let { detail ->
            AlertDialog(
                onDismissRequest = { detailsText = null },
                title = { Text("Сведения") },
                text = { Text(detail) },
                confirmButton = { TextButton(onClick = { detailsText = null }) { Text("Закрыть") } }
            )
        }

        if (pendingDeleteUris != null || pendingDeleteFile != null) {
            AlertDialog(
                onDismissRequest = { pendingDeleteUris = null; pendingDeleteFile = null },
                title = { Text(if (selectedTab == 6) "Удалить навсегда?" else "Переместить в корзину?") },
                text = { Text(if (selectedTab == 6) "Эти элементы будут удалены без возможности восстановления." else "Элементы можно будет восстановить из корзины.") },
                confirmButton = {
                    TextButton(onClick = {
                        val batch = pendingDeleteUris
                        val single = pendingDeleteFile
                        val ok = if (batch != null) {
                            val chosen = batch.mapNotNull { uri -> entries.firstOrNull { it.uri.toString() == uri } }
                            if (selectedTab == 6) chosen.all { it.delete() } else chosen.all { moveToNeoTrash(context, rootDir, it, preferences) }
                        } else if (single != null) {
                            if (selectedTab == 6) single.delete() else moveToNeoTrash(context, rootDir, single, preferences)
                        } else false
                        pendingDeleteUris = null; pendingDeleteFile = null; selectedUris = emptySet(); refresh()
                        message = if (ok) { if (selectedTab == 6) "Удалено навсегда" else "Перемещено в корзину" } else "Не удалось обработать все элементы"
                    }) { Text("Продолжить") }
                },
                dismissButton = { TextButton(onClick = { pendingDeleteUris = null; pendingDeleteFile = null }) { Text("Отмена") } }
            )
        }

        if (!appUnlocked) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("NEO FILES заблокирован") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Введите PIN-код приложения.")
                        OutlinedTextField(value = unlockPin, onValueChange = { unlockPin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN-код") }, singleLine = true)
                        unlockError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val salt = preferences.getString("pin_salt", "").orEmpty()
                        val expected = preferences.getString("pin_hash", "").orEmpty()
                        val actual = java.security.MessageDigest.getInstance("SHA-256").digest((salt + unlockPin).toByteArray()).joinToString("") { "%02x".format(it) }
                        if (expected.isNotEmpty() && actual == expected) { appUnlocked = true; unlockPin = ""; unlockError = null }
                        else { unlockPin = ""; unlockError = "Неверный PIN-код" }
                    }) { Text("Разблокировать") }
                }
            )
        }

        if (showCreate) {
            AlertDialog(
                onDismissRequest = { showCreate = false },
                title = { Text("Новая папка") },
                text = { OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it }, label = { Text("Название") }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = {
                        val name = newFolderName.trim()
                        val dir = currentDir
                        if (name.isNotEmpty() && dir?.createDirectory(name) != null) { refresh(); message = "Папка создана" }
                        else message = "Не удалось создать папку"
                        newFolderName = ""; showCreate = false
                    }) { Text("Создать") }
                },
                dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Отмена") } }
            )
        }
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier, hasFolder: Boolean, fileCount: Int,
    recentFiles: List<DocumentFile>, favoriteFiles: List<DocumentFile>,
    onOpenFile: (DocumentFile) -> Unit, onBrowse: () -> Unit, onCategory: (String) -> Unit
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NEO FILES", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("Твои файлы. Твой порядок.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(shape = CircleShape, color = NeoRed.copy(alpha = .12f)) {
                Icon(Icons.Default.FolderOpen, null, tint = NeoRed, modifier = Modifier.padding(14.dp).size(28.dp))
            }
        }
        Card(modifier = Modifier.animateContentSize(), shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .76f)), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .18f))) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Хранилище", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (hasFolder) "Папка подключена • $fileCount элементов" else "Выбери папку, чтобы начать работу", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onBrowse, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp))
                    Text(if (hasFolder) "Открыть файлы" else "Выбрать папку")
                }
            }
        }
        Text("Быстрый доступ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        listOf("Изображения" to Icons.Default.Image, "Видео" to Icons.Default.VideoLibrary, "Музыка" to Icons.Default.MusicNote, "Документы" to Icons.Default.Description, "Избранное" to Icons.Default.Star, "Недавние" to Icons.Default.History).forEach { (name, icon) ->
            Card(modifier = Modifier.animateContentSize(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .72f)), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .14f))) {
                Row(Modifier.fillMaxWidth().clickable { onCategory(name) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = NeoRed); Spacer(Modifier.width(14.dp)); Text(name, fontWeight = FontWeight.Medium)
                }
            }
        }
        Text("Недавние файлы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (recentFiles.isEmpty()) Text("Недавно открытые файлы появятся здесь", color = MaterialTheme.colorScheme.onSurfaceVariant)
        recentFiles.forEach { file -> LibraryFileRow(file, onOpenFile) }
        Text("Избранное", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (favoriteFiles.isEmpty()) Text("Добавляй файлы в избранное через меню файла", color = MaterialTheme.colorScheme.onSurfaceVariant)
        favoriteFiles.forEach { file -> LibraryFileRow(file, onOpenFile) }
    }
}

@Composable
private fun LibraryScreen(
    modifier: Modifier, title: String, files: List<DocumentFile>, query: String,
    onQuery: (String) -> Unit, grid: Boolean, onGrid: () -> Unit,
    onOpen: (DocumentFile) -> Unit
) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onGrid) { Icon(if (grid) Icons.Default.ViewList else Icons.Default.GridView, "Изменить вид") }
        }
        OutlinedTextField(value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
        Text("${files.size} файлов", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        if (files.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Файлы не найдены. Проверь выбранную папку и доступ к хранилищу.")
        } else if (grid) {
            LazyVerticalGrid(columns = GridCells.Adaptive(140.dp), contentPadding = PaddingValues(bottom = 90.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                gridItems(files, key = { it.uri.toString() }) { file ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(file) }, shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            FileThumbnail(file, 112.dp, 96.dp)
                            Text(file.name ?: "Без названия", maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            Text(formatSize(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(files, key = { it.uri.toString() }) { file -> LibraryFileRow(file, onOpen) }
            }
        }
    }
}

@Composable
private fun FileThumbnail(file: DocumentFile, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val mime = file.type.orEmpty()
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, file.uri) {
        value = if (Build.VERSION.SDK_INT >= 29 && (mime.startsWith("image/") || mime.startsWith("video/"))) {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.loadThumbnail(
                        file.uri,
                        android.util.Size(360, 360),
                        android.os.CancellationSignal()
                    )
                }.getOrNull()
            }
        } else null
    }
    if (bitmap != null) {
        androidx.compose.foundation.Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = file.name,
            modifier = Modifier.size(width, height),
            contentScale = ContentScale.Crop
        )
    } else {
        Icon(
            libraryIcon(file),
            contentDescription = null,
            modifier = Modifier.size(minOf(width, height)),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun LibraryFileRow(file: DocumentFile, onOpen: (DocumentFile) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen(file) }.padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        FileThumbnail(file, 48.dp, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name ?: "Без названия", maxLines = 1, fontWeight = FontWeight.Medium)
            Text("${formatSize(file.length())} • ${java.text.DateFormat.getDateInstance().format(java.util.Date(file.lastModified()))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun libraryIcon(file: DocumentFile): androidx.compose.ui.graphics.vector.ImageVector {
    val mime = file.type.orEmpty()
    return when {
        mime.startsWith("image/") -> Icons.Default.Image
        mime.startsWith("video/") -> Icons.Default.VideoFile
        mime.startsWith("audio/") -> Icons.Default.AudioFile
        else -> Icons.Default.InsertDriveFile
    }
}

private fun scanAllFiles(root: DocumentFile): List<DocumentFile> {
    val found = mutableListOf<DocumentFile>()
    val queue = ArrayDeque<DocumentFile>()
    queue.add(root)
    var visited = 0
    while (queue.isNotEmpty() && visited < 10000) {
        val dir = queue.removeFirst()
        dir.listFiles().forEach { file ->
            if (visited++ >= 10000) return@forEach
            if (file.isDirectory) {
                if (file.name != ".NEO_TRASH") queue.add(file)
            } else if (file.name != null) found.add(file)
        }
    }
    return found
}

private fun isDownloadFile(file: DocumentFile): Boolean {
    var current: DocumentFile? = file.parentFile
    repeat(20) {
        val name = current?.name ?: return false
        if (name.equals("Download", true) || name.equals("Downloads", true)) return true
        current = current?.parentFile
    }
    return file.name.orEmpty().contains("download", true)
}

@Composable
private fun FilesScreen(
    modifier: Modifier,
    entries: List<DocumentFile>,
    query: String,
    onQuery: (String) -> Unit,
    category: String,
    onCategory: (String) -> Unit,
    favoriteUris: Set<String>,
    onToggleFavorite: (DocumentFile) -> Unit,
    grid: Boolean, iconSize: Int, monochromeIcons: Boolean,
    onGrid: () -> Unit,
    hasFolder: Boolean,
    onChoose: () -> Unit,
    selectedUris: Set<String>,
    onToggleSelect: (DocumentFile) -> Unit,
    onClearSelection: () -> Unit,
    onTransferSelected: (String) -> Unit,
    onArchiveSelected: (Set<String>) -> Unit,
    onDeleteSelected: (Set<String>) -> Unit,
    isTrash: Boolean, onRestoreSelected: (Set<String>) -> Unit,
    onRename: (DocumentFile) -> Unit,
    onDetails: (DocumentFile) -> Unit,
    showHidden: Boolean,
    onShowHidden: (Boolean) -> Unit,
    sortMode: String,
    onSort: (String) -> Unit,
    onOpen: (DocumentFile) -> Unit,
    onShare: (DocumentFile) -> Unit,
    onDelete: (DocumentFile) -> Unit,
    onBack: () -> Unit
) {
    var showSort by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(when(category) { "Изображения" -> "Изображения"; "Видео" -> "Видео"; "Музыка" -> "Музыка"; "Загрузки" -> "Загрузки"; "Корзина" -> "Корзина"; else -> "Файлы" }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (selectedUris.isNotEmpty()) {
                Text("${selectedUris.size}", color = NeoRed)
                IconButton(onClick = { onTransferSelected("copy") }) { Icon(Icons.Default.ContentCopy, "Копировать выбранное") }
                IconButton(onClick = { onTransferSelected("move") }) { Icon(Icons.Default.DriveFileMove, "Переместить выбранное") }
                IconButton(onClick = { onArchiveSelected(selectedUris) }) { Icon(Icons.Default.FolderZip, "Создать ZIP") }
                if (isTrash) IconButton(onClick = { onRestoreSelected(selectedUris) }) { Icon(Icons.Default.Restore, "Восстановить выбранное") }
                IconButton(onClick = { onDeleteSelected(selectedUris) }) { Icon(Icons.Default.Delete, "Удалить выбранное") }
                IconButton(onClick = onClearSelection) { Icon(Icons.Default.Close, "Снять выбор") }
            }
            IconButton(onClick = onBack, enabled = hasFolder) { Icon(Icons.Default.ArrowUpward, "Назад") }
            Box {
                IconButton(onClick = { showSort = true }) { Icon(Icons.Default.Sort, "Сортировка") }
                DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                    listOf("Имя", "Размер", "Сначала файлы", "Сначала папки").forEach { mode ->
                        DropdownMenuItem(text = { Text(mode) }, onClick = { onSort(mode); showSort = false })
                    }
                }
            }
            IconButton(onClick = { onShowHidden(!showHidden) }) {
                Icon(if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Скрытые файлы")
            }
            IconButton(onClick = onGrid) { Icon(if (grid) Icons.Default.ViewList else Icons.Default.GridView, "Вид") }
        }
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск файлов") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Все", "Изображения", "Видео", "Музыка", "Документы", "Папки", "Избранное", "Недавние").forEach { item ->
                FilterChip(selected = category == item, onClick = { onCategory(item) }, label = { Text(item) })
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!hasFolder) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(52.dp), tint = NeoRed)
                    Text("Сначала выбери папку", modifier = Modifier.padding(12.dp))
                    Button(onClick = onChoose) { Text("Выбрать папку") }
                }
            }
        } else if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (query.isBlank()) "Папка пуста" else "Ничего не найдено")
            }
        } else if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                gridItems(entries, key = { it.uri.toString() }) { file ->
                    FileGridItem(
                        file = file, selected = file.uri.toString() in selectedUris, iconSize = iconSize, monochromeIcons = monochromeIcons,
                        onToggleSelect = { onToggleSelect(file) }, onOpen = { onOpen(file) },
                        favorite = file.uri.toString() in favoriteUris,
                        onToggleFavorite = { onToggleFavorite(file) },
                        onShare = { onShare(file) }, onDelete = { onDelete(file) },
                        onRename = { onRename(file) }, onDetails = { onDetails(file) }
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 90.dp)) {
                items(entries, key = { it.uri.toString() }) { file ->
                    FileRow(
                        file = file, selected = file.uri.toString() in selectedUris, iconSize = iconSize, monochromeIcons = monochromeIcons,
                        onToggleSelect = { onToggleSelect(file) }, favorite = file.uri.toString() in favoriteUris,
                        onToggleFavorite = { onToggleFavorite(file) }, onOpen = { onOpen(file) },
                        onShare = { onShare(file) }, onDelete = { onDelete(file) },
                        onRename = { onRename(file) }, onDetails = { onDetails(file) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FileGridItem(
    file: DocumentFile, selected: Boolean, onToggleSelect: () -> Unit, iconSize: Int, monochromeIcons: Boolean,
    favorite: Boolean, onToggleFavorite: () -> Unit,
    onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit,
    onRename: () -> Unit, onDetails: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (file.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                    null, tint = if (monochromeIcons) MaterialTheme.colorScheme.onSurfaceVariant else NeoRed, modifier = Modifier.size(iconSize.dp)
                )
                Spacer(Modifier.weight(1f))
                Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Действия") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (favorite) "Убрать из избранного" else "В избранное") }, onClick = { menu = false; onToggleFavorite() })
                        DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text("Сведения") }, onClick = { menu = false; onDetails() })
                        DropdownMenuItem(text = { Text("Поделиться") }, onClick = { menu = false; onShare() })
                        DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Text(file.name ?: "Без названия", fontWeight = FontWeight.Medium, maxLines = 2, minLines = 2, modifier = Modifier.clickable(onClick = onOpen))
            Text(if (file.isDirectory) "Папка" else formatSize(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FileRow(
    file: DocumentFile, selected: Boolean, onToggleSelect: () -> Unit, iconSize: Int, monochromeIcons: Boolean,
    favorite: Boolean, onToggleFavorite: () -> Unit,
    onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit,
    onRename: () -> Unit, onDetails: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
            Icon(
                if (file.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                null, tint = if (monochromeIcons) MaterialTheme.colorScheme.onSurfaceVariant else if (file.isDirectory) NeoRed else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(iconSize.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 6.dp)) {
                Text(file.name ?: "Без названия", fontWeight = FontWeight.Medium, maxLines = 1)
                Text(if (file.isDirectory) "Папка" else formatSize(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Действия") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (favorite) "Убрать из избранного" else "В избранное") }, onClick = { menu = false; onToggleFavorite() }, leadingIcon = { Icon(Icons.Default.Star, null) })
                    DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                    DropdownMenuItem(text = { Text("Сведения") }, onClick = { menu = false; onDetails() }, leadingIcon = { Icon(Icons.Default.Info, null) })
                    DropdownMenuItem(text = { Text("Поделиться") }, onClick = { menu = false; onShare() }, leadingIcon = { Icon(Icons.Default.Share, null) })
                    DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; onDelete() }, leadingIcon = { Icon(Icons.Default.Delete, null) })
                }
            }
        }
    }
}

@Composable
private fun StorageScreen(
    modifier: Modifier,
    stats: StorageStats?,
    scanning: Boolean,
    hasFolder: Boolean,
    onRefresh: () -> Unit,
    onChooseFolder: () -> Unit
) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Анализ хранилища", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = hasFolder && !scanning) { Icon(Icons.Default.Refresh, "Пересканировать") }
        }
        if (!hasFolder) {
            Text("Сначала выбери папку для анализа.")
            Button(onClick = onChooseFolder) { Text("Выбрать папку") }
        } else if (scanning) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Сканирование папок и файлов…")
        } else if (stats != null) {
            Card {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Общий размер файлов", style = MaterialTheme.typography.titleMedium)
                    Text(formatSize(stats.bytes), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = NeoRed)
                    Text("${stats.files} файлов • ${stats.folders} папок", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("Крупнейшие файлы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (stats.largest.isEmpty()) Text("Файлы не найдены.")
            else stats.largest.forEachIndexed { index, item ->
                ListItem(
                    headlineContent = { Text(item.first, maxLines = 1) },
                    supportingContent = { Text(formatSize(item.second)) },
                    leadingContent = { Text("${index + 1}", color = NeoRed, fontWeight = FontWeight.Bold) }
                )
            }
            Text("Сканирование ограничено 10 000 элементов за один проход.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier, dark: Boolean, systemTheme: Boolean, allFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit, onDark: (Boolean) -> Unit, onSystem: (Boolean) -> Unit,
    accentIndex: Int, onAccent: (Int) -> Unit, grid: Boolean, onGrid: (Boolean) -> Unit,
    iconSize: Int, onIconSize: (Int) -> Unit,
    monochromeIcons: Boolean, onMonochromeIcons: (Boolean) -> Unit,
    confirmDelete: Boolean, onConfirmDelete: (Boolean) -> Unit,
    showBottomLabels: Boolean, onBottomLabels: (Boolean) -> Unit,
    bottomCompact: Boolean, onBottomCompact: (Boolean) -> Unit,
    animateTabs: Boolean, onAnimateTabs: (Boolean) -> Unit,
    animationSpeed: Int, onAnimationSpeed: (Int) -> Unit,
    glassAlpha: Int, onGlassAlpha: (Int) -> Unit,
    glassEnabled: Boolean, onGlassEnabled: (Boolean) -> Unit,
    dynamicColor: Boolean, onDynamicColor: (Boolean) -> Unit,
    showHidden: Boolean, onShowHidden: (Boolean) -> Unit, sortMode: String, onSort: (String) -> Unit,
    onPinConfigured: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("neo_files", android.content.Context.MODE_PRIVATE) }
    var compactRows by remember { mutableStateOf(prefs.getBoolean("compact_rows", false)) }
    var showExtensions by remember { mutableStateOf(prefs.getBoolean("show_extensions", true)) }
    var showFileSize by remember { mutableStateOf(prefs.getBoolean("show_file_size", true)) }
    var showModified by remember { mutableStateOf(prefs.getBoolean("show_modified", false)) }
    var showBreadcrumbs by remember { mutableStateOf(prefs.getBoolean("breadcrumbs", true)) }
    var showThumbnails by remember { mutableStateOf(prefs.getBoolean("thumbnails", true)) }
    var foldersFirst by remember { mutableStateOf(prefs.getBoolean("folders_first", true)) }
    var haptics by remember { mutableStateOf(prefs.getBoolean("haptics", true)) }
    var animateCards by remember { mutableStateOf(prefs.getBoolean("animate_cards", true)) }
    var blurEnabled by remember { mutableStateOf(prefs.getBoolean("blur_enabled", true)) }
    var dynamicContrast by remember { mutableStateOf(prefs.getBoolean("dynamic_contrast", true)) }
    var dotPattern by remember { mutableStateOf(prefs.getBoolean("dot_pattern", true)) }
    var storageBar by remember { mutableStateOf(prefs.getBoolean("storage_bar", true)) }
    var welcome by remember { mutableStateOf(prefs.getBoolean("welcome", true)) }
    var rememberFolder by remember { mutableStateOf(prefs.getBoolean("remember_folder", true)) }
    var autoRefresh by remember { mutableStateOf(prefs.getBoolean("auto_refresh", true)) }
    var keepRecent by remember { mutableStateOf(prefs.getBoolean("keep_recent", true)) }
    var scanHidden by remember { mutableStateOf(prefs.getBoolean("scan_hidden", false)) }
    var showEmptyFolders by remember { mutableStateOf(prefs.getBoolean("empty_folders", true)) }
    var showFileCount by remember { mutableStateOf(prefs.getBoolean("file_count", true)) }
    var quickActions by remember { mutableStateOf(prefs.getBoolean("quick_actions", true)) }
    var swipeActions by remember { mutableStateOf(prefs.getBoolean("swipe_actions", true)) }
    var longPressSelect by remember { mutableStateOf(prefs.getBoolean("long_press_select", true)) }
    var selectionCount by remember { mutableStateOf(prefs.getBoolean("selection_count", true)) }
    var naturalSort by remember { mutableStateOf(prefs.getBoolean("natural_sort", true)) }
    var lockEnabled by remember { mutableStateOf(prefs.getBoolean("app_lock", false)) }
    var lockDialog by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var pinAgain by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var pinVisible by remember { mutableStateOf(false) }
    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) runCatching {
            val json = org.json.JSONObject()
            prefs.all.forEach { (key, value) ->
                when (value) {
                    is Boolean -> json.put(key, org.json.JSONObject().put("type", "boolean").put("value", value))
                    is Int -> json.put(key, org.json.JSONObject().put("type", "int").put("value", value))
                    is Long -> json.put(key, org.json.JSONObject().put("type", "long").put("value", value))
                    is Float -> json.put(key, org.json.JSONObject().put("type", "float").put("value", value.toDouble()))
                    is String -> json.put(key, org.json.JSONObject().put("type", "string").put("value", value))
                    is Set<*> -> json.put(key, org.json.JSONObject().put("type", "strings").put("value", org.json.JSONArray(value.map { it.toString() })))
                }
            }
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toString(2).toByteArray(Charsets.UTF_8)) }
        }.onFailure { android.widget.Toast.makeText(context, "Ошибка резервного копирования", android.widget.Toast.LENGTH_SHORT).show() }
    }
    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) runCatching {
            val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { org.json.JSONObject(it.readText()) } ?: error("empty")
            val edit = prefs.edit()
            json.keys().forEach { key ->
                val item = json.optJSONObject(key) ?: return@forEach
                when (item.optString("type")) {
                    "boolean" -> edit.putBoolean(key, item.optBoolean("value"))
                    "int" -> edit.putInt(key, item.optInt("value"))
                    "long" -> edit.putLong(key, item.optLong("value"))
                    "float" -> edit.putFloat(key, item.optDouble("value").toFloat())
                    "string" -> edit.putString(key, item.optString("value"))
                    "strings" -> {
                        val array = item.optJSONArray("value") ?: org.json.JSONArray()
                        edit.putStringSet(key, (0 until array.length()).map { array.optString(it) }.toSet())
                    }
                }
            }
            edit.apply()
            android.widget.Toast.makeText(context, "Настройки восстановлены. Перезапусти приложение.", android.widget.Toast.LENGTH_LONG).show()
        }.onFailure { android.widget.Toast.makeText(context, "Не удалось восстановить настройки", android.widget.Toast.LENGTH_SHORT).show() }
    }
    fun saveBool(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    @Composable fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit, description: String? = null) {
        Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
    }
    @Composable fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = glassAlpha / 100f))) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), content = content)
            }
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Настройки NEO", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Section("Доступ и хранилище") {
            Text(if (allFilesAccess) "Полный доступ к общему хранилищу включён" else "Полный доступ к общему хранилищу не выдан", style = MaterialTheme.typography.bodyMedium)
            Text("Системные разделы и закрытые данные других приложений остаются недоступны.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRequestAllFilesAccess, modifier = Modifier.fillMaxWidth(), enabled = !allFilesAccess) { Text(if (allFilesAccess) "Доступ включён" else "Выдать разрешение") }
            Toggle("Запоминать последнюю папку", rememberFolder, { rememberFolder = it; saveBool("remember_folder", it) })
            Toggle("Автообновлять список", autoRefresh, { autoRefresh = it; saveBool("auto_refresh", it) })
            Toggle("Сканировать скрытые файлы", scanHidden, { scanHidden = it; saveBool("scan_hidden", it) })
            Toggle("Показывать пустые папки", showEmptyFolders, { showEmptyFolders = it; saveBool("empty_folders", it) })
        }
        Section("Тема и оформление") {
            Toggle("Системная тема", systemTheme, { onSystem(true) })
            Toggle("Тёмная тема", !systemTheme && dark, { onSystem(false); onDark(it) })
            Toggle("Dynamic Color Android", dynamicColor, onDynamicColor, "Палитра обоев на Android 12 и новее")
            Toggle("Стеклянные карточки", glassEnabled, onGlassEnabled)
            Toggle("Мягкие стеклянные поверхности", blurEnabled, { blurEnabled = it; saveBool("blur_enabled", it) }, "Полупрозрачность и тонкие контуры; настоящее размытие фона зависит от версии Android")
            Toggle("Динамический контраст", dynamicContrast, { dynamicContrast = it; saveBool("dynamic_contrast", it) })
            Toggle("Точечный декор Nothing", dotPattern, { dotPattern = it; saveBool("dot_pattern", it) })
            Toggle("Миниатюры файлов", showThumbnails, { showThumbnails = it; saveBool("thumbnails", it) })
            Text("Прозрачность: $glassAlpha%", style = MaterialTheme.typography.bodyMedium)
            Slider(value = glassAlpha.toFloat(), onValueChange = { onGlassAlpha(it.toInt()) }, valueRange = 20f..100f)
            Toggle("Монохромные иконки", monochromeIcons, onMonochromeIcons)
            Text("Размер иконок: $iconSize dp", style = MaterialTheme.typography.bodyMedium)
            Slider(value = iconSize.toFloat(), onValueChange = { onIconSize(it.toInt()) }, valueRange = 20f..48f)
            Text("Акцентный цвет", fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                NeoAccents.forEachIndexed { index, color ->
                    Surface(onClick = { onAccent(index) }, shape = CircleShape, color = color, modifier = Modifier.size(30.dp),
                        border = if (accentIndex == index) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null) {
                        if (accentIndex == index) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.padding(5.dp))
                    }
                }
            }
        }
        Section("Файлы и списки") {
            Toggle("Сетка вместо списка", grid, onGrid)
            Toggle("Показывать скрытые файлы", showHidden, onShowHidden)
            Toggle("Показывать расширения", showExtensions, { showExtensions = it; saveBool("show_extensions", it) })
            Toggle("Показывать размер", showFileSize, { showFileSize = it; saveBool("show_file_size", it) })
            Toggle("Показывать дату изменения", showModified, { showModified = it; saveBool("show_modified", it) })
            Toggle("Компактный список", compactRows, { compactRows = it; saveBool("compact_rows", it) })
            Toggle("Папки выше файлов", foldersFirst, { foldersFirst = it; saveBool("folders_first", it) })
            Toggle("Естественная сортировка", naturalSort, { naturalSort = it; saveBool("natural_sort", it) })
            Text("Сортировка", fontWeight = FontWeight.Medium)
            listOf("Имя", "Размер", "Сначала папки", "Сначала файлы").forEach { mode ->
                Row(Modifier.fillMaxWidth().clickable { onSort(mode) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(mode, Modifier.weight(1f)); RadioButton(selected = sortMode == mode, onClick = { onSort(mode) })
                }
            }
            Toggle("Показывать количество файлов", showFileCount, { showFileCount = it; saveBool("file_count", it) })
            Toggle("Счётчик выделения", selectionCount, { selectionCount = it; saveBool("selection_count", it) })
        }
        Section("Навигация, жесты и анимации") {
            Toggle("Подписи нижней панели", showBottomLabels, onBottomLabels)
            Toggle("Компактная нижняя панель", bottomCompact, onBottomCompact)
            Toggle("Анимация вкладок", animateTabs, onAnimateTabs)
            Toggle("Анимация карточек", animateCards, { animateCards = it; saveBool("animate_cards", it) })
            Toggle("Жесты для быстрых действий", swipeActions, { swipeActions = it; saveBool("swipe_actions", it) })
            Toggle("Выделение долгим нажатием", longPressSelect, { longPressSelect = it; saveBool("long_press_select", it) })
            Toggle("Тактильный отклик", haptics, { haptics = it; saveBool("haptics", it) })
            Toggle("Быстрые действия", quickActions, { quickActions = it; saveBool("quick_actions", it) })
            Toggle("Показывать приветственный экран", welcome, { welcome = it; saveBool("welcome", it) })
            Toggle("Индикатор заполнения памяти", storageBar, { storageBar = it; saveBool("storage_bar", it) })
            Text("Скорость анимаций: $animationSpeed / 5", style = MaterialTheme.typography.bodyMedium)
            Slider(value = animationSpeed.toFloat(), onValueChange = { onAnimationSpeed(it.toInt()) }, valueRange = 1f..5f, steps = 3)
        }
        Section("Безопасность") {
            Toggle("Подтверждать удаление", confirmDelete, onConfirmDelete)
            Toggle("Блокировка приложения PIN-кодом", lockEnabled, { enable ->
                if (enable && !prefs.contains("pin_hash")) { lockDialog = true } else { lockEnabled = enable; saveBool("app_lock", enable) }
            }, "PIN хранится в виде SHA-256 хеша на устройстве")
            if (prefs.contains("pin_hash")) {
                TextButton(onClick = { lockDialog = true; pin = ""; pinAgain = ""; pinVisible = false }) { Text("Изменить PIN-код") }
            }
            Toggle("Хранить историю недавних файлов", keepRecent, { keepRecent = it; saveBool("keep_recent", it) })
        }
        Section("Резервная копия") {
            Text("Экспортирует параметры приложения и списки избранного/недавнего. Файлы пользователя не копируются.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { backupLauncher.launch("neo-files-settings-backup.json") }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Backup, null); Spacer(Modifier.width(8.dp)); Text("Создать резервную копию") }
            OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Restore, null); Spacer(Modifier.width(8.dp)); Text("Восстановить настройки") }
        }
        Section("О приложении") { Text("NEO FILES • 1.0.0"); Text("Настройки сохраняются на этом устройстве.") }
    }
    if (lockDialog) {
        AlertDialog(
            onDismissRequest = { lockDialog = false; pin = ""; pinAgain = "" },
            title = { Text(if (prefs.contains("pin_hash")) "Изменить PIN" else "Создать PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) }, label = { Text("Новый PIN (4–8 цифр)") }, singleLine = true)
                    OutlinedTextField(value = pinAgain, onValueChange = { pinAgain = it.filter(Char::isDigit).take(8) }, label = { Text("Повтори PIN") }, singleLine = true)
                    pinError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pin.length !in 4..8) pinError = "PIN должен содержать 4–8 цифр"
                    else if (pin != pinAgain) pinError = "PIN-коды не совпадают"
                    else {
                        val salt = java.util.UUID.randomUUID().toString()
                        val digest = java.security.MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }
                        prefs.edit().putString("pin_salt", salt).putString("pin_hash", digest).putBoolean("app_lock", true).apply()
                        lockEnabled = true; lockDialog = false; pin = ""; pinAgain = ""; pinError = null; onPinConfigured()
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { lockDialog = false; pin = ""; pinAgain = "" }) { Text("Отмена") } }
        )
    }
}

private data class StorageStats(
    val files: Int,
    val folders: Int,
    val bytes: Long,
    val largest: List<Pair<String, Long>>
)

private fun scanStorage(root: DocumentFile): StorageStats {
    var files = 0
    var folders = 0
    var bytes = 0L
    var visited = 0
    val largest = mutableListOf<Pair<String, Long>>()
    fun visit(directory: DocumentFile) {
        if (visited >= 10_000) return
        directory.listFiles().forEach { item ->
            if (visited >= 10_000) return@forEach
            visited++
            if (item.isDirectory) {
                folders++
                visit(item)
            } else {
                files++
                val size = item.length()
                bytes += size
                largest.add((item.name ?: "Без названия") to size)
            }
        }
    }
    visit(root)
    return StorageStats(files, folders, bytes, largest.sortedByDescending { it.second }.take(10))
}

private fun moveToNeoTrash(
    context: android.content.Context,
    root: DocumentFile?,
    source: DocumentFile,
    preferences: android.content.SharedPreferences
): Boolean {
    if (root == null) return false
    val trash = root.findFile(".NEO_TRASH") ?: root.createDirectory(".NEO_TRASH") ?: return false
    val originalName = source.name ?: "file"
    val safeName = "${System.currentTimeMillis()}_${originalName}"
    val copied = runCatching {
        if (source.isDirectory) {
            val destination = trash.createDirectory(safeName) ?: return false
            source.listFiles().all { child -> copyDocument(context, child, destination) }
        } else {
            val destination = trash.createFile(source.type ?: "application/octet-stream", safeName) ?: return false
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                context.contentResolver.openOutputStream(destination.uri)?.use { output -> input.copyTo(output) } ?: return false
            } ?: return false
            true
        }
    }.getOrDefault(false)
    if (!copied) return false
    val removed = source.delete()
    if (removed) {
        preferences.edit().putString("trash_name_${safeName}", originalName).apply()
        return true
    }
    trash.findFile(safeName)?.delete()
    return false
}

private fun restoreFromNeoTrash(
    context: android.content.Context,
    root: DocumentFile?,
    source: DocumentFile,
    preferences: android.content.SharedPreferences
): Boolean {
    if (root == null) return false
    val storedName = preferences.getString("trash_name_${source.name}", null)
    val fallbackName = source.name.orEmpty().substringAfter("_", source.name.orEmpty()).ifBlank { "restored-file" }
    val wanted = storedName ?: fallbackName
    val dot = wanted.lastIndexOf('.')
    val base = if (dot > 0) wanted.substring(0, dot) else wanted
    val ext = if (dot > 0) wanted.substring(dot) else ""
    var targetName = wanted
    var suffix = 1
    while (root.findFile(targetName) != null && suffix < 1000) {
        targetName = "$base (restored $suffix)$ext"
        suffix++
    }
    val copied = runCatching {
        if (source.isDirectory) {
            val destination = root.createDirectory(targetName) ?: return false
            source.listFiles().all { child -> copyDocument(context, child, destination) }
        } else {
            val destination = root.createFile(source.type ?: "application/octet-stream", targetName) ?: return false
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                context.contentResolver.openOutputStream(destination.uri)?.use { output -> input.copyTo(output) } ?: return false
            } ?: return false
            true
        }
    }.getOrDefault(false)
    if (!copied) return false
    if (!source.delete()) return false
    preferences.edit().remove("trash_name_${source.name}").apply()
    return true
}

private fun matchesCategory(file: DocumentFile, category: String): Boolean {
    val mime = file.type.orEmpty().lowercase(Locale.ROOT)
    return when (category) {
        "Изображения" -> mime.startsWith("image/")
        "Загрузки" -> file.uri.toString().contains("/Download", true) || file.name.orEmpty().contains("download", true)
        "Корзина" -> false
        "Видео" -> mime.startsWith("video/")
        "Музыка" -> mime.startsWith("audio/")
        "Документы" -> mime.contains("pdf") || mime.startsWith("text/") ||
            mime.contains("word") || mime.contains("document") || mime.contains("spreadsheet") ||
            mime.contains("presentation") || mime.contains("epub")
        "Папки" -> file.isDirectory
        else -> true
    }
}

private fun isSameOrDescendant(destination: DocumentFile, source: DocumentFile): Boolean {
    var current: DocumentFile? = destination
    repeat(512) {
        if (current?.uri == source.uri) return true
        current = current?.parentFile ?: return false
    }
    return false
}

private fun copyDocument(context: android.content.Context, source: DocumentFile, destination: DocumentFile): Boolean {
    if (source.isDirectory && isSameOrDescendant(destination, source)) return false
    return runCatching {
        if (source.isDirectory) {
            val newDirectory = destination.createDirectory(source.name ?: "Folder") ?: return false
            source.listFiles().all { child -> copyDocument(context, child, newDirectory) }
        } else {
            val output = destination.createFile(source.type ?: "application/octet-stream", source.name ?: "file") ?: return false
            val inputStream = context.contentResolver.openInputStream(source.uri) ?: return false
            val outputStream = context.contentResolver.openOutputStream(output.uri) ?: return false
            inputStream.use { input -> outputStream.use { outputFile -> input.copyTo(outputFile) } }
            true
        }
    }.getOrDefault(false)
}

private fun zipDocuments(context: android.content.Context, files: List<DocumentFile>, archive: DocumentFile) {
    val output = context.contentResolver.openOutputStream(archive.uri) ?: error("Cannot open archive output")
    ZipOutputStream(output).use { zip ->
        fun add(file: DocumentFile, path: String) {
            if (file.isDirectory) {
                val folderPath = if (path.endsWith("/")) path else "$path/"
                zip.putNextEntry(ZipEntry(folderPath))
                zip.closeEntry()
                file.listFiles().forEach { child -> add(child, folderPath + (child.name ?: "item")) }
            } else {
                zip.putNextEntry(ZipEntry(path))
                context.contentResolver.openInputStream(file.uri)?.use { it.copyTo(zip) }
                    ?: error("Cannot read ${file.name}")
                zip.closeEntry()
            }
        }
        files.forEach { file -> add(file, file.name ?: "item") }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes Б"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.1f КБ", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.getDefault(), "%.1f МБ", mb)
    return String.format(Locale.getDefault(), "%.2f ГБ", mb / 1024.0)
}
