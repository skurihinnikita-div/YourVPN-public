package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.olcbox.app.ui.features.home.components.HomeNotification
import org.olcbox.app.ui.features.home.components.HomeNotificationKind
import org.olcbox.app.ui.i18n.LocalStrings

/**
 * Верхняя панель главного экрана в неоновом стиле: слева — настройки (или история, если настройки
 * недоступны), по центру — название приложения, справа — добавление сервера, опционально
 * split-tunneling и уведомления (существующий функционал сохранён, меняется только оформление).
 */
@Composable
internal fun NeonTopBar(
    onHistoryClick: () -> Unit = {},
    showAppSettingsButton: Boolean = false,
    onAppSettingsClick: () -> Unit = {},
    showSplitTunnelingButton: Boolean = false,
    onSplitTunnelingClick: () -> Unit = {},
    onAddClick: () -> Unit = {},
    notifications: List<HomeNotification> = emptyList(),
    onNotificationClick: (HomeNotification) -> Unit = {}
) {
    var notificationsExpanded by remember { mutableStateOf(false) }
    val s = LocalStrings.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(NeonPalette.Background)
    ) {
        Row(modifier = Modifier.align(Alignment.CenterStart)) {
            IconButton(onClick = if (showAppSettingsButton) onAppSettingsClick else onHistoryClick) {
                Icon(
                    imageVector = if (showAppSettingsButton) Icons.Outlined.Settings else Icons.Outlined.History,
                    contentDescription = if (showAppSettingsButton) s.cdApplicationSettings else s.cdHistory,
                    tint = NeonPalette.TextPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Text(
            text = "your_vpn",
            color = NeonPalette.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Center)
        )

        Row(modifier = Modifier.align(Alignment.CenterEnd)) {
            if (showSplitTunnelingButton) {
                IconButton(onClick = onSplitTunnelingClick) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = s.cdSplitTunneling,
                        tint = NeonPalette.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            IconButton(onClick = onAddClick) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = s.cdAddConfiguration,
                    tint = NeonPalette.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }
            BadgedBox(
                badge = {
                    if (notifications.isNotEmpty()) {
                        Badge(containerColor = NeonPalette.AccentBright) {
                            Text(notifications.size.toString())
                        }
                    }
                }
            ) {
                IconButton(onClick = { notificationsExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = s.cdNotifications,
                        tint = NeonPalette.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = notificationsExpanded,
                onDismissRequest = { notificationsExpanded = false },
                containerColor = NeonPalette.Surface
            ) {
                if (notifications.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(s.noNotifications, color = NeonPalette.TextSecondary) },
                        enabled = false,
                        onClick = {}
                    )
                } else {
                    notifications.forEach { notification ->
                        key(notification.id) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = notification.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NeonPalette.TextPrimary
                                        )
                                        notification.subtitle?.let { subtitle ->
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = NeonPalette.TextSecondary
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    notificationsExpanded = false
                                    onNotificationClick(notification)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
