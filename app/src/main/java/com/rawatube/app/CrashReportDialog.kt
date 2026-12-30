package com.rawatube.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * Shown once, on the first launch after a crash: the app had no record of a crash at all,
 * so "it closes by itself" could not be answered. The log is written to app-private storage
 * (see CrashLog) and this is the only way out of the sandbox, so it offers to share it.
 */
@Composable
fun CrashReportDialog(report: String, onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Corners.Sheet))
                .background(c.surfaceContainerHighest)
                .padding(22.dp),
        ) {
            Text(
                I18n.t("crash_title", "The app closed unexpectedly last time"),
                fontFamily = RoundedHeavy,
                fontWeight = FontWeight.ExtraBold,
                fontSize = TextSize.CardTitle,
                color = c.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                I18n.t(
                    "crash_body",
                    "A crash log was saved on this device. You can send it so the cause can be fixed. Nothing is sent unless you choose to send it.",
                ),
                fontSize = TextSize.Body,
                lineHeight = 20.sp,
                color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    I18n.t("crash_dismiss", "Not now"),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = TextSize.Body,
                    color = c.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Corners.Chip))
                        .pressable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    I18n.t("crash_send", "Send the log"),
                    fontWeight = FontWeight.Bold,
                    fontSize = TextSize.Body,
                    color = c.onPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(Corners.Chip))
                        .background(c.primary)
                        .pressable {
                            runCatching {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "RawaTube crash log")
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                context.startActivity(Intent.createChooser(send, null))
                            }
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}
