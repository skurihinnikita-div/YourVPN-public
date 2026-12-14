package org.olcbox.app.ui.features.home.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenAppBar(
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
    val s = org.olcbox.app.ui.i18n.LocalStrings.current
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = "your_vpn",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        navigationIcon = {
            if (showAppSettingsButton) {
                IconButton(onClick = onAppSettingsClick) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = s.cdApplicationSettings,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                IconButton(onClick = onHistoryClick) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = s.cdHistory,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        actions = {
            if (showSplitTunnelingButton) {
                IconButton(onClick = onSplitTunnelingClick) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = s.cdSplitTunneling,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(onClick = onAddClick) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = s.cdAddConfiguration,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            BadgedBox(
                badge = {
                    if (notifications.isNotEmpty()) {
                        Badge { Text(notifications.size.toString()) }
                    }
                }
            ) {
                IconButton(onClick = { notificationsExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = s.cdNotifications,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            DropdownMenu(
                expanded = notificationsExpanded,
                onDismissRequest = { notificationsExpanded = false }
            ) {
                if (notifications.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(s.noNotifications) },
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
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        notification.subtitle?.let { subtitle ->
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(imageVector = iconFor(notification.kind), contentDescription = null)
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
    )
}

private fun iconFor(kind: HomeNotificationKind): ImageVector = when (kind) {
    HomeNotificationKind.Update -> Icons.Outlined.SystemUpdate
    HomeNotificationKind.Battery -> Icons.Outlined.BatteryAlert
    HomeNotificationKind.Subscription -> Icons.Outlined.Schedule
    HomeNotificationKind.Announcement -> Icons.Outlined.Campaign
}
