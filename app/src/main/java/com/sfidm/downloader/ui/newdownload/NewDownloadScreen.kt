package com.sfidm.downloader.ui.newdownload

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sfidm.downloader.engine.DownloadManager
import com.sfidm.downloader.engine.MediaVideoDownloader
import com.sfidm.downloader.model.DownloadMode
import com.sfidm.downloader.model.FileCategory
import com.sfidm.downloader.model.MediaQuality
import com.sfidm.downloader.model.SpeedLimitOption
import com.sfidm.downloader.ui.strings.AppLanguage
import com.sfidm.downloader.ui.strings.SfidmStrings
import com.sfidm.downloader.ui.theme.AppTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NewDownloadScreen(
    initialUrl: String,
    initialMode: DownloadMode?,
    initialVault: Boolean,
    appTheme: AppTheme,
    currentLang: AppLanguage,
    strings: SfidmStrings,
    onBack: () -> Unit,
    onSubmit: (
        url: String,
        customName: String,
        mode: DownloadMode,
        quality: MediaQuality,
        threads: Int,
        isVault: Boolean,
        scheduledMillis: Long,
        preferredCategory: FileCategory?,
        startImmediately: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf(initialUrl) }
    var customName by remember { mutableStateOf("") }
    var mode by remember {
        mutableStateOf(
            initialMode ?: if (initialUrl.isNotBlank() && MediaVideoDownloader.isLikelyMediaPage(initialUrl)) {
                DownloadMode.MEDIA_VIDEO
            } else if (initialUrl.isNotBlank()) {
                DownloadMode.DIRECT_FILE
            } else {
                DownloadMode.MEDIA_VIDEO
            }
        )
    }
    var selectedQuality by remember { mutableStateOf(MediaQuality.HD_1080) }
    var threadCount by remember { mutableIntStateOf(8) }
    var manualCategory by remember { mutableStateOf<FileCategory?>(null) }
    var showFolderMenu by remember { mutableStateOf(false) }

    var scheduleEnabled by remember { mutableStateOf(false) }
    var scheduledMillis by remember {
        mutableLongStateOf(
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 2)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }.timeInMillis
        )
    }

    val globalSpeedLimit by DownloadManager.speedLimitBytes.collectAsState()
    var speedLimitEnabled by remember { mutableStateOf(globalSpeedLimit > 0L) }
    var selectedSpeedOption by remember {
        mutableStateOf(
            if (globalSpeedLimit > 0L) SpeedLimitOption.fromBytes(globalSpeedLimit) else SpeedLimitOption.MB_5
        )
    }

    var saveToVault by remember { mutableStateOf(initialVault) }

    val derivedTitle = remember(url, customName, mode) {
        when {
            customName.isNotBlank() -> customName
            url.isNotBlank() -> {
                val clean = url.trim().substringBefore("?").substringBefore("#")
                val tail = clean.substringAfterLast("/")
                if (tail.isNotBlank() && tail.contains(".")) {
                    tail
                } else {
                    val host = url.substringAfter("://").substringBefore("/").removePrefix("www.").removePrefix("m.")
                    if (host.isNotBlank()) "Media (${host})" else "Cinematic_Media.mp4"
                }
            }
            else -> "Paste URL to detect media"
        }
    }

    val effectiveCategory = remember(manualCategory, derivedTitle, mode, selectedQuality) {
        manualCategory ?: FileCategory.detect(derivedTitle, mode, selectedQuality)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(appTheme.bg)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Centered Title ("New Download")
            Text(
                text = strings.newDownloadTitle,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            // URL Input Field
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    if (it.startsWith("http", true)) {
                        mode = if (MediaVideoDownloader.isLikelyMediaPage(it)) {
                            DownloadMode.MEDIA_VIDEO
                        } else {
                            DownloadMode.DIRECT_FILE
                        }
                    }
                },
                placeholder = { Text(strings.pasteUrlHint, fontSize = 13.sp, color = Color(0xFF94A3B8)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appTheme.surface,
                    unfocusedContainerColor = appTheme.surface,
                    focusedBorderColor = appTheme.accent,
                    unfocusedBorderColor = appTheme.border
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (url.isNotEmpty()) {
                            IconButton(onClick = { url = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8))
                            }
                        }
                        IconButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val pasted = cb?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                            if (pasted.isNotBlank()) {
                                url = pasted
                                mode = if (MediaVideoDownloader.isLikelyMediaPage(pasted)) {
                                    DownloadMode.MEDIA_VIDEO
                                } else {
                                    DownloadMode.DIRECT_FILE
                                }
                            }
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = appTheme.accent)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // 1. Detected Media Preview Card (matches 1000067614.jpg)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = appTheme.surface,
                border = BorderStroke(1.dp, appTheme.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = strings.detectedMediaPreview,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Thumbnail Box with Play Button
                        Box(
                            modifier = Modifier
                                .width(106.dp)
                                .height(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF1E1B4B),
                                            Color(0xFF0E7490),
                                            Color(0xFF831843)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (mode == DownloadMode.MEDIA_VIDEO) Icons.Default.PlayArrow else Icons.Default.InsertDriveFile,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = derivedTitle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (mode == DownloadMode.MEDIA_VIDEO) {
                                    if (currentLang == AppLanguage.BN) selectedQuality.labelBn else selectedQuality.labelEn
                                } else {
                                    "${threadCount}x Multi-Thread"
                                },
                                fontSize = 12.sp,
                                color = Color(0xFF94A3B8)
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${strings.sourceWebLabel}  •  ",
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appTheme.surfaceElevated,
                                    border = BorderStroke(1.dp, appTheme.border)
                                ) {
                                    Text(
                                        text = if (url.isNotBlank()) strings.statusDetectedLabel else strings.statusReadyLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appTheme.accent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        placeholder = { Text(strings.customFileNameHint, fontSize = 12.sp, color = Color(0xFF64748B)) },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    )
                }
            }

            // 2. Quality & Format Section (matches 1000067614.jpg)
            Text(
                text = strings.qualityAndFormat,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MediaQuality.entries) { q ->
                    val isSelected = (mode == DownloadMode.MEDIA_VIDEO && selectedQuality == q)
                    GlowPillButton(
                        text = if (currentLang == AppLanguage.BN) q.labelBn else q.labelEn,
                        selected = isSelected,
                        appTheme = appTheme,
                        onClick = {
                            mode = DownloadMode.MEDIA_VIDEO
                            selectedQuality = q
                        }
                    )
                }
                item {
                    val isDirect = (mode == DownloadMode.DIRECT_FILE)
                    GlowPillButton(
                        text = strings.directFileModeLabel,
                        selected = isDirect,
                        appTheme = appTheme,
                        onClick = { mode = DownloadMode.DIRECT_FILE }
                    )
                }
            }

            // 3. Advanced Settings Card (matches 1000067614.jpg)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = appTheme.surface,
                border = BorderStroke(1.dp, appTheme.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.advancedSettings,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    // Multi-Thread Connections + Slider (1 - 16 Threads)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.multiThreadConnections,
                            fontSize = 13.sp,
                            color = Color(0xFFE2E8F0)
                        )
                        Text(
                            text = "$threadCount ${strings.threadsSuffix}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = appTheme.accent
                        )
                    }

                    Slider(
                        value = threadCount.toFloat(),
                        onValueChange = { threadCount = it.roundToInt().coerceIn(1, 16) },
                        valueRange = 1f..16f,
                        steps = 14,
                        colors = SliderDefaults.colors(
                            thumbColor = appTheme.accent,
                            activeTrackColor = appTheme.accent,
                            inactiveTrackColor = appTheme.surfaceElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "(1 - 16 ${strings.threadsSuffix})",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Save to Folder Selector
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showFolderMenu = true }
                                .padding(vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.saveToFolder,
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                val folderDisplay = if (manualCategory == null) {
                                    "${strings.autoFolderPrefix} /SFIDM/${effectiveCategory.folderName}"
                                } else {
                                    "/SFIDM/${manualCategory!!.folderName}"
                                }
                                Text(
                                    text = folderDisplay,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8)
                            )
                        }

                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("${strings.autoFolderPrefix} /SFIDM/${effectiveCategory.folderName}") },
                                onClick = {
                                    manualCategory = null
                                    showFolderMenu = false
                                }
                            )
                            FileCategory.entries.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text("/SFIDM/${cat.folderName}") },
                                    onClick = {
                                        manualCategory = cat
                                        showFolderMenu = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = appTheme.border.copy(alpha = 0.6f))

                    // Schedule Download Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.scheduleDownload,
                            fontSize = 14.sp,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = scheduleEnabled,
                            onCheckedChange = { scheduleEnabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = appTheme.onAccent,
                                checkedTrackColor = appTheme.accent
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                scheduleEnabled = true
                                scheduledMillis += 15 * 60 * 1000L
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = appTheme.surfaceElevated,
                            border = BorderStroke(1.dp, appTheme.border)
                        ) {
                            Text(
                                text = formatShortClock(scheduledMillis),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Speed Limit Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.speedLimit,
                            fontSize = 14.sp,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = speedLimitEnabled,
                            onCheckedChange = { enabled ->
                                speedLimitEnabled = enabled
                                DownloadManager.setSpeedLimit(
                                    if (enabled) selectedSpeedOption.bytesPerSec else 0L
                                )
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = appTheme.onAccent,
                                checkedTrackColor = appTheme.accent
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                speedLimitEnabled = true
                                val speedChoices = listOf(
                                    SpeedLimitOption.MB_5,
                                    SpeedLimitOption.MB_2,
                                    SpeedLimitOption.MB_1,
                                    SpeedLimitOption.KB_512
                                )
                                val nextIdx = (speedChoices.indexOf(selectedSpeedOption) + 1) % speedChoices.size
                                selectedSpeedOption = speedChoices[nextIdx]
                                DownloadManager.setSpeedLimit(selectedSpeedOption.bytesPerSec)
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = appTheme.surfaceElevated,
                            border = BorderStroke(1.dp, appTheme.border)
                        ) {
                            Text(
                                text = selectedSpeedOption.labelEn,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Save to Private Vault Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.saveToPrivateVault,
                            fontSize = 14.sp,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = saveToVault,
                            onCheckedChange = { saveToVault = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = appTheme.onAccent,
                                checkedTrackColor = appTheme.accent
                            )
                        )
                    }
                }
            }
        }

        // Bottom Dual Pill Action Bar ("Queue" | "Start Download" — matches 1000067614.jpg)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(appTheme.bg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val trigger = if (scheduleEnabled) scheduledMillis else 0L
                    onSubmit(
                        url.trim(),
                        customName.trim(),
                        mode,
                        selectedQuality,
                        threadCount,
                        saveToVault,
                        trigger,
                        manualCategory,
                        false
                    )
                },
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.5.dp, appTheme.accent),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(
                    text = strings.queueBtn,
                    color = appTheme.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Button(
                onClick = {
                    val trigger = if (scheduleEnabled) scheduledMillis else 0L
                    onSubmit(
                        url.trim(),
                        customName.trim(),
                        mode,
                        selectedQuality,
                        threadCount,
                        saveToVault,
                        trigger,
                        manualCategory,
                        true
                    )
                },
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = appTheme.accent,
                    contentColor = appTheme.onAccent
                ),
                modifier = Modifier
                    .weight(1.25f)
                    .height(48.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(26.dp),
                        ambientColor = appTheme.accent,
                        spotColor = appTheme.accent
                    )
            ) {
                Text(
                    text = strings.startDownloadBtn,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun GlowPillButton(
    text: String,
    selected: Boolean,
    appTheme: AppTheme,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (selected) appTheme.accent else appTheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) appTheme.accent else appTheme.border
        ),
        modifier = if (selected) {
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
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) appTheme.onAccent else Color(0xFFE2E8F0),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}

private fun formatShortClock(millis: Long): String {
    val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
    return fmt.format(Date(millis))
}
