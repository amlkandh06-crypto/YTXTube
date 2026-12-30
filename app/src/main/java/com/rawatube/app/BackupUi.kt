package com.rawatube.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The two rows that export and restore the app's data, and the file picker behind them.
 *
 * The picker is the system one (Storage Access Framework), so the file goes where the user says:
 * Drive, a USB stick, Downloads. Nothing is written to a shared folder behind their back, and no
 * storage permission is needed on any Android version.
 */
@Composable
fun BackupSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = Backup.export(context)
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("could not open the file")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
            }
            busy = false
            status = result.fold(
                onSuccess = { I18n.t("backup_saved", "Backup saved") },
                onFailure = { I18n.t("backup_failed", "Could not finish") + ": " + (it.message ?: "") },
            )
        }
    }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("could not open the file")
                    val text = input.bufferedReader().use { it.readText() }
                    Backup.restore(context, text)
                }
            }
            busy = false
            status = result.fold(
                onSuccess = { report ->
                    if (!report.ok) {
                        I18n.t("backup_failed", "Could not finish") + ": " + (report.error ?: "")
                    } else {
                        I18n.t("backup_restored", "Restored") + ": " +
                            report.stores + " · " + I18n.t("backup_channels", "new channels") + " " + report.subscriptionsAdded
                    }
                },
                onFailure = { I18n.t("backup_failed", "Could not finish") + ": " + (it.message ?: "") },
            )
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        BackupRow(
            title = I18n.t("backup_export", "Export data"),
            subtitle = I18n.t("backup_export_sub", "Save subscriptions, playlists, history and settings to one file you keep"),
            enabled = !busy,
            onClick = { runCatching { saveFile.launch(Backup.fileName()) } },
        )
        BackupRow(
            title = I18n.t("backup_import", "Import data"),
            subtitle = I18n.t("backup_import_sub", "Restore from a backup file"),
            enabled = !busy,
            onClick = { runCatching { pickFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
        )
        status?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                text = it,
                fontSize = TextSize.Secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun BackupRow(title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Corners.Chip))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.Medium,
                fontSize = TextSize.Body,
                color = if (enabled) c.onSurface else c.onSurface.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontSize = TextSize.Secondary,
                color = c.onSurfaceVariant,
            )
        }
    }
}
