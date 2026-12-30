package com.rawatube.app

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualitySheet(video: VideoItem, onDownloadStarted: ((String) -> Unit)? = null, onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    var options by remember(video.id) { mutableStateOf<List<DownloadOption>?>(null) }
    var error by remember(video.id) { mutableStateOf<String?>(null) }
    var selected by remember(video.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(video.id) {
        runCatching { Downloads.options(video.id) }
            .onSuccess { list ->
                options = list
                // Highest available by default: a 4K video should offer 4K, not 720p.
                selected = list.firstOrNull()?.height
            }
            .onFailure { error = it.message ?: I18n.t("ui_qualities_failed", "Could not load the available qualities") }
        // HDR renditions are merged in the background after the first call; pick them up
        // without ever making the sheet wait for them.
        kotlinx.coroutines.delay(2_800)
        if (error != null) return@LaunchedEffect
        runCatching { Downloads.options(video.id) }.onSuccess { list ->
            val current = options ?: return@onSuccess
            if (list.size > current.size) {
                val keep = selected
                options = list
                if (keep == null || list.none { it.height == keep }) selected = list.firstOrNull()?.height
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(I18n.t("ui_download_video", "Download video"),
                fontFamily = RoundedHeavy,
                fontWeight = FontWeight.Bold,
                fontSize = TextSize.CardTitle,
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(video.thumbnail, Modifier.size(width = 112.dp, height = 63.dp), radius = 12, videoId = video.id)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        video.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = TextSize.Body,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        video.channel,
                        color = c.onSurfaceVariant,
                        fontSize = TextSize.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            val failure = error
            val loaded = options
            when {
                failure != null -> Text(
                    failure,
                    color = c.error,
                    fontSize = TextSize.Body,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
                loaded == null -> Box(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                }
                loaded.isEmpty() -> Text(I18n.t("ui_this_video_has_no_downloadable_qualities", "This video has no downloadable qualities."),
                    color = c.onSurfaceVariant,
                    fontSize = TextSize.Body,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        loaded.forEach { option ->
                            QualityChoiceRow(option, selected == option.height) { selected = option.height }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    val choice = loaded.firstOrNull { it.height == selected }
                    Button(
                        onClick = {
                            if (choice != null) {
                                // Ask for the legacy storage permission before the first
                                // publish on API <= 28, otherwise the file never leaves
                                // private storage and stays invisible to a file manager.
                                (context as? MainActivity)?.ensureLegacyStoragePermission()
                                val added = Downloads.enqueue(video, choice)
                                onDownloadStarted?.invoke(
                                    if (added) {
                                        String.format(
                                            java.util.Locale.US,
                                            I18n.t("ui_downloading_notice", "Downloading %s • %s"),
                                            choice.label,
                                            video.title,
                                        )
                                    } else {
                                        I18n.t("ui_already_downloaded", "Already in downloads")
                                    },
                                )
                                onDismiss()
                            }
                        },
                        enabled = choice != null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (choice == null) "Download" else "Download ${choice.label}${sizeSuffix(choice.estimatedBytes)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = TextSize.Body,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityChoiceRow(option: DownloadOption, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .clip(RoundedCornerShape(Corners.Chip))
            .background(if (selected) c.primaryContainer.copy(alpha = 0.55f) else c.surfaceContainerHigh.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) c.primary else c.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(option.label, fontWeight = FontWeight.Bold, fontSize = TextSize.Body)
            val subtitle = buildString {
                qualityTag(option.height)?.let { append(it) }
                if (option.estimatedBytes > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(formatBytes(option.estimatedBytes))
                }
                if (isNotEmpty()) append(" · ")
                append(option.containerLabel)
                append(if (option.needsMux) " · video + audio" else " · with audio")
            }
            Text(subtitle, color = c.onSurfaceVariant, fontSize = TextSize.Secondary)
        }
    }
    Spacer(Modifier.height(6.dp))
}


@Composable
fun DownloadsScreen(
    contentPadding: PaddingValues,
    onOpen: (VideoItem) -> Unit,
    onOpenMusic: (VideoItem) -> Unit,
    onBrowse: () -> Unit,
    onBrowseMusic: () -> Unit,
    onSearch: () -> Unit,
    onAccount: () -> Unit,
    scrollToTop: Int = 0,
) {
    val tasks = Downloads.tasks


    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    val videos = tasks.filter { it.height > 0 }
    val music = tasks.filter { it.height == 0 }
    val shown = if (section == 0) videos else music
    CollapsingHeaderLayout(
        resetKey = scrollToTop to listOf(tasks.size, tasks.count { it.status == DownloadStatus.Complete }),
        header = { ScreenHeader(title = I18n.t("downloads", "Downloads")) { HeaderActions(onSearch, onAccount) } },
    ) { top ->
        LazyColumn(contentPadding = contentPadding.withTop(top)) {
            item(key = "sections") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DownloadSectionPill("Videos", videos.size, section == 0) { section = 0 }
                    DownloadSectionPill("Music", music.size, section == 1) { section = 1 }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(top = 28.dp)) {
                        EmptyState(
                            icon = if (section == 0) Icons.Rounded.Download else Icons.Rounded.MusicNote,
                            title = if (section == 0) I18n.t("ui_no_videos_downloaded", "No videos downloaded yet") else I18n.t("ui_no_music_downloaded", "No music downloaded yet"),
                            body = if (section == 0) {
                                I18n.t("ui_downloads_body_videos", "Videos you download are saved here and play without a connection.")
                            } else {
                                I18n.t("ui_downloads_body_music", "Songs you download from Music are saved here for offline listening.")
                            },
                            action = {
                                PillButton(
                                    if (section == 0) I18n.t("ui_browse_videos", "Browse videos") else I18n.t("ui_browse_music", "Browse music"),
                                    if (section == 0) onBrowse else onBrowseMusic,
                                )
                            },
                        )
                    }
                }
            } else {
                val active = shown.filter { it.status != DownloadStatus.Complete }
                val finished = shown.filter { it.status == DownloadStatus.Complete }
                if (active.isNotEmpty()) {
                    item(key = "activeTitle") { SectionTitle("Downloading") }
                    items(active, key = { "a-" + it.key }) { task ->
                        DownloadRow(task, onOpen = null)
                    }
                }
                if (finished.isNotEmpty()) {
                    item(key = "doneTitle") { SectionTitle(if (section == 0) "Videos" else "Music") }
                    items(finished, key = { "d-" + it.key }) { task ->
                        DownloadRow(
                            task,
                            onOpen = {
                                if (section == 0) onOpen(task.toVideoItem())
                                else onOpenMusic(task.toVideoItem())
                            },
                        )
                    }
                    item(key = "footer") { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DownloadSectionPill(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) c.primary else c.surfaceContainerHigh)
            .pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (selected) c.onPrimary else c.onSurface,
            fontSize = TextSize.Body,
            fontWeight = FontWeight.Bold,
        )
        if (count > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                count.toString(),
                color = if (selected) c.onPrimary.copy(alpha = 0.8f) else c.onSurfaceVariant,
                fontSize = TextSize.Caption,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DownloadRow(task: DownloadTask, onOpen: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    var menu by remember(task.key) { mutableStateOf(false) }
    val running = task.status == DownloadStatus.Downloading || task.status == DownloadStatus.Queued ||
        task.status == DownloadStatus.Processing

    Column(
        Modifier
            .fillMaxWidth()
            .pressable(enabled = onOpen != null, pressedScale = 0.985f) { onOpen?.invoke() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box {
                Thumbnail(
                    task.thumbFile?.let { "file://$it" } ?: task.thumbnail,
                    Modifier.size(width = 132.dp, height = 74.dp),
                    radius = 12,
                    videoId = task.videoId,
                )
                DurationPill(task.durationSec, Modifier.align(Alignment.BottomEnd).padding(5.dp), small = true)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = TextSize.Body,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (task.height > 0) {
                        "${task.channel} · ${task.height}p${if (task.hdr) " HDR" else ""}"
                    } else {
                        "${task.channel} · Audio"
                    },
                    color = c.onSurfaceVariant,
                    fontSize = TextSize.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    statusText(task),
                    color = if (task.status == DownloadStatus.Failed) c.error else c.onSurfaceVariant,
                    fontSize = TextSize.Secondary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MoreVert, I18n.t("ui_more_options", "More options"), tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    when (task.status) {
                        DownloadStatus.Downloading, DownloadStatus.Queued, DownloadStatus.Processing -> DropdownMenuItem(
                            text = { Text(I18n.t("ui_pause", "Pause")) },
                            onClick = { menu = false; Downloads.pause(task) },
                        )
                        DownloadStatus.Paused, DownloadStatus.Failed -> DropdownMenuItem(
                            text = { Text(I18n.t("ui_resume", "Resume")) },
                            onClick = { menu = false; Downloads.resume(task) },
                        )
                        DownloadStatus.Complete -> DropdownMenuItem(
                            text = { Text(I18n.t("ui_play_offline", "Play offline")) },
                            onClick = { menu = false; onOpen?.invoke() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(I18n.t("ui_delete", "Delete"), color = c.error) },
                        onClick = { menu = false; Downloads.remove(task) },
                    )
                }
            }
        }

        if (running || task.status == DownloadStatus.Paused || task.status == DownloadStatus.Failed) {
            Spacer(Modifier.height(8.dp))
            // The bar used to snap to every reported percentage. It eases to it instead, so a
            // download reads as steady progress rather than a series of jumps.
            val shownProgress by animateFloatAsState(
                targetValue = task.progress,
                animationSpec = motion(tween(320, easing = Motion.Emphasized)),
                label = "downloadProgress",
            )
            LinearProgressIndicator(
                progress = { shownProgress },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                color = if (task.status == DownloadStatus.Failed) c.error else c.primary,
                trackColor = c.onSurfaceVariant.copy(alpha = 0.18f),
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    progressText(task),
                    color = c.onSurfaceVariant,
                    fontSize = TextSize.Caption,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    when (task.status) {
                        DownloadStatus.Downloading -> "Downloading"
                        DownloadStatus.Queued -> "Waiting"
                        DownloadStatus.Processing -> "Finishing"
                        DownloadStatus.Paused -> "Paused"
                        DownloadStatus.Failed -> "Failed"
                        DownloadStatus.Complete -> "Downloaded"
                    },
                    color = c.onSurfaceVariant,
                    fontSize = TextSize.Caption,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun statusText(task: DownloadTask): String = when (task.status) {
    // No stat() on the file here: this runs on every rebuild of the row, and the task already
    // knows how many bytes it wrote.
    DownloadStatus.Complete -> "Downloaded · ${formatBytes(if (task.total > 0) task.total else task.lengthBytes)}"
    DownloadStatus.Downloading -> "Downloading ${(task.progress * 100).toInt()}%"
    DownloadStatus.Processing -> I18n.t("ui_combining", "Combining video and audio…")
    DownloadStatus.Queued -> I18n.t("ui_waiting_download", "Waiting to download")
    DownloadStatus.Paused -> "Paused · ${formatBytes(task.downloaded)} downloaded"
    DownloadStatus.Failed -> task.error ?: I18n.t("ui_download_failed", "Download failed")
}

private fun progressText(task: DownloadTask): String {
    val total = task.total
    return if (total > 0) {
        "${formatBytes(task.downloaded)} of ${formatBytes(total)}"
    } else {
        formatBytes(task.downloaded)
    }
}

private fun qualityTag(height: Int): String? = when {
    height >= 2160 -> "4K"
    height >= 1440 -> "2K"
    height >= 1080 -> I18n.t("ui_full_hd", "Full HD")
    height >= 720 -> "HD"
    height <= 240 -> I18n.t("ui_data_saver", "Data saver")
    else -> null
}

private fun sizeSuffix(bytes: Long): String =
    if (bytes > 0) " · ${formatBytes(bytes)}" else ""

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
        mb >= 10 -> String.format(Locale.US, "%.0f MB", mb)
        mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }
}

/**
 * Asked before a download runs over mobile data. The queue used to start on whatever
 * connection was there and spend the user's data without a word.
 */
@Composable
fun MobileDataDownloadDialog(
    title: String,
    onAllow: (remember: Boolean) -> Unit,
    onDecline: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var remember by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDecline) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Corners.Sheet))
                .background(c.surfaceContainerHighest)
                .padding(22.dp),
        ) {
            Text(
                I18n.t("download_mobile_data_title", "Download over mobile data?"),
                fontFamily = RoundedHeavy,
                fontWeight = FontWeight.ExtraBold,
                fontSize = TextSize.CardTitle,
                color = c.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                fontSize = TextSize.Body,
                color = c.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                I18n.t(
                    "download_mobile_data_body",
                    "You're on mobile data. This download will use your data allowance.",
                ),
                fontSize = TextSize.Secondary,
                lineHeight = 18.sp,
                color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = remember, onCheckedChange = { remember = it })
                Spacer(Modifier.width(8.dp))
                Text(
                    I18n.t("download_mobile_data_remember", "Always allow on mobile data"),
                    fontSize = TextSize.Body,
                    color = c.onSurface,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    I18n.t("cancel", "Cancel"),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = TextSize.Body,
                    color = c.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Corners.Chip))
                        .pressable(onClick = onDecline)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    I18n.t("download_anyway", "Download anyway"),
                    fontWeight = FontWeight.Bold,
                    fontSize = TextSize.Body,
                    color = c.onPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Corners.Chip))
                        .background(c.primary)
                        .pressable(onClick = { onAllow(remember) })
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}
