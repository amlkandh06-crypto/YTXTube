package com.rawatube.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * On-device subscriptions (#45) with the import action they never had.
 *
 * LocalSubscriptions could parse a Takeout CSV from the day it was written, but nothing in
 * the app ever called importCsv, add or remove: the only reader was the feed loader, so a
 * signed-out Subscriptions tab stayed empty forever with no way to fill it.
 */
@Composable
fun SubscriptionsScreen(
    lib: LibraryData,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feed = lib.subscriptions
    var importMessage by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    // Takeout ships subscriptions.csv; some file pickers report it as text/plain, so both
    // types are accepted and the parser tolerates either.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }.orEmpty()
                    LocalSubscriptions.importCsv(text)
                }.getOrDefault(-1)
            }
            importing = false
            importMessage = when {
                added < 0 -> I18n.t("subs_import_failed", "Couldn't read that file. Export subscriptions.csv from YouTube Takeout and try again.")
                LocalSubscriptions.lastImportCapped && added == 0 ->
                    I18n.t("subs_import_full", "The list is already at its 500-channel limit. Remove a channel and import again.")
                added == 0 -> I18n.t("subs_import_none", "No new channels in that file.")
                else -> String.format(
                    java.util.Locale.US,
                    I18n.t("subs_import_done", "Added %d channels."),
                    added,
                )
            }
            if (added > 0) {
                feed.reset()
                feed.refresh()
            }
        }
    }

    fun openPicker() {
        runCatching { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) }
    }

    LaunchedEffectOnce {
        LocalSubscriptions.load()
        if (LocalSubscriptions.channels.isNotEmpty()) feed.ensureLoaded()
    }

    Box(Modifier.fillMaxSize().background(c.surface)) {
        Column(Modifier.fillMaxSize()) {
            BackScreenHeader(onBack = onBack) {
                Text(
                    I18n.t("subscriptions", "Subscriptions"),
                    modifier = Modifier.weight(1f),
                    fontFamily = RoundedHeavy,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = TextSize.ScreenTitle,
                    letterSpacing = if (LanguageSettings.isArabic) 0.sp else (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CircleAction(
                    Icons.Rounded.FileDownload,
                    I18n.t("subs_import", "Import subscriptions"),
                ) { openPicker() }
            }

            val channels = LocalSubscriptions.channels
            if (channels.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(contentPadding)) {
                    EmptyState(
                        icon = Icons.Rounded.Subscriptions,
                        title = I18n.t("no_subscriptions", "No subscriptions yet"),
                        body = I18n.t(
                            "subs_import_body",
                            "Open YouTube in a browser, download your data from Takeout, and import subscriptions.csv here. No Google account needed.",
                        ),
                        action = {
                            PillButton(
                                if (importing) I18n.t("subs_importing", "Importing…") else I18n.t("subs_import", "Import subscriptions"),
                                onClick = { openPicker() },
                                enabled = !importing,
                            )
                        },
                    )
                }
            } else {
                FeedList(
                    feed = feed,
                    contentPadding = contentPadding,
                    onOpen = onOpen,
                    header = {
                        item(key = "subs_channels") {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        I18n.t("subs_import_count", "Channels"),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = TextSize.Subtitle,
                                        color = c.onSurface,
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${channels.size}",
                                            color = c.onSurfaceVariant,
                                            fontSize = TextSize.Body,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        CircleAction(
                                            Icons.Rounded.FileDownload,
                                            I18n.t("subs_import", "Import subscriptions"),
                                        ) { openPicker() }
                                    }
                                }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(channels, key = { it.id }) { ch ->
                                        Column(
                                            Modifier
                                                .width(68.dp)
                                                // Long press removes one channel: the store had a
                                                // remove() with no caller, so a bad import could not
                                                // be corrected without wiping everything.
                                                .pressable(
                                                    onLongClick = {
                                                        LocalSubscriptions.remove(ch.id)
                                                        feed.reset()
                                                        if (LocalSubscriptions.channels.isNotEmpty()) feed.refresh()
                                                    },
                                                ) { },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            ChannelAvatar(ch.avatar, ch.name, size = 56)
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                ch.name.ifBlank { ch.id },
                                                fontSize = TextSize.Secondary,
                                                color = c.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                importMessage?.let { message ->
                                    Text(
                                        message,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        color = c.primary,
                                        fontSize = TextSize.Secondary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    },
                )
            }
        }
    }
}

/** Runs once per composition, without pulling in a LaunchedEffect(Unit) key dance. */
@Composable
private fun LaunchedEffectOnce(block: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) { block() }
}
