package com.gifted.mediapulse.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.BuildConfig
import com.gifted.mediapulse.data.local.AppSettings
import com.gifted.mediapulse.data.local.AppThemeMode
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.ui.components.formatBytes
import com.gifted.mediapulse.ui.viewmodel.AppUpdateUiState

private data class DeveloperContact(
    val label: String,
    val displayText: String,
    val url: String,
    val testTag: String,
)

/** Developer contact links, shown first in the contact section. */
private val DEVELOPER_CONTACTS = listOf(
    DeveloperContact(
        label = "GitHub",
        displayText = "mauricegift",
        url = "https://github.com/mauricegift",
        testTag = "settings_contact_github",
    ),
    DeveloperContact(
        label = "Telegram",
        displayText = "mauricegift",
        url = "https://t.me/mauricegift",
        testTag = "settings_contact_telegram",
    ),
    DeveloperContact(
        label = "WhatsApp",
        displayText = "Updates Channel",
        url = "https://whatsapp.com/channel/0029VbCpYtZLtOj5LDuj7Q1p",
        testTag = "settings_contact_whatsapp",
    ),
    DeveloperContact(
        label = "TikTok",
        displayText = "Gifted Solstice",
        url = "https://www.tiktok.com/@gifted.solstice",
        testTag = "settings_contact_tiktok",
    ),
    DeveloperContact(
        label = "YouTube",
        displayText = "Gifted Solstice",
        url = "https://youtube.com/@giftedsolstice?si=DnV4u4fdWBZ2Z9Ug",
        testTag = "settings_contact_youtube",
    ),
)

@Composable
fun SettingsScreen(
    settings: AppSettings,
    downloadedTracks: List<AudioTrack>,
    updateState: AppUpdateUiState,
    bottomInsetPadding: Int,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleDirectStreamBuffer: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onDownloadUpdate: () -> Unit = onOpenUpdateDialog,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val totalStorageBytes = remember(downloadedTracks) {
        downloadedTracks.sumOf { it.fileSizeBytes }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = (24 + bottomInsetPadding).dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "settings_title") {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }

            // Theme Mode Switcher (Device / Light / Dark)
            item(key = "theme_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Appearance",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeOptionPill(
                                label = "Device",
                                icon = Icons.Rounded.BrightnessAuto,
                                selected = settings.themeMode == AppThemeMode.SYSTEM,
                                onClick = { onSelectThemeMode(AppThemeMode.SYSTEM) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_system"),
                            )
                            ThemeOptionPill(
                                label = "Light",
                                icon = Icons.Rounded.LightMode,
                                selected = settings.themeMode == AppThemeMode.LIGHT,
                                onClick = { onSelectThemeMode(AppThemeMode.LIGHT) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_light"),
                            )
                            ThemeOptionPill(
                                label = "Dark",
                                icon = Icons.Rounded.DarkMode,
                                selected = settings.themeMode == AppThemeMode.DARK,
                                onClick = { onSelectThemeMode(AppThemeMode.DARK) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_dark"),
                            )
                        }
                    }
                }
            }

            // Streaming Mode Card (Clean, no API URLs revealed)
            item(key = "streaming_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HighQuality,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fast Direct Streaming",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Stream audio buffers directly for faster playback startup with automatic fallback.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.useDirectStreamBuffer,
                            onCheckedChange = onToggleDirectStreamBuffer,
                            modifier = Modifier.testTag("settings_stream_buffer_switch"),
                        )
                    }
                }
            }

            // Offline Storage Card
            item(key = "storage_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Offline Media Cache",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${downloadedTracks.size} saved audio tracks • ${formatBytes(totalStorageBytes)} used",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // App Updates Card. Silent auto checks on app open fill
            // this in when a newer version exists: version, changelog
            // and the download action stay here even if the update
            // dialog was dismissed.
            item(key = "updates_card") {
                val availableUpdate = updateState.availableUpdate
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (availableUpdate != null) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        },
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "App Updates",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                val subtitle = updateState.statusMessage
                                    ?: "Installed: v${BuildConfig.VERSION_NAME} " +
                                    "(Build ${BuildConfig.VERSION_CODE})"
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (availableUpdate != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            } else if (availableUpdate == null) {
                                FilledTonalButton(
                                    onClick = onCheckUpdates,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("settings_check_updates_button"),
                                ) {
                                    Text("Check")
                                }
                            }
                        }

                        if (availableUpdate != null) {
                            Text(
                                text = availableUpdate.title.ifBlank {
                                    "MediaPulse ${availableUpdate.tagName}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} → " +
                                    availableUpdate.tagName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (availableUpdate.changelog.isNotEmpty()) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "What's new",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    availableUpdate.changelog.forEach { entry ->
                                        Text(
                                            text = "• $entry",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onDownloadUpdate,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_download_update_button"),
                                ) {
                                    Text("Download update")
                                }
                                TextButton(
                                    onClick = onCheckUpdates,
                                    modifier = Modifier.testTag(
                                        "settings_check_updates_button",
                                    ),
                                ) {
                                    Text("Check again")
                                }
                            }
                        }
                    }
                }
            }

            // Developer Contact Card: contact links first, in order.
            item(key = "developer_card") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_github_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Developer Contact",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        DEVELOPER_CONTACTS.forEach { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(contact.url),
                                        )
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: ActivityNotFoundException) {
                                            // No browser/app can open this link;
                                            // stay in Settings instead of crashing.
                                        } catch (_: SecurityException) {
                                            // Link blocked by the system; ignore.
                                        }
                                    }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                                    .testTag(contact.testTag),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.label,
                                        style = MaterialTheme.typography.bodyMedium
                                            .copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = contact.displayText,
                                        style = MaterialTheme.typography.bodySmall
                                            .copy(textDecoration = TextDecoration.Underline),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open ${contact.label}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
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
private fun ThemeOptionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
