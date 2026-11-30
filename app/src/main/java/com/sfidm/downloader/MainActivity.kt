package com.sfidm.downloader

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sfidm.downloader.data.PrefsManager
import com.sfidm.downloader.engine.DownloadManager
import com.sfidm.downloader.engine.MediaVideoDownloader
import com.sfidm.downloader.model.DownloadItem
import com.sfidm.downloader.model.DownloadMode
import com.sfidm.downloader.model.DownloadStatus
import com.sfidm.downloader.model.FileCategory
import com.sfidm.downloader.model.SpeedLimitOption
import com.sfidm.downloader.ui.browser.InAppBrowserScreen
import com.sfidm.downloader.ui.components.SfidmLogoMark
import com.sfidm.downloader.ui.components.SpeedSparkline
import com.sfidm.downloader.ui.newdownload.NewDownloadScreen
import com.sfidm.downloader.ui.strings.AppLanguage
import com.sfidm.downloader.ui.strings.SfidmStrings
import com.sfidm.downloader.ui.strings.stringsFor
import com.sfidm.downloader.ui.theme.AppTheme
import com.sfidm.downloader.ui.theme.SfidmTheme
import com.sfidm.downloader.ui.vault.PrivateVaultScreen
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var sharedUrlState = mutableStateOf<String?>(null)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadManager.init(applicationContext)
        val prefs = PrefsManager(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        handleShareIntent(intent)

        setContent {
            var currentTheme by remember { mutableStateOf(prefs.getTheme()) }
            var currentLang by remember { mutableStateOf(prefs.getLanguage()) }

            SfidmTheme(appTheme = currentTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = currentTheme.bg
                ) {
                    SfidmAppShell(
                        prefs = prefs,
                        appTheme = currentTheme,
                        currentLang = currentLang,
                        incomingSharedUrl = sharedUrlState.value,
                        onConsumeSharedUrl = { sharedUrlState.value = null },
                        onThemeChange = {
                            currentTheme = it
                            prefs.saveTheme(it)
                        },
                        onSetLanguage = { lang ->
                            currentLang = lang
                            prefs.saveLanguage(lang)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                val url = Regex("https?://\\S+").find(sharedText)?.value ?: sharedText
                sharedUrlState.value = url
            }
        }
    }
}

enum class HomeFilterChip {
    ALL, ACTIVE, VIDEOS, AUDIO, IMAGES, DOCS, ARCHIVES, APPS
}

@Composable
fun SfidmAppShell(
    prefs: PrefsManager,
    appTheme: AppTheme,
    currentLang: AppLanguage,
    incomingSharedUrl: String?,
    onConsumeSharedUrl: () -> Unit,
    onThemeChange: (AppTheme) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = remember(currentLang) { stringsFor(currentLang) }
    val downloads by DownloadManager.downloads.collectAsState()
    val speedLimitBytes by DownloadManager.speedLimitBytes.collectAsState()
    val wifiOnly by DownloadManager.wifiOnly.collectAsState()
    val speedHistory by DownloadManager.speedHistory.collectAsState()

    // Bottom nav: 0 = Downloads, 1 = Folders, 2 = Vault, 3 = Settings
    var bottomNavIndex by remember { mutableIntStateOf(0) }
    var showNewDownloadScreen by remember { mutableStateOf(false) }
    var showInAppBrowser by remember { mutableStateOf(false) }

    var inlineUrlInput by remember { mutableStateOf("") }
    var prefillUrl by remember { mutableStateOf("") }
    var prefillMode by remember { mutableStateOf<DownloadMode?>(null) }
    var defaultToVault by remember { mutableStateOf(false) }

    var selectedChip by remember { mutableStateOf(HomeFilterChip.ALL) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSpeedQuickDialog by remember { mutableStateOf(false) }
    var errorDetailItem by remember { mutableStateOf<DownloadItem?>(null) }
    var isUpdatingEngine by remember { mutableStateOf(false) }
    var isVaultUnlocked by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isVaultUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(incomingSharedUrl) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            prefillUrl = incomingSharedUrl
            prefillMode = null
            defaultToVault = false
            showInAppBrowser = false
            showNewDownloadScreen = true
            onConsumeSharedUrl()
        }
    }

    BackHandler(enabled = showNewDownloadScreen || showInAppBrowser) {
        if (showNewDownloadScreen) showNewDownloadScreen = false
        else if (showInAppBrowser) showInAppBrowser = false
    }

    val publicDownloads = downloads.filterNot { it.isVault }
    val vaultDownloads = downloads.filter { it.isVault }

    val activeDownloads = downloads.filter { it.status == DownloadStatus.DOWNLOADING }
    val totalSpeed = activeDownloads.sumOf { it.speedBytesPerSec }

    val filteredDownloads = publicDownloads
        .filter { item ->
            when (selectedChip) {
                HomeFilterChip.ALL -> true
                HomeFilterChip.ACTIVE -> item.status == DownloadStatus.DOWNLOADING ||
                    item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.PAUSED ||
                    item.status == DownloadStatus.SCHEDULED
                HomeFilterChip.VIDEOS -> item.category == FileCategory.VIDEOS
                HomeFilterChip.AUDIO -> item.category == FileCategory.AUDIO
                HomeFilterChip.IMAGES -> item.category == FileCategory.IMAGES
                HomeFilterChip.DOCS -> item.category == FileCategory.DOCUMENTS
                HomeFilterChip.ARCHIVES -> item.category == FileCategory.ARCHIVES
                HomeFilterChip.APPS -> item.category == FileCategory.APPS
            }
        }
        .filter { item ->
            searchQuery.isBlank() || item.fileName.contains(searchQuery, ignoreCase = true)
        }

    Scaffold(
        containerColor = appTheme.bg,
        topBar = {
            SfidmCustomTopBar(
                appTheme = appTheme,
                currentLang = currentLang,
                showBackArrow = showNewDownloadScreen || showInAppBrowser,
                onBackClick = {
                    if (showNewDownloadScreen) showNewDownloadScreen = false
                    else if (showInAppBrowser) showInAppBrowser = false
                },
                onSetLanguage = onSetLanguage,
                onSearchClick = {
                    showSearchBar = !showSearchBar
                    if (!showSearchBar) searchQuery = ""
                },
                onBrowserClick = {
                    showNewDownloadScreen = false
                    showInAppBrowser = !showInAppBrowser
                },
                onSpeedClick = { showSpeedQuickDialog = true }
            )
        },
        bottomBar = {
            if (!showNewDownloadScreen) {
                SfidmBottomNavBar(
                    selectedIndex = bottomNavIndex,
                    isVaultUnlocked = isVaultUnlocked,
                    appTheme = appTheme,
                    strings = strings,
                    onSelect = { idx ->
                        showInAppBrowser = false
                        bottomNavIndex = idx
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(appTheme.bg)
        ) {
            if (showNewDownloadScreen) {
                NewDownloadScreen(
                    initialUrl = prefillUrl,
                    initialMode = prefillMode,
                    initialVault = defaultToVault,
                    appTheme = appTheme,
                    currentLang = currentLang,
                    strings = strings,
                    onBack = { showNewDownloadScreen = false },
                    onSubmit = { url, customName, mode, quality, threads, isVault, scheduledMillis, preferredCat, startNow ->
                        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                            Toast.makeText(context, strings.invalidUrl, Toast.LENGTH_SHORT).show()
                        } else {
                            DownloadManager.addDownload(
                                url = url,
                                customName = customName,
                                mode = mode,
                                quality = quality,
                                threads = threads,
                                isVault = isVault,
                                scheduledTimeMillis = scheduledMillis,
                                preferredCategory = preferredCat,
                                startImmediately = startNow
                            )
                            inlineUrlInput = ""
                            showNewDownloadScreen = false
                            bottomNavIndex = if (isVault) 2 else 0
                        }
                    }
                )
            } else if (showInAppBrowser) {
                InAppBrowserScreen(
                    strings = strings,
                    onRequestDownload = { url, preferMedia ->
                        prefillUrl = url
                        prefillMode = if (preferMedia) DownloadMode.MEDIA_VIDEO else DownloadMode.DIRECT_FILE
                        defaultToVault = false
                        showInAppBrowser = false
                        showNewDownloadScreen = true
                    }
                )
            } else {
                when (bottomNavIndex) {
                    // TAB 0: HOME / DOWNLOADS (matches 1000067613.jpg)
                    0 -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Optional Search Bar
                                if (showSearchBar) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text(strings.searchPlaceholder, fontSize = 13.sp) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                        trailingIcon = {
                                            IconButton(onClick = {
                                                searchQuery = ""
                                                showSearchBar = false
                                            }) {
                                                Icon(Icons.Default.Close, contentDescription = "Close")
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }

                                // Inline Quick URL Pill Bar ("Paste video or file URL..." + glowing "Download" button)
                                InlineQuickUrlBar(
                                    urlValue = inlineUrlInput,
                                    onUrlChange = { inlineUrlInput = it },
                                    appTheme = appTheme,
                                    strings = strings,
                                    onDownloadClick = {
                                        val candidate = inlineUrlInput.trim().ifBlank { readClipboardUrl(context) }
                                        prefillUrl = candidate
                                        prefillMode = null
                                        defaultToVault = false
                                        showNewDownloadScreen = true
                                    }
                                )

                                // Glowing Pill Filter Chips ("All", "Active", "Videos", "Audio", "Images", "Docs"...)
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(HomeFilterChip.entries) { chip ->
                                        val label = when (chip) {
                                            HomeFilterChip.ALL -> strings.chipAll
                                            HomeFilterChip.ACTIVE -> strings.chipActive
                                            HomeFilterChip.VIDEOS -> if (currentLang == AppLanguage.BN) FileCategory.VIDEOS.labelBn else FileCategory.VIDEOS.labelEn
                                            HomeFilterChip.AUDIO -> if (currentLang == AppLanguage.BN) FileCategory.AUDIO.labelBn else FileCategory.AUDIO.labelEn
                                            HomeFilterChip.IMAGES -> if (currentLang == AppLanguage.BN) FileCategory.IMAGES.labelBn else FileCategory.IMAGES.labelEn
                                            HomeFilterChip.DOCS -> if (currentLang == AppLanguage.BN) FileCategory.DOCUMENTS.labelBn else FileCategory.DOCUMENTS.labelEn
                                            HomeFilterChip.ARCHIVES -> if (currentLang == AppLanguage.BN) FileCategory.ARCHIVES.labelBn else FileCategory.ARCHIVES.labelEn
                                            HomeFilterChip.APPS -> if (currentLang == AppLanguage.BN) FileCategory.APPS.labelBn else FileCategory.APPS.labelEn
                                        }
                                        val isSelected = selectedChip == chip
                                        Surface(
                                            onClick = { selectedChip = chip },
                                            shape = RoundedCornerShape(22.dp),
                                            color = if (isSelected) appTheme.accent else appTheme.surface,
                                            border = BorderStroke(
                                                width = 1.dp,
                                                color = if (isSelected) appTheme.accent else appTheme.border
                                            ),
                                            modifier = if (isSelected) {
                                                Modifier.shadow(
                                                    elevation = 8.dp,
                                                    shape = RoundedCornerShape(22.dp),
                                                    ambientColor = appTheme.accent,
                                                    spotColor = appTheme.accent
                                                )
                                            } else {
                                                Modifier
                                            }
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) appTheme.onAccent else Color(0xFFE2E8F0),
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }

                                // Downloads List
                                if (filteredDownloads.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(bottom = 80.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(32.dp)
                                        ) {
                                            SfidmLogoMark(size = 56.dp)
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Text(
                                                text = strings.emptyListTitle,
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = strings.emptyListSub,
                                                fontSize = 13.sp,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(filteredDownloads, key = { it.id }) { item ->
                                            ModernDownloadCard(
                                                item = item,
                                                appTheme = appTheme,
                                                currentLang = currentLang,
                                                strings = strings,
                                                onPause = { DownloadManager.pauseDownload(item.id) },
                                                onResume = { DownloadManager.startDownload(item.id) },
                                                onToggleVault = {
                                                    if (DownloadManager.moveItemToVault(item.id)) {
                                                        Toast.makeText(context, strings.movedToVault, Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                onDelete = { DownloadManager.deleteDownload(item.id) },
                                                onOpen = { openDownloadedFile(context, item, strings.openFileError) },
                                                onShowError = { errorDetailItem = item }
                                            )
                                        }
                                    }
                                }
                            }

                            // Floating Live "Total Speed: XX MB/s" + Waveform Pill (bottom center, matches 1000067613.jpg)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = appTheme.surface.copy(alpha = 0.96f),
                                border = BorderStroke(1.dp, appTheme.border),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${strings.totalSpeedLabel} ",
                                        fontSize = 12.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    Text(
                                        text = DownloadManager.formatSpeed(totalSpeed),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appTheme.accent
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    SpeedSparkline(
                                        samples = speedHistory,
                                        accentColor = appTheme.accent,
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(18.dp)
                                    )
                                }
                            }

                            // Bottom-right Rounded Square Glowing '+' FAB (matches 1000067613.jpg)
                            Surface(
                                onClick = {
                                    prefillUrl = readClipboardUrl(context)
                                    prefillMode = null
                                    defaultToVault = false
                                    showNewDownloadScreen = true
                                },
                                shape = RoundedCornerShape(18.dp),
                                color = appTheme.accent,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 16.dp, bottom = 14.dp)
                                    .size(54.dp)
                                    .shadow(
                                        elevation = 12.dp,
                                        shape = RoundedCornerShape(18.dp),
                                        ambientColor = appTheme.accent,
                                        spotColor = appTheme.accent
                                    )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = strings.newDownloadTitle,
                                        tint = appTheme.onAccent,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }

                    // TAB 1: FOLDERS + IN-APP BROWSER ACCESS
                    1 -> {
                        FoldersOverviewScreen(
                            downloads = publicDownloads,
                            appTheme = appTheme,
                            currentLang = currentLang,
                            strings = strings,
                            onSelectCategory = { cat ->
                                selectedChip = when (cat) {
                                    FileCategory.VIDEOS -> HomeFilterChip.VIDEOS
                                    FileCategory.AUDIO -> HomeFilterChip.AUDIO
                                    FileCategory.IMAGES -> HomeFilterChip.IMAGES
                                    FileCategory.DOCUMENTS -> HomeFilterChip.DOCS
                                    FileCategory.ARCHIVES -> HomeFilterChip.ARCHIVES
                                    FileCategory.APPS -> HomeFilterChip.APPS
                                    FileCategory.OTHERS -> HomeFilterChip.ALL
                                }
                                bottomNavIndex = 0
                            },
                            onOpenBrowser = { showInAppBrowser = true }
                        )
                    }

                    // TAB 2: PRIVATE PIN VAULT
                    2 -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            PrivateVaultScreen(
                                prefs = prefs,
                                isUnlocked = isVaultUnlocked,
                                onUnlockSuccess = { isVaultUnlocked = true },
                                onLockNow = { isVaultUnlocked = false },
                                vaultDownloads = vaultDownloads,
                                currentLang = currentLang,
                                strings = strings
                            ) { item ->
                                ModernDownloadCard(
                                    item = item,
                                    appTheme = appTheme,
                                    currentLang = currentLang,
                                    strings = strings,
                                    onPause = { DownloadManager.pauseDownload(item.id) },
                                    onResume = { DownloadManager.startDownload(item.id) },
                                    onToggleVault = {
                                        if (DownloadManager.exportItemFromVault(item.id)) {
                                            Toast.makeText(context, strings.exportedToDownloads, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onDelete = { DownloadManager.deleteDownload(item.id) },
                                    onOpen = { openDownloadedFile(context, item, strings.openFileError) },
                                    onShowError = { errorDetailItem = item }
                                )
                            }

                            if (isVaultUnlocked) {
                                Surface(
                                    onClick = {
                                        prefillUrl = readClipboardUrl(context)
                                        prefillMode = null
                                        defaultToVault = true
                                        showNewDownloadScreen = true
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    color = appTheme.accent,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(16.dp)
                                        .size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = strings.newDownloadTitle,
                                            tint = appTheme.onAccent,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // TAB 3: SETTINGS & CONTROLS
                    3 -> {
                        SettingsTabScreen(
                            appTheme = appTheme,
                            currentLang = currentLang,
                            speedLimitBytes = speedLimitBytes,
                            wifiOnly = wifiOnly,
                            isUpdatingEngine = isUpdatingEngine,
                            strings = strings,
                            onSpeedLimitChange = { DownloadManager.setSpeedLimit(it) },
                            onWifiOnlyChange = { DownloadManager.setWifiOnly(it) },
                            onUpdateEngine = {
                                isUpdatingEngine = true
                                Toast.makeText(context, strings.updatingEngine, Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    val res = DownloadManager.updateVideoEngine()
                                    isUpdatingEngine = false
                                    val verTag = if (res.versionInfo.isNotBlank()) " (${res.versionInfo})" else ""
                                    val msg = when {
                                        res.success && res.alreadyUpToDate -> "${strings.engineUpToDate}$verTag"
                                        res.success -> "${strings.engineUpdated}$verTag"
                                        else -> "${strings.engineUpdateFailed}: ${res.errorMessage ?: ""}"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            onThemeSelect = onThemeChange
                        )
                    }
                }
            }
        }
    }

    // Speed Limiter Quick Popup when tapping the top speedometer icon
    if (showSpeedQuickDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedQuickDialog = false },
            containerColor = appTheme.surface,
            title = { Text(strings.speedLimitLabel, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedLimitOption.entries.forEach { opt ->
                        val selected = speedLimitBytes == opt.bytesPerSec
                        Surface(
                            onClick = {
                                DownloadManager.setSpeedLimit(opt.bytesPerSec)
                                showSpeedQuickDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) appTheme.accent.copy(alpha = 0.18f) else appTheme.bg,
                            border = BorderStroke(
                                1.dp,
                                if (selected) appTheme.accent else appTheme.border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = if (currentLang == AppLanguage.BN) opt.labelBn else opt.labelEn,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) appTheme.accent else Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = appTheme.accent)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedQuickDialog = false }) {
                    Text(strings.close, color = appTheme.accent)
                }
            }
        )
    }

    // Full Error Details Dialog
    if (errorDetailItem != null) {
        val errItem = errorDetailItem!!
        AlertDialog(
            onDismissRequest = { errorDetailItem = null },
            containerColor = appTheme.surface,
            title = { Text(strings.errorDetailsTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = errItem.url,
                        fontSize = 11.sp,
                        color = appTheme.accent
                    )
                    Text(
                        text = errItem.errorMessage.ifBlank { "Unknown error" },
                        fontSize = 12.sp,
                        color = Color.White
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cb?.setPrimaryClip(ClipData.newPlainText("SFIDM Error", errItem.errorMessage))
                    Toast.makeText(context, strings.copiedMsg, Toast.LENGTH_SHORT).show()
                }) {
                    Text(strings.copyErrorBtn, color = appTheme.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { errorDetailItem = null }) {
                    Text(strings.close)
                }
            }
        )
    }
}

@Composable
private fun SfidmCustomTopBar(
    appTheme: AppTheme,
    currentLang: AppLanguage,
    showBackArrow: Boolean,
    onBackClick: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSearchClick: () -> Unit,
    onBrowserClick: () -> Unit,
    onSpeedClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(appTheme.bg)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (showBackArrow) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = appTheme.accentSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
        }

        SfidmLogoMark(size = 32.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "SFIDM",
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            letterSpacing = 0.5.sp
        )

        Spacer(modifier = Modifier.weight(1f))

        // Segmented EN / বাং Pill Switcher (matches 1000067613.jpg & 1000067614.jpg)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.border)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "EN",
                    fontSize = 12.sp,
                    fontWeight = if (currentLang == AppLanguage.EN) FontWeight.Bold else FontWeight.Normal,
                    color = if (currentLang == AppLanguage.EN) appTheme.accent else Color(0xFF94A3B8),
                    modifier = Modifier
                        .clickable { onSetLanguage(AppLanguage.EN) }
                        .padding(horizontal = 4.dp)
                )
                Text(
                    text = " / ",
                    fontSize = 12.sp,
                    color = Color(0xFF475569)
                )
                Text(
                    text = "বাং",
                    fontSize = 12.sp,
                    fontWeight = if (currentLang == AppLanguage.BN) FontWeight.Bold else FontWeight.Normal,
                    color = if (currentLang == AppLanguage.BN) appTheme.accent else Color(0xFF94A3B8),
                    modifier = Modifier
                        .clickable { onSetLanguage(AppLanguage.BN) }
                        .padding(horizontal = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        IconButton(onClick = onSearchClick, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = appTheme.accentSecondary,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(onClick = onBrowserClick, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = "Browser",
                tint = appTheme.accentSecondary,
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(onClick = onSpeedClick, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Default.Speed,
                contentDescription = "Speed",
                tint = appTheme.accentSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun InlineQuickUrlBar(
    urlValue: String,
    onUrlChange: (String) -> Unit,
    appTheme: AppTheme,
    strings: SfidmStrings,
    onDownloadClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = appTheme.surface,
        border = BorderStroke(1.dp, appTheme.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = urlValue,
                onValueChange = onUrlChange,
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    color = Color.White,
                    fontSize = 14.sp
                ),
                decorationBox = { innerTextField ->
                    if (urlValue.isEmpty()) {
                        Text(
                            text = strings.pasteUrlHint,
                            color = Color(0xFF94A3B8),
                            fontSize = 14.sp
                        )
                    }
                    innerTextField()
                },
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                onClick = onDownloadClick,
                shape = RoundedCornerShape(22.dp),
                color = appTheme.accent,
                modifier = Modifier.shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(22.dp),
                    ambientColor = appTheme.accent,
                    spotColor = appTheme.accent
                )
            ) {
                Text(
                    text = strings.downloadBtn,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = appTheme.onAccent,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ModernDownloadCard(
    item: DownloadItem,
    appTheme: AppTheme,
    currentLang: AppLanguage,
    strings: SfidmStrings,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onToggleVault: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShowError: () -> Unit
) {
    val isCompleted = item.status == DownloadStatus.COMPLETED
    val isFailed = item.status == DownloadStatus.FAILED
    val accent = if (isFailed) Color(0xFFEF4444) else appTheme.accent

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = appTheme.surface,
        border = BorderStroke(1.dp, appTheme.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isCompleted || isFailed) {
                if (isCompleted) onOpen() else onShowError()
            }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Row: File Type Icon + File Name + Right Badge (Threads / Checkmark / Speed)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = categoryIcon(item),
                    contentDescription = null,
                    tint = if (isFailed) Color(0xFFEF4444) else appTheme.accentSecondary,
                    modifier = Modifier.size(26.dp)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = item.fileName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                when {
                    isCompleted -> {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Completed",
                                tint = Color(0xFF041A12),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    item.status == DownloadStatus.DOWNLOADING && item.speedBytesPerSec > 0L -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appTheme.surfaceElevated,
                            border = BorderStroke(1.dp, appTheme.border)
                        ) {
                            Text(
                                text = "${item.threads} ${strings.threadsSuffix}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                    item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.SCHEDULED -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appTheme.surfaceElevated,
                            border = BorderStroke(1.dp, appTheme.border)
                        ) {
                            Text(
                                text = "${item.threads} ${strings.threadsSuffix}",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                    else -> {
                        IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Middle Row: Sleek Gradient Progress Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(appTheme.surfaceElevated)
            ) {
                val fraction = item.progress.coerceIn(0f, 1f)
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = if (isFailed) {
                                        listOf(Color(0xFFEF4444), Color(0xFFF87171))
                                    } else if (isCompleted) {
                                        listOf(Color(0xFF10B981), Color(0xFF34D399))
                                    } else {
                                        listOf(appTheme.accentSecondary, appTheme.accent)
                                    }
                                )
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Row: Percentage + Size/Dots on Left, Speed + Pause/Resume/Category on Right
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val pctText = "${(item.progress * 100).toInt()}%"
                Text(
                    text = pctText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFailed) Color(0xFFEF4444) else if (isCompleted) Color(0xFF34D399) else appTheme.accent
                )

                Spacer(modifier = Modifier.width(10.dp))

                when {
                    isCompleted -> {
                        // 4 green completion dots (matches HD Image Pack card in 1000067613.jpg)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(4) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF34D399).copy(alpha = 0.75f))
                                )
                            }
                        }
                    }
                    isFailed -> {
                        Text(
                            text = item.errorMessage.substringBefore("\n"),
                            fontSize = 11.sp,
                            color = Color(0xFFF87171),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    item.totalBytes > 0L -> {
                        Text(
                            text = "${DownloadManager.formatBytes(item.downloadedBytes)} / ${DownloadManager.formatBytes(item.totalBytes)}",
                            fontSize = 12.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    item.status == DownloadStatus.SCHEDULED -> {
                        Text(
                            text = "${strings.statusScheduledPrefix} ${formatClockTime(item.scheduledTimeMillis)}",
                            fontSize = 11.sp,
                            color = Color(0xFFA855F7)
                        )
                    }
                    item.statusDetail.isNotBlank() -> {
                        Text(
                            text = if (item.statusDetail == "WIFI_WAIT") strings.waitingForWifi else item.statusDetail,
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (item.status == DownloadStatus.DOWNLOADING && item.speedBytesPerSec > 0L) {
                    Text(
                        text = DownloadManager.formatSpeed(item.speedBytesPerSec),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }

                // Right-side action button (Pause / Resume / Retry / Category Pill)
                when (item.status) {
                    DownloadStatus.DOWNLOADING -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onPause() }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = strings.pauseLabel,
                                tint = appTheme.accentSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.pauseLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appTheme.accentSecondary
                            )
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.SCHEDULED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onResume() }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = strings.resumeLabel,
                                tint = appTheme.accentSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = strings.resumeLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appTheme.accentSecondary
                            )
                        }
                    }
                    DownloadStatus.FAILED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onResume() }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = strings.retryLabel,
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.retryLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF87171)
                            )
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleVault, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    imageVector = if (item.isVault) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = "Vault",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appTheme.surfaceElevated,
                                border = BorderStroke(1.dp, appTheme.border)
                            ) {
                                Text(
                                    text = if (currentLang == AppLanguage.BN) item.category.labelBn else item.category.labelEn,
                                    fontSize = 11.sp,
                                    color = Color(0xFFE2E8F0),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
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
private fun SfidmBottomNavBar(
    selectedIndex: Int,
    isVaultUnlocked: Boolean,
    appTheme: AppTheme,
    strings: SfidmStrings,
    onSelect: (Int) -> Unit
) {
    Surface(
        color = appTheme.bg,
        border = BorderStroke(1.dp, appTheme.border.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val navItems = listOf(
                Triple(0, Icons.Default.Download, strings.navDownloads),
                Triple(1, Icons.Default.FolderOpen, strings.navFolders),
                Triple(2, if (isVaultUnlocked) Icons.Default.LockOpen else Icons.Default.Lock, strings.navVault),
                Triple(3, Icons.Default.Settings, strings.navSettings)
            )
            navItems.forEach { (idx, icon, label) ->
                val selected = selectedIndex == idx
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) appTheme.accent.copy(alpha = 0.16f) else Color.Transparent
                            )
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = if (selected) appTheme.accent else Color(0xFF94A3B8),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) appTheme.accent else Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}

@Composable
private fun FoldersOverviewScreen(
    downloads: List<DownloadItem>,
    appTheme: AppTheme,
    currentLang: AppLanguage,
    strings: SfidmStrings,
    onSelectCategory: (FileCategory) -> Unit,
    onOpenBrowser: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = strings.foldersTitle,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = strings.foldersSub,
            fontSize = 12.sp,
            color = Color(0xFF94A3B8)
        )

        // Quick In-App Media Browser Card
        Surface(
            onClick = onOpenBrowser,
            shape = RoundedCornerShape(16.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(appTheme.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, tint = appTheme.accent)
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.openInAppBrowserTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = strings.openInAppBrowserSub,
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = appTheme.accent)
            }
        }

        FileCategory.entries.forEach { cat ->
            val itemsInCat = downloads.filter { it.category == cat }
            val totalSize = itemsInCat.sumOf { if (it.totalBytes > 0L) it.totalBytes else it.downloadedBytes }
            Surface(
                onClick = { onSelectCategory(cat) },
                shape = RoundedCornerShape(16.dp),
                color = appTheme.surface,
                border = BorderStroke(1.dp, appTheme.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.surfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (cat) {
                                FileCategory.VIDEOS -> Icons.Default.Movie
                                FileCategory.AUDIO -> Icons.Default.Audiotrack
                                FileCategory.IMAGES -> Icons.Default.Image
                                FileCategory.DOCUMENTS -> Icons.Default.Description
                                FileCategory.ARCHIVES -> Icons.Default.FolderZip
                                FileCategory.APPS -> Icons.Default.Android
                                FileCategory.OTHERS -> Icons.Default.Folder
                            },
                            contentDescription = null,
                            tint = appTheme.accentSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (currentLang == AppLanguage.BN) cat.labelBn else cat.labelEn,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "/SFIDM/${cat.folderName}",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${itemsInCat.size} ${strings.filesCountSuffix}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appTheme.accent
                        )
                        if (totalSize > 0L) {
                            Text(
                                text = DownloadManager.formatBytes(totalSize),
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabScreen(
    appTheme: AppTheme,
    currentLang: AppLanguage,
    speedLimitBytes: Long,
    wifiOnly: Boolean,
    isUpdatingEngine: Boolean,
    strings: SfidmStrings,
    onSpeedLimitChange: (Long) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onUpdateEngine: () -> Unit,
    onThemeSelect: (AppTheme) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = strings.settingsTitle,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        // Speed Limiter Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.speedLimitLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = appTheme.accent
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SpeedLimitOption.entries) { opt ->
                        val selected = speedLimitBytes == opt.bytesPerSec
                        Surface(
                            onClick = { onSpeedLimitChange(opt.bytesPerSec) },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) appTheme.accent else appTheme.surfaceElevated,
                            border = BorderStroke(1.dp, if (selected) appTheme.accent else appTheme.border)
                        ) {
                            Text(
                                text = if (currentLang == AppLanguage.BN) opt.labelBn else opt.labelEn,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) appTheme.onAccent else Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Wi-Fi Only Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.wifiOnlyLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = strings.wifiOnlySub,
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                Switch(
                    checked = wifiOnly,
                    onCheckedChange = onWifiOnlyChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = appTheme.onAccent,
                        checkedTrackColor = appTheme.accent
                    )
                )
            }
        }

        // Video Engine Direct Updater Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.videoEngineTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = strings.videoEngineSub,
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                Button(
                    enabled = !isUpdatingEngine,
                    onClick = onUpdateEngine,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appTheme.accent,
                        contentColor = appTheme.onAccent
                    )
                ) {
                    if (isUpdatingEngine) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = appTheme.onAccent)
                    } else {
                        Text(strings.updateNowBtn, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // 6 Dark Themes Selector
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = appTheme.surface,
            border = BorderStroke(1.dp, appTheme.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.chooseTheme,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = appTheme.accent
                )
                AppTheme.entries.forEach { theme ->
                    val selected = theme == appTheme
                    Surface(
                        onClick = { onThemeSelect(theme) },
                        shape = RoundedCornerShape(12.dp),
                        color = theme.bg,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) theme.accent else theme.border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(theme.accent)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (currentLang == AppLanguage.BN) theme.labelBn else theme.labelEn,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = theme.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun categoryIcon(item: DownloadItem) = when {
    item.category == FileCategory.IMAGES -> Icons.Default.Image
    item.category == FileCategory.AUDIO || (item.mode == DownloadMode.MEDIA_VIDEO && item.quality.id == "mp3") -> Icons.Default.VolumeUp
    item.category == FileCategory.VIDEOS || item.mode == DownloadMode.MEDIA_VIDEO -> Icons.Default.VideoFile
    item.category == FileCategory.ARCHIVES -> Icons.Default.FolderZip
    item.category == FileCategory.APPS -> Icons.Default.Android
    item.category == FileCategory.DOCUMENTS -> Icons.Default.Description
    else -> Icons.Default.InsertDriveFile
}

private fun readClipboardUrl(context: Context): String {
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) text else ""
    } catch (_: Exception) {
        ""
    }
}

private fun formatClockTime(millis: Long): String {
    if (millis <= 0L) return ""
    val fmt = SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault())
    return fmt.format(Date(millis))
}

private fun openDownloadedFile(context: Context, item: DownloadItem, errorMsg: String) {
    try {
        val file = File(item.filePath)
        if (!file.exists()) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, item.fileName))
    } catch (_: Exception) {
        Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
    }
}
