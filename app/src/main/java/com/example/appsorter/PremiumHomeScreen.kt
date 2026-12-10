@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.appsorter

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import android.content.ActivityNotFoundException
import android.content.Context

private val Ink = Color(0xFF111328)
private val MutedWhite = Color(0xFFCFD1E6)
private val FolderShape = RoundedCornerShape(28.dp)

@Composable
fun PremiumHomeScreen(appRepository: AppRepository) {
    val categorizedApps = remember { mutableStateOf<Map<String, List<AppInfo>>>(emptyMap()) }
    val expandedFolder = remember { mutableStateOf<String?>(null) }
    val searchQuery = remember { mutableStateOf("") }
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
    }
    val favoritePackages = remember {
        mutableStateOf(preferences.getStringSet("favorite_packages", emptySet()).orEmpty().toSet())
    }
    val isLoading = remember { mutableStateOf(true) }
    val updateRepository = remember { GitHubUpdateRepository(context) }
    val updateResult = remember { mutableStateOf<UpdateCheckResult?>(null) }
    val updateMessage = remember { mutableStateOf("Checking GitHub for updates…") }
    val isCheckingUpdates = remember { mutableStateOf(false) }
    val isDownloadingUpdate = remember { mutableStateOf(false) }
    val downloadedUpdate = remember { mutableStateOf<File?>(null) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            categorizedApps.value = appRepository.getInstalledApps()
        } finally {
            isLoading.value = false
        }
    }

    fun checkForUpdates() {
        if (isCheckingUpdates.value) return
        isCheckingUpdates.value = true
        updateMessage.value = "Checking GitHub for updates…"
        coroutineScope.launch {
            try {
                val result = updateRepository.checkForUpdate()
                updateResult.value = result
                updateMessage.value = when {
                    result.update != null -> "Version ${result.update.versionName} is ready"
                    result.latestVersion == null -> "No release has been published yet"
                    else -> "You’re up to date"
                }
            } catch (error: IOException) {
                updateResult.value = null
                updateMessage.value = "Couldn’t check for updates. Tap Check to retry."
            } finally {
                isCheckingUpdates.value = false
            }
        }
    }

    fun startUpdate() {
        val cachedApk = downloadedUpdate.value
        if (cachedApk != null && cachedApk.exists()) {
            try {
                val result = UpdateInstaller.requestInstall(context, cachedApk)
                updateMessage.value = when (result) {
                    UpdateInstallResult.INSTALL_CONFIRMATION_OPENED ->
                        "Confirm the update in Android’s installer"
                    UpdateInstallResult.INSTALL_PERMISSION_REQUIRED ->
                        "Allow installs from this app, then tap Install"
                }
            } catch (error: ActivityNotFoundException) {
                updateMessage.value = "Android’s package installer is unavailable"
            } catch (error: SecurityException) {
                updateMessage.value = "Android blocked the installation request"
            }
            return
        }

        val update = updateResult.value?.update ?: return
        isDownloadingUpdate.value = true
        updateMessage.value = "Downloading version ${update.versionName}…"
        coroutineScope.launch {
            try {
                val apkFile = updateRepository.downloadUpdate(update)
                downloadedUpdate.value = apkFile
                val result = UpdateInstaller.requestInstall(context, apkFile)
                updateMessage.value = when (result) {
                    UpdateInstallResult.INSTALL_CONFIRMATION_OPENED ->
                        "Confirm the update in Android’s installer"
                    UpdateInstallResult.INSTALL_PERMISSION_REQUIRED ->
                        "Allow installs from this app, then tap Install"
                }
            } catch (error: IOException) {
                updateMessage.value = "Download failed. Tap Update to retry."
            } catch (error: ActivityNotFoundException) {
                updateMessage.value = "Android’s package installer is unavailable"
            } catch (error: SecurityException) {
                updateMessage.value = "Android blocked the installation request"
            } finally {
                isDownloadingUpdate.value = false
            }
        }
    }

    LaunchedEffect(Unit) {
        checkForUpdates()
    }

    fun toggleFavorite(packageName: String) {
        val updated = favoritePackages.value.toMutableSet()
        if (!updated.add(packageName)) updated.remove(packageName)
        favoritePackages.value = updated
        preferences.edit().putStringSet("favorite_packages", updated.toSet()).apply()
    }

    BackHandler(enabled = expandedFolder.value != null) {
        expandedFolder.value = null
    }

    val query = searchQuery.value.trim()
    val visibleCategories = categorizedApps.value.mapNotNull { (category, apps) ->
        val matchingApps = if (query.isEmpty()) apps else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
        if (matchingApps.isEmpty()) null else category to matchingApps
    }.sortedBy { (category, _) ->
        listOf(
            "Social", "Entertainment", "Games", "Work", "Photography",
            "Shopping", "Travel", "Finance", "Food", "News", "Utilities"
        ).indexOf(category).let { if (it < 0) Int.MAX_VALUE else it }
    }
    val allApps = categorizedApps.value.values.flatten().distinctBy { it.packageName }
    val searchResults = if (query.isEmpty()) emptyList() else allApps.filter {
        it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
    }
    val favoriteApps = allApps.filter { it.packageName in favoritePackages.value }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF15152F),
                        Color(0xFF28244E),
                        Color(0xFF11182D)
                    )
                )
            )
    ) {
        Box(
            modifier = Modifier
                .offset(x = (-90).dp, y = 210.dp)
                .size(250.dp)
                .blur(64.dp)
                .background(Color(0xFF7465F5).copy(alpha = 0.48f), CircleShape)
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 100.dp, y = 430.dp)
                .size(220.dp)
                .blur(60.dp)
                .background(Color(0xFF46A8C8).copy(alpha = 0.32f), CircleShape)
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .blur(if (expandedFolder.value != null) 8.dp else 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 18.dp)
            ) {
                Text(
                    text = "YOUR SPACE",
                    color = Color(0xFFB7B6E9),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "All in one place.",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${allApps.size} apps, neatly sorted for you",
                    color = MutedWhite,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(20.dp))
                SearchField(
                    value = searchQuery.value,
                    onValueChange = { searchQuery.value = it }
                )
                UpdateStatusRow(
                    message = updateMessage.value,
                    hasUpdate = updateResult.value?.update != null,
                    hasDownloadedUpdate = downloadedUpdate.value?.exists() == true,
                    isChecking = isCheckingUpdates.value,
                    isDownloading = isDownloadingUpdate.value,
                    onCheck = ::checkForUpdates,
                    onUpdate = ::startUpdate
                )
            }

            if (query.isNotEmpty()) {
                if (searchResults.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "No apps found", color = MutedWhite, fontSize = 15.sp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(searchResults, key = { it.packageName }) { app ->
                            AppIconItem(
                                app = app,
                                textColor = Color.White,
                                isFavorite = app.packageName in favoritePackages.value,
                                onClick = { appRepository.launchApp(app.packageName) },
                                onLongClick = { toggleFavorite(app.packageName) },
                                onFavoriteToggle = { toggleFavorite(app.packageName) }
                            )
                        }
                    }
                }
            } else if (visibleCategories.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            isLoading.value -> "Finding your apps…"
                            allApps.isEmpty() -> "No launcher apps found"
                            else -> "No apps found"
                        },
                        color = MutedWhite,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(visibleCategories, key = { it.first }) { (category, apps) ->
                        FolderCard(
                            categoryName = category,
                            apps = apps,
                            onClick = { expandedFolder.value = category }
                        )
                    }
                }
            }

            DockBar(
                apps = favoriteApps,
                onAppClick = appRepository::launchApp,
                onRemoveFavorite = ::toggleFavorite,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(start = 18.dp, end = 18.dp, bottom = 12.dp)
            )
        }

        AnimatedVisibility(
            visible = expandedFolder.value != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99080A18))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { expandedFolder.value = null },
                contentAlignment = Alignment.Center
            ) {
                expandedFolder.value?.let { category ->
                    val apps = categorizedApps.value[category].orEmpty()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .heightIn(max = 680.dp)
                            .clip(RoundedCornerShape(34.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xF2FFFFFF), Color(0xE6E4E6FA))
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(34.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .padding(22.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = category,
                                    color = Ink,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${apps.size} ${if (apps.size == 1) "app" else "apps"}",
                                    color = Color(0xFF676981),
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Tap a star to pin an app to Favorites",
                                    color = Color(0xFF676981),
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "DONE",
                                color = Color(0xFF5556C8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { expandedFolder.value = null }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.heightIn(max = 500.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(apps, key = { it.packageName }) { app ->
                                AppIconItem(
                                    app = app,
                                    textColor = Ink,
                                    isFavorite = app.packageName in favoritePackages.value,
                                    onClick = { appRepository.launchApp(app.packageName) },
                                    onLongClick = { toggleFavorite(app.packageName) },
                                    onFavoriteToggle = { toggleFavorite(app.packageName) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusRow(
    message: String,
    hasUpdate: Boolean,
    hasDownloadedUpdate: Boolean,
    isChecking: Boolean,
    isDownloading: Boolean,
    onCheck: () -> Unit,
    onUpdate: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            color = MutedWhite,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            enabled = !isChecking && !isDownloading,
            onClick = if (hasUpdate || hasDownloadedUpdate) onUpdate else onCheck
        ) {
            Text(
                text = when {
                    isDownloading -> "Downloading"
                    hasDownloadedUpdate -> "Install"
                    hasUpdate -> "Update"
                    isChecking -> "Checking"
                    else -> "Check"
                },
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "⌕", color = Color.White.copy(alpha = 0.8f), fontSize = 23.sp)
        Spacer(modifier = Modifier.width(10.dp))
        Box {
            if (value.isEmpty()) {
                Text(text = "Search apps", color = MutedWhite, fontSize = 15.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Color.White,
                    fontSize = 15.sp
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun FolderCard(categoryName: String, apps: List<AppInfo>, onClick: () -> Unit) {
    Column {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(FolderShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.09f)
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.24f), FolderShape)
                .clickable(onClick = onClick)
                .padding(15.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = categoryName,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = apps.size.toString(),
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.height(15.dp))
            apps.take(6).chunked(3).forEach { rowApps ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowApps.forEach { app ->
                        MiniAppIcon(app = app, modifier = Modifier.size(34.dp))
                    }
                }
                Spacer(modifier = Modifier.height(9.dp))
            }
        }
        Text(
            text = "AUTO-SORTED",
            color = Color.White.copy(alpha = 0.62f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(start = 12.dp, top = 8.dp)
        )
    }
}

@Composable
private fun MiniAppIcon(app: AppInfo, modifier: Modifier = Modifier) {
    val bitmap = remember(app.icon) {
        app.icon.toBitmap(config = android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(
        bitmap = bitmap,
        contentDescription = app.label,
        modifier = modifier.clip(RoundedCornerShape(10.dp))
    )
}

@Composable
private fun AppIconItem(
    app: AppInfo,
    textColor: Color,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    val bitmap = remember(app.icon) {
        app.icon.toBitmap(config = android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Column(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            Image(
                bitmap = bitmap,
                contentDescription = app.label,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-6).dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xEE282844))
                    .clickable(role = Role.Button, onClick = onFavoriteToggle),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isFavorite) "★" else "☆",
                    color = if (isFavorite) Color(0xFFFFD166) else Color.White,
                    fontSize = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = app.label,
            color = textColor,
            fontSize = 11.sp,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DockBar(
    apps: List<AppInfo>,
    onAppClick: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(27.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = "FAVORITES",
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = if (apps.isEmpty()) Arrangement.Center else Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (apps.isEmpty()) {
                Text(
                    text = "Tap ☆ on an app to pin it here",
                    color = MutedWhite,
                    fontSize = 12.sp
                )
            } else {
                apps.forEach { app ->
                    val bitmap = remember(app.icon) {
                        app.icon.toBitmap(config = android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
                    }
                    Image(
                        bitmap = bitmap,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .combinedClickable(
                                onClick = { onAppClick(app.packageName) },
                                onLongClick = { onRemoveFavorite(app.packageName) }
                            )
                    )
                }
            }
        }
    }
}
