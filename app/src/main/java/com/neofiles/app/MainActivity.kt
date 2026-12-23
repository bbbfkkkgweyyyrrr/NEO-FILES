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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
    var dark by remember { mutableStateOf(false) }
    var accentIndex by remember { mutableIntStateOf(context.getSharedPreferences("neo_files", 0).getInt("accent", 0).coerceIn(0, 7)) }
    val accent = NeoAccents[accentIndex]
    var systemTheme by remember { mutableStateOf(true) }
    var rootDir by remember { mutableStateOf<DocumentFile?>(null) }
    var allFilesAccess by remember { mutableStateOf(Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()) }
    var currentDir by remember { mutableStateOf<DocumentFile?>(null) }
    var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("Все") }
    val preferences = remember { context.getSharedPreferences("neo_files", android.content.Context.MODE_PRIVATE) }
    var favoriteUris by remember { mutableStateOf(preferences.getStringSet("favorites", null)?.toSet() ?: emptySet()) }
    var recentUris by remember { mutableStateOf(preferences.getStringSet("recent", null)?.toSet() ?: emptySet()) }
    var grid by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var storageStats by remember { mutableStateOf<StorageStats?>(null) }
    var scanningStorage by remember { mutableStateOf(false) }
    var scanVersion by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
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
            currentDir = selected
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

    MaterialTheme(
        colorScheme = if (isDark) darkColorScheme(primary = accent, secondary = accent.copy(alpha = .8f), surface = Color(0xFF101114))
        else lightColorScheme(primary = accent, secondary = accent.copy(alpha = .8f), surface = Color(0xFFF6F6F8))
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = .88f), tonalElevation = 8.dp, shadowElevation = 12.dp) {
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
                                if (index in 1..6 && rootDir == null) treePicker.launch(null)
                            }, shape = RoundedCornerShape(18.dp), color = if (active) accent.copy(alpha = .16f) else Color.Transparent,
                                border = if (active) androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .45f)) else null) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(icon, null, tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(label, color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (selectedTab in 1..6 && currentDir != null) {
                    FloatingActionButton(onClick = { showCreate = true }, containerColor = NeoRed, contentColor = Color.White) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "Создать папку")
                    }
                }
            }
        ) { padding ->
            AnimatedContent(targetState = selectedTab, transitionSpec = { (fadeIn() + androidx.compose.animation.slideInHorizontally { it / 12 }).togetherWith(fadeOut() + androidx.compose.animation.slideOutHorizontally { -it / 12 }) }, label = "neo-tabs") { tab ->
            when (tab) {
                0 -> HomeScreen(
                    modifier = Modifier.padding(padding),
                    hasFolder = rootDir != null,
                    fileCount = entries.size,
                    onBrowse = { selectedTab = 1; if (rootDir == null) treePicker.launch(null) },
                    onCategory = { category -> activeCategory = category; selectedTab = 1; if (rootDir == null) treePicker.launch(null) }
                )
                in 1..6 -> FilesScreen(
                    modifier = Modifier.padding(padding),
                    entries = entries.filter { (showHidden || !it.name.orEmpty().startsWith(".")) && it.name.orEmpty().contains(query, true) && when (activeCategory) { "Избранное" -> it.uri.toString() in favoriteUris; "Недавние" -> it.uri.toString() in recentUris; else -> matchesCategory(it, activeCategory) } }.let { list -> when (sortMode) { "Размер" -> list.sortedBy { it.length() }; "Сначала файлы" -> list.sortedBy { it.isDirectory }; "Сначала папки" -> list.sortedBy { !it.isDirectory }; else -> list.sortedBy { it.name.orEmpty().lowercase(Locale.getDefault()) } } },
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
                        val ok = selected.mapNotNull { uri -> entries.firstOrNull { it.uri.toString() == uri } }.all { it.delete() }
                        selectedUris = emptySet(); refresh(); message = if (ok) "Выбранное удалено" else "Некоторые элементы не удалось удалить"
                    },
                    onRename = { file -> renameTarget = file; renameText = file.name.orEmpty() },
                    onDetails = { file -> detailsText = "Имя: ${file.name ?: "—"}\nТип: ${if (file.isDirectory) "Папка" else "Файл"}\nРазмер: ${formatSize(file.length())}\nИзменён: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified()))}" },
                    showHidden = showHidden,
                    onShowHidden = { showHidden = it },
                    sortMode = sortMode,
                    onSort = { sortMode = it },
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
                        if (file.delete()) { refresh(); message = "Удалено" } else message = "Не удалось удалить"
                    },
                    onBack = {
                        val parent = currentDir?.parentFile
                        selectedUris = emptySet(); currentDir = if (parent != null) parent else rootDir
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
                    onAccent = { index -> accentIndex = index; preferences.edit().putInt("accent", index).apply() }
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
private fun HomeScreen(modifier: Modifier, hasFolder: Boolean, fileCount: Int, onBrowse: () -> Unit, onCategory: (String) -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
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
    }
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
    grid: Boolean,
    onGrid: () -> Unit,
    hasFolder: Boolean,
    onChoose: () -> Unit,
    selectedUris: Set<String>,
    onToggleSelect: (DocumentFile) -> Unit,
    onClearSelection: () -> Unit,
    onTransferSelected: (String) -> Unit,
    onArchiveSelected: (Set<String>) -> Unit,
    onDeleteSelected: (Set<String>) -> Unit,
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
                        file = file, selected = file.uri.toString() in selectedUris,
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
                        file = file, selected = file.uri.toString() in selectedUris,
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
    file: DocumentFile, selected: Boolean, onToggleSelect: () -> Unit,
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
                    null, tint = NeoRed, modifier = Modifier.size(30.dp)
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
    file: DocumentFile, selected: Boolean, onToggleSelect: () -> Unit,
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
                null, tint = if (file.isDirectory) NeoRed else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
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
private fun SettingsScreen(modifier: Modifier, dark: Boolean, systemTheme: Boolean, allFilesAccess: Boolean, onRequestAllFilesAccess: () -> Unit, onDark: (Boolean) -> Unit, onSystem: (Boolean) -> Unit, accentIndex: Int, onAccent: (Int) -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Доступ к хранилищу", style = MaterialTheme.typography.titleMedium, color = NeoRed)
        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderOpen, null, tint = NeoRed)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Доступ ко всем файлам", fontWeight = FontWeight.SemiBold)
                        Text(if (allFilesAccess) "Разрешение выдано" else "Разрешение не выдано", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (allFilesAccess) Icons.Default.CheckCircle else Icons.Default.Lock, null, tint = if (allFilesAccess) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("После выдачи разрешения NEO FILES сможет просматривать и изменять файлы в общем хранилище, включая вложенные папки. Закрытые данные других приложений и системные разделы останутся недоступны.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRequestAllFilesAccess, modifier = Modifier.fillMaxWidth(), enabled = !allFilesAccess) {
                    Text(if (allFilesAccess) "Доступ уже включён" else "Выдать разрешение")
                }
            }
        }
        Text("Внешний вид", style = MaterialTheme.typography.titleMedium, color = NeoRed)
        Card {
            Column {
                Row(Modifier.fillMaxWidth().clickable { onSystem(true) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Системная тема", Modifier.weight(1f)); RadioButton(selected = systemTheme, onClick = { onSystem(true) })
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().clickable { onDark(false) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Светлая", Modifier.weight(1f)); RadioButton(selected = !systemTheme && !dark, onClick = { onDark(false) })
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().clickable { onDark(true) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Тёмная", Modifier.weight(1f)); RadioButton(selected = !systemTheme && dark, onClick = { onDark(true) })
                }
            }
        }
        Text("Dynamic Color", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .78f)), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .16f))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Акцентный цвет", fontWeight = FontWeight.SemiBold)
                Text("Выбери цвет интерфейса. Он применяется к кнопкам и активным элементам.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    NeoAccents.forEachIndexed { index, color ->
                        Surface(onClick = { onAccent(index) }, shape = CircleShape, color = color, modifier = Modifier.size(31.dp),
                            border = if (accentIndex == index) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null) {
                            if (accentIndex == index) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.padding(6.dp))
                        }
                    }
                }
            }
        }
        Text("О приложении", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        ListItem(headlineContent = { Text("NEO FILES") }, supportingContent = { Text("Версия 1.0.0 • Android") }, leadingContent = { Icon(Icons.Default.Info, null) })
        Text("Если не выдавать полный доступ, приложение продолжит работать с папками, выбранными вручную через системное окно Android.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
