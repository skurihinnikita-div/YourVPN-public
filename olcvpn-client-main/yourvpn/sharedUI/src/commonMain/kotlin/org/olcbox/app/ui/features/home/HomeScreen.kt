package org.olcbox.app.ui.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.time.TimeSource
import org.olcbox.app.data.model.AppBehaviorSettings
import org.olcbox.app.data.model.CustomGroup
import org.olcbox.app.ui.features.home.components.folderMemberKey
import org.olcbox.app.ui.components.StartButton
import org.olcbox.app.ui.i18n.LocalStrings
import org.olcbox.app.ui.features.home.components.AddConfigurationSheet
import org.olcbox.app.ui.features.home.components.HomeScreenAppBar
import org.olcbox.app.ui.features.home.components.HomeNotification
import org.olcbox.app.ui.features.home.components.HomeNotificationKind
import org.olcbox.app.ui.features.home.components.locationSelectorContent
import org.olcbox.app.ui.features.home.components.subscriptionGroupKey
import org.olcbox.app.util.IsoTime
import org.olcbox.app.ui.features.home.components.LogsSheet
import org.olcbox.app.ui.features.home.components.RelayStatus
import org.olcbox.app.ui.features.locations.LocationViewModel

@OptIn(ExperimentalMaterial3Api::class, kotlin.time.ExperimentalTime::class)
@Composable
fun HomeScreen(
    viewModel: HomeScreenViewModel,
    locationViewModel: LocationViewModel,
    scrollState: LazyListState,
    onToggleClick: () -> Unit = { viewModel.ToggleVpn() },
    onImportFileRequested: () -> Unit = {},
    onImportFromClipboardRequested: (onImported: () -> Unit, onError: (String) -> Unit) -> Unit = { _, _ -> },
    onScanQrRequested: () -> Unit = {},
    onCopyConfigRequested: () -> Unit = { viewModel.onCopyFullConfigClicked() },
    onSaveLogsRequested: (onSaved: (String) -> Unit, onError: (String) -> Unit) -> Unit = { _, _ -> },
    showAppSettingsButton: Boolean = false,
    canScanQr: Boolean = false,
    onAppSettingsClick: () -> Unit = {},
    showSplitTunnelingButton: Boolean = false,
    onSplitTunnelingClick: () -> Unit = {},
    onOpenLocationSettings: (String?) -> Unit,
    onAddLocation: () -> Unit,
    confirmBeforeDelete: Boolean = true,
    /** How many locations to probe in parallel during a ping pass (the ping-speed knob). */
    pingParallelism: Int = AppBehaviorSettings.DEFAULT_PING_PARALLELISM,
    /** A newer app release is available on GitHub → show the "update app" banner above the nav bar. */
    updateAvailable: Boolean = false,
    /** Tapping the update banner's button — opens the update offer (auto/manual). */
    onUpdateClick: () -> Unit = {},
    /** ОС сообщает, что для приложения включена оптимизация батареи → пункт в колокольчике. */
    batteryOptimizationEnabled: Boolean = false,
    /** Тап по пункту про батарею — запрос на отключение оптимизации. */
    onFixBattery: () -> Unit = {},
    /** Дополнительные уведомления колокольчика (подписка, анонсы панели и т.п.). */
    extraNotifications: List<HomeNotification> = emptyList(),
    onExtraNotificationClick: (HomeNotification) -> Unit = {},
    onUnlockExperimental: () -> Unit = {},
    collapsedGroups: Set<String> = emptySet(),
    pinnedGroups: List<String> = emptyList(),
    pingSortedGroups: Set<String> = emptySet(),
    pingSortDescendingGroups: Set<String> = emptySet(),
    pinnedCustomLocations: List<String> = emptyList(),
    customLocationsPingSorted: Boolean = false,
    customLocationsPingSortDescending: Boolean = false,
    // Render the config list as a 2-column grid (app-settings toggle).
    twoColumns: Boolean = false,
    // Упрощённый режим: только подключение, три быстрых действия и дата подписки.
    simpleMode: Boolean = false,
    // Show the round "Авто = fastest" satellite button next to the connect button (app-settings toggle).
    showAutoButton: Boolean = true,
    onToggleGroupCollapsed: (String) -> Unit = {},
    onToggleGroupPinned: (String) -> Unit = {},
    onToggleGroupPingSort: (String) -> Unit = {},
    onToggleCustomLocationPinned: (String) -> Unit = {},
    onToggleCustomLocationsPingSort: () -> Unit = {},
    // Folders (user-created groups).
    customGroups: List<CustomGroup> = emptyList(),
    onCreateFolder: (name: String, memberKeys: List<String>) -> Unit = { _, _ -> },
    onRenameFolder: (id: String, name: String) -> Unit = { _, _ -> },
    onDeleteFolder: (id: String) -> Unit = {},
    onAddToFolder: (id: String, memberKeys: List<String>) -> Unit = { _, _ -> },
    onRemoveFromFolder: (memberKeys: List<String>) -> Unit = {},
    onToggleFolderPinned: (String) -> Unit = {},
    onToggleFolderCollapsed: (String) -> Unit = {},
    // Desktop wide-window layout: the locations list moves into a LEFT pane while the connect
    // controls (timer/start button) stay on the right, like Happ/Hiddify desktop.
    wideLayout: Boolean = false,
    // Extra content under the start button (e.g. the desktop proxy/tunnel mode switch).
    extraConnectContent: (@Composable () -> Unit)? = null
) {
    var isLogsSheetOpen by remember { mutableStateOf(false) }
    var isAddSheetOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    // Folder dialogs: create / rename (a small name dialog), "choose folder" target sheet, delete confirm.
    var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }
    var chooseFolderForMembers by remember { mutableStateOf<List<String>?>(null) }
    var pendingFolderDelete by remember { mutableStateOf<String?>(null) }
    val s = LocalStrings.current

    // Bulk-selection: long-press a row to enter multi-select, tick several, then delete them at once.
    val selectedIds = remember { mutableStateListOf<String>() }
    var selectionMode by remember { mutableStateOf(false) }
    fun exitSelection() { selectionMode = false; selectedIds.clear() }
    fun toggleSelected(id: String) {
        if (id in selectedIds) selectedIds.remove(id) else selectedIds.add(id)
        if (selectedIds.isEmpty()) selectionMode = false
    }
    fun startSelection(id: String) {
        selectionMode = true
        if (id !in selectedIds) selectedIds.add(id)
    }

    val state by viewModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.connectError) {
        val error = state.connectError
        if (!error.isNullOrBlank()) {
            snackbarHostState.showSnackbar(error)
            viewModel.clearConnectError()
        }
    }
    // True while an "Auto = fastest" pass (ping → pick → connect) is in flight, so the Auto button
    // shows a spinner and ignores re-taps instead of launching a second concurrent pass.
    var autoRunning by remember { mutableStateOf(false) }
    var locationSwitching by remember { mutableStateOf(false) }
    val pingsState = locationViewModel.pingsState
    val locations = locationViewModel.locations.toList()
    // Drop selected ids that no longer exist (e.g. after a delete) so the count stays accurate.
    // В LaunchedEffect, а не в теле композиции: иначе запись в snapshot-state во время композиции
    // провоцирует лишнюю рекомпозицию и может сбросить выбор при транзиентно пустом списке.
    LaunchedEffect(locations) {
        selectedIds.retainAll(locations.map { it.storageId }.toSet())
    }
    val hasSubscriptions = locations.any { !it.subscriptionUrl.isNullOrBlank() }

    val requiresSetup = !state.canStartVpn && !state.isVpnConnected && !state.isVpnLoading

    val primaryActionLabel = when {
        requiresSetup -> s.labelSetup
        state.isVpnLoading || state.isVpnConnected -> s.labelDisconnect
        else -> s.labelConnect
    }

    // Данные для карточки подписки: берём подписку выбранного сервера, иначе первую доступную.
    val subLocation = state.selectedLocation?.takeIf { !it.subscriptionUrl.isNullOrBlank() }
        ?: locations.firstOrNull { !it.subscriptionUrl.isNullOrBlank() }
    val subscription = subLocation?.metadata?.subscription
    val subIsPro = remember(subLocation, locations) {
        val key = subLocation?.subscriptionGroupKey()
        key != null && locations.any { it.subscriptionGroupKey() == key && it.config?.vkturn?.usesWdtt() == true }
    }
    val subUsed = subscription?.used?.takeIf { it.isNotBlank() }
    val subExpiresAt = subscription?.expiresAtEpochMs
    val subExpired = subExpiresAt != null && subExpiresAt <= kotlin.time.Clock.System.now().toEpochMilliseconds()
    val subExpiry = subExpiresAt?.let { s.subscriptionUntil(IsoTime.formatLocalDate(it)) }
    // Скрываем заголовки групп подписок, когда подписка одна: её представляет карточка сверху.
    val subscriptionGroupCount = locations
        .filter { !it.subscriptionUrl.isNullOrBlank() }
        .map { it.subscriptionGroupKey() }
        .distinct()
        .size
    val hideSubscriptionHeaders = subscriptionGroupCount <= 1 && customGroups.isEmpty()

    // Пинг выбранного сервера — показывается во внутреннем блоке карточки подключения.
    val selectedPingMs = (pingsState as? org.olcbox.app.ui.features.locations.PingsState.Success)
        ?.pings?.get(state.selectedLocation?.storageId)

    // Простой режим: идёт ли проверка пинга (спиннер на карточке/в пикере) и карта пингов для списка.
    val pingsLoading = pingsState is org.olcbox.app.ui.features.locations.PingsState.Loading
    val pingMapForPicker: Map<String, Int?> = when (val ps = pingsState) {
        is org.olcbox.app.ui.features.locations.PingsState.Success -> ps.pings
        is org.olcbox.app.ui.features.locations.PingsState.Loading ->
            ps.currentPings.ifEmpty { ps.lastPings.orEmpty() }
        is org.olcbox.app.ui.features.locations.PingsState.Error -> ps.lastPings.orEmpty()
        else -> emptyMap()
    }

    // --- Неоновый главный экран (ТЗ): производные значения. Только визуал — данные реальные. ---
    var neonSheetOpen by remember { mutableStateOf(false) }
    var subscriptionsRefreshing by remember { mutableStateOf(false) }
    val neonRawName = state.selectedLocation?.fullName ?: state.configData.displayName()
    val neonFallbackIcon = state.selectedLocation?.metadata?.subscription?.icon.orEmpty()
    val (neonEmoji, neonParsedName) = org.olcbox.app.util.parseEmojiAndName(neonRawName, neonFallbackIcon)
    val neonServerName = neonParsedName.ifBlank { state.configData.displayName() }
    val neonPingText = selectedPingMs?.let { "$it ms" } ?: "— ms"
    val neonProtocolPing = "${org.olcbox.app.ui.features.home.neon.neonProtocolLabel(state.configData)} · $neonPingText"

    val neonConnectState = when {
        state.connectError != null -> org.olcbox.app.ui.features.home.neon.NeonConnectState.Error
        state.isVpnConnected && state.isVpnLoading -> org.olcbox.app.ui.features.home.neon.NeonConnectState.Connecting
        state.isVpnConnected -> org.olcbox.app.ui.features.home.neon.NeonConnectState.Connected
        state.isVpnLoading -> org.olcbox.app.ui.features.home.neon.NeonConnectState.Connecting
        else -> org.olcbox.app.ui.features.home.neon.NeonConnectState.Idle
    }
    val neonStatusTitle: String = when (neonConnectState) {
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Connected -> s.notifConnected
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Connecting -> s.notifConnecting
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Disconnecting -> s.neonDisconnecting
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Error -> s.notifConnectionFailed
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Idle -> s.widgetDisconnected
    }
    // ТЗ: не показывать пользователю сырые технические исключения — детальная ошибка уходит в snackbar.
    val neonStatusSubtitle: String? = when (neonConnectState) {
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Connected -> null
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Connecting -> s.neonConnectingSubtitle
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Disconnecting -> s.neonDisconnectingSubtitle
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Error -> s.notifConnectionFailed
        org.olcbox.app.ui.features.home.neon.NeonConnectState.Idle -> s.neonTapToConnect
    }

    val neonSubscriptionState: org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState = when {
        subLocation == null -> org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Absent
        subscription == null -> org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Loading
        subExpired -> org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Expired
        subExpiresAt != null &&
            subExpiresAt - kotlin.time.Clock.System.now().toEpochMilliseconds() <= 3L * 24L * 3600L * 1000L ->
            org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.ExpiringSoon(subExpiry.orEmpty())
        else -> org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Active(subExpiry.orEmpty())
    }
    val neonSubscriptionTitle: String = when (neonSubscriptionState) {
        // Подписки нет — карточка приглашает войти в личный кабинет.
        org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Absent -> s.neonOpenCabinet
        org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Expired -> s.simpleSubscriptionExpired
        else -> s.simpleSubscriptionActive
    }
    val neonSubscriptionSubtitle: String = when (neonSubscriptionState) {
        org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Absent -> ""
        org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Expired -> s.addSubscription
        org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Loading -> "…"
        is org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.Active ->
            subExpiry ?: s.subscriptionStatusActive
        is org.olcbox.app.ui.features.home.neon.NeonSubscriptionUiState.ExpiringSoon ->
            listOf(subExpiry.orEmpty(), s.subscriptionExpiringSoon).filter { it.isNotBlank() }.joinToString(" · ")
    }
    // Стрелка карточки подписки ведёт в личный кабинет (веб-панель).
    val neonUriHandler = LocalUriHandler.current

    fun neonRefresh() {
        if (subscriptionsRefreshing) return
        subscriptionsRefreshing = true
        viewModel.refreshSubscriptions { updatedCount ->
            locationViewModel.loadLocations {
                subscriptionsRefreshing = false
                viewModel.restartVpnIfRunning()
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (updatedCount > 0) s.subscriptionsUpdatedCount(updatedCount) else s.subscriptionsUpdateFailed
                    )
                }
            }
        }
    }


    fun refreshSubscriptions() {
        viewModel.refreshSubscriptions { updatedCount ->
            locationViewModel.loadLocations {
                viewModel.restartVpnIfRunning()

                val message = if (updatedCount > 0) {
                    s.subscriptionsUpdatedCount(updatedCount)
                } else {
                    s.subscriptionsUpdateFailed
                }

                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    fun refreshOneSubscription(url: String) {
        viewModel.refreshSubscription(url) { updatedCount ->
            locationViewModel.loadLocations {
                viewModel.restartVpnIfRunning()
                val message = if (updatedCount > 0) {
                    s.subscriptionsUpdatedCount(updatedCount)
                } else {
                    s.subscriptionsUpdateFailed
                }
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    fun refreshHttpPings(targetLocationIds: List<String>? = null) {
        locationViewModel.refreshPings(
            targetLocationIds = targetLocationIds,
            parallelism = pingParallelism,
            performPing = { config ->
                viewModel.performPingFor(config)
            },
        )
    }

    // "Auto = fastest": proxy-ping every ready location in parallel (the real-handshake probe, the only
    // measure that reflects whether a node actually WORKS — not just that a TCP/ICMP port answers),
    // then hand the fastest-first order to the model, which connects to the first that comes up and
    // advances on failure. App-level only; nothing about the running tunnel is touched.
    fun autoConnectFastest() {
        if (autoRunning) return
        val candidates = locations.filter { it.config?.isComplete() == true }
        if (candidates.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar(s.autoConnectNoServers) }
            return
        }
        autoRunning = true
        scope.launch { snackbarHostState.showSnackbar(s.autoConnectSearching) }
        locationViewModel.refreshPings(
            targetLocationIds = candidates.map { it.storageId },
            // One shared knob: the auto pass uses the same "ping parallelism" slider from settings
            // as the manual ping button, so users control both speeds in one place.
            parallelism = pingParallelism,
            performPing = { config -> viewModel.performPingFor(config) },
            onComplete = { _, _ ->
                val pings = (locationViewModel.pingsState as? org.olcbox.app.ui.features.locations.PingsState.Success)
                    ?.pings.orEmpty()
                // Reachable nodes first, fastest → slowest; if none answered, still try them all in list order.
                val reachable = candidates
                    .map { it.storageId to pings[it.storageId] }
                    .filter { it.second != null }
                    .sortedBy { it.second }
                    .map { it.first }
                val order = reachable.ifEmpty { candidates.map { it.storageId } }
                viewModel.autoConnectInOrder(order) { connectedName ->
                    autoRunning = false
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (connectedName != null) s.autoConnectConnected(connectedName)
                            else s.autoConnectFailed
                        )
                    }
                }
            },
        )
    }

    // Home-screen widget "Auto" button → fastest-server search. Waits until at least one ready
    // location is loaded so a cold start (app launched by the tap) doesn't see an empty list.
    val autoSignalPending by org.olcbox.app.widget.WidgetAutoSignal.pending.collectAsState()
    LaunchedEffect(autoSignalPending, locations.size) {
        if (autoSignalPending && locations.any { it.config?.isComplete() == true }) {
            org.olcbox.app.widget.WidgetAutoSignal.consume()
            autoConnectFastest()
        }
    }

    fun afterDeletion(message: String) {
        viewModel.loadCurrentConfig()
        viewModel.restartVpnIfRunning()
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun executeDelete(request: PendingDelete) {
        when (request) {
            is PendingDelete.Subscription ->
                locationViewModel.deleteLocations(request.ids) { afterDeletion(s.subscriptionDeleted) }
            is PendingDelete.Location ->
                locationViewModel.deleteLocations(request.ids) { afterDeletion(s.locationDeleted) }
            PendingDelete.AllSubscriptions ->
                locationViewModel.deleteAllSubscriptions { afterDeletion(s.subscriptionsDeleted) }
            PendingDelete.AllConfigs ->
                locationViewModel.deleteAllLocations { afterDeletion(s.configsDeleted) }
            PendingDelete.Unreachable ->
                locationViewModel.deleteUnreachableCustomLocations { count ->
                    if (count > 0) afterDeletion(s.unreachableDeleted(count))
                    else scope.launch { snackbarHostState.showSnackbar(s.noUnreachableFound) }
                }
            PendingDelete.Duplicates ->
                locationViewModel.deleteDuplicateLocations { count ->
                    if (count > 0) afterDeletion(s.duplicatesDeleted(count))
                    else scope.launch { snackbarHostState.showSnackbar(s.noDuplicatesFound) }
                }
        }
    }

    fun requestDelete(request: PendingDelete) {
        if (confirmBeforeDelete) pendingDelete = request else executeDelete(request)
    }

    // Неоновый экран — это УПРОЩЁННЫЙ вид (настройка «Простой режим») на любой ширине окна,
    // чтобы на Windows/десктопе при растягивании окна не подменялся старым простым оформлением.
    // Основной (не упрощённый) экран и desktop wide-layout остаются прежними.
    val neonSimple = simpleMode

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        topBar = {
            if (!neonSimple) {
            val homeNotifications = buildList {
                if (updateAvailable) {
                    add(HomeNotification(id = "update", kind = HomeNotificationKind.Update, title = s.updateAvailable))
                }
                if (batteryOptimizationEnabled) {
                    add(
                        HomeNotification(
                            id = "battery",
                            kind = HomeNotificationKind.Battery,
                            title = s.batteryNoticeTitle,
                            subtitle = s.batteryNoticeText
                        )
                    )
                }
                addAll(extraNotifications)
            }.distinctBy { it.id }
            HomeScreenAppBar(
                onHistoryClick = { isLogsSheetOpen = true },
                showAppSettingsButton = showAppSettingsButton,
                onAppSettingsClick = onAppSettingsClick,
                showSplitTunnelingButton = showSplitTunnelingButton,
                onSplitTunnelingClick = onSplitTunnelingClick,
                onAddClick = { isAddSheetOpen = true },
                notifications = homeNotifications,
                onNotificationClick = { notification ->
                    when (notification.kind) {
                        HomeNotificationKind.Update -> onUpdateClick()
                        HomeNotificationKind.Battery -> onFixBattery()
                        else -> onExtraNotificationClick(notification)
                    }
                }
            )
            }
        },
        // Bottom "Connection / Settings" navigation panel removed: settings stay in the top app bar,
        // and the connect controls live on the main screen itself.
        bottomBar = {}
    ) { innerPadding ->
        if (neonSimple) {
            // Неоновый главный экран (ТЗ): фон с дугами, карточка сервера, объёмная кнопка,
            // статус, два действия и карточка подписки. Список серверов — в шторке (существующий
            // список локаций), инсеты обрабатывает сам контент (Scaffold topBar в этом режиме пуст).
            Box(modifier = Modifier.fillMaxSize()) {
                org.olcbox.app.ui.features.home.neon.NeonHomeContent(
                    topBar = {
                        org.olcbox.app.ui.features.home.neon.NeonTopBar(
                            onHistoryClick = { isLogsSheetOpen = true },
                            showAppSettingsButton = showAppSettingsButton,
                            onAppSettingsClick = onAppSettingsClick,
                            showSplitTunnelingButton = showSplitTunnelingButton,
                            onSplitTunnelingClick = onSplitTunnelingClick,
                            onAddClick = { isAddSheetOpen = true },
                            notifications = buildList {
                                if (updateAvailable) {
                                    add(HomeNotification(id = "update", kind = HomeNotificationKind.Update, title = s.updateAvailable))
                                }
                                if (batteryOptimizationEnabled) {
                                    add(
                                        HomeNotification(
                                            id = "battery",
                                            kind = HomeNotificationKind.Battery,
                                            title = s.batteryNoticeTitle,
                                            subtitle = s.batteryNoticeText
                                        )
                                    )
                                }
                                addAll(extraNotifications)
                            }.distinctBy { it.id },
                            onNotificationClick = { notification ->
                                when (notification.kind) {
                                    HomeNotificationKind.Update -> onUpdateClick()
                                    HomeNotificationKind.Battery -> onFixBattery()
                                    else -> onExtraNotificationClick(notification)
                                }
                            }
                        )
                    },
                    flagEmoji = neonEmoji,
                    serverName = neonServerName,
                    protocolAndPing = neonProtocolPing,
                    serverCardContentDescription = "$neonServerName, $neonProtocolPing",
                    onPickServer = { neonSheetOpen = true },
                    // Быстрый перепинг текущего сервера прямо с карточки (только если сервер выбран).
                    serverPinging = pingsLoading,
                    onMeasurePing = state.selectedLocation?.storageId?.let { currentId ->
                        { refreshHttpPings(listOf(currentId)) }
                    },
                    connectState = neonConnectState,
                    connectEnabled = !requiresSetup,
                    connectContentDescription = primaryActionLabel,
                    onToggle = onToggleClick,
                    statusTitle = neonStatusTitle,
                    statusSubtitle = neonStatusSubtitle,
                    connectedSinceEpochMs = state.connectedSinceEpochMs,
                    refreshLabel = s.refreshSubscriptions,
                    autoLabel = s.autoSelectServerButton,
                    onRefresh = { neonRefresh() },
                    refreshing = subscriptionsRefreshing,
                    onAuto = { autoConnectFastest() },
                    autoRunning = autoRunning,
                    autoEnabled = locations.any { it.config?.isComplete() == true },
                    subscriptionState = neonSubscriptionState,
                    subscriptionTitle = neonSubscriptionTitle,
                    subscriptionSubtitle = neonSubscriptionSubtitle,
                    // Описание выбранной локации из подписки/панели (если есть).
                    serverDescription = state.configData.description.takeIf { it.isNotBlank() },
                    // Возвращаем анимированный фон прежнего упрощённого вида: живёт только при
                    // активном подключении, в отключённом состоянии — замерший.
                    background = { ConnectedTechBackground(Modifier.fillMaxSize(), animate = state.isVpnConnected) },
                    // Стрелка карточки подписки открывает личный кабинет в браузере.
                    onSubscriptionClick = {
                        runCatching {
                            neonUriHandler.openUri(org.olcbox.app.ui.features.home.neon.PROINSTALLS_CABINET_URL)
                        }
                    }
                )
            }
        } else if (simpleMode) {
            val selectableLocations = locations.filter { it.config?.isComplete() == true }
            val canAutoConnect = selectableLocations.isNotEmpty()
            val serverName = state.selectedLocation?.fullName?.takeIf { it.isNotBlank() }

            fun changeLocation(offset: Int) {
                if (selectableLocations.size < 2 || state.isVpnLoading || locationSwitching) return
                val currentIndex = selectableLocations.indexOfFirst {
                    it.storageId == locationViewModel.selectedLocationId
                }
                val startIndex = when {
                    currentIndex >= 0 -> currentIndex
                    offset > 0 -> -1
                    else -> 0
                }
                val nextIndex = (startIndex + offset + selectableLocations.size) % selectableLocations.size
                locationSwitching = true
                locationViewModel.selectLocation(selectableLocations[nextIndex].storageId) {
                    viewModel.loadCurrentConfig {
                        viewModel.restartVpnIfRunning()
                        locationSwitching = false
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                if (state.isVpnConnected) {
                    ConnectedTechBackground(Modifier.fillMaxSize())
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = { changeLocation(-1) },
                            enabled = selectableLocations.size > 1 && !state.isVpnLoading && !locationSwitching,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = s.previousLocation
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (state.isVpnConnected) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                state.isVpnConnected -> MaterialTheme.colorScheme.tertiary
                                                state.isVpnLoading -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.outline
                                            }
                                        )
                                )
                                Text(
                                    text = if (state.isVpnLoading) s.notifConnecting
                                    else serverName ?: s.selectLocation,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { changeLocation(1) },
                            enabled = selectableLocations.size > 1 && !state.isVpnLoading && !locationSwitching,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = s.nextLocation
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (requiresSetup) isAddSheetOpen = true else onToggleClick()
                        },
                        modifier = Modifier.size(280.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        ),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(244.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
                                    .border(
                                        width = 8.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        shape = CircleShape
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .size(196.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
                                            )
                                        )
                                    )
                                    .border(
                                        width = 5.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(156.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.tertiary
                                                )
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isVpnLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(56.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 5.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = when {
                                                requiresSetup -> Icons.Rounded.Add
                                                state.isVpnConnected -> Icons.Rounded.Pause
                                                else -> Icons.Rounded.PowerSettingsNew
                                            },
                                            contentDescription = primaryActionLabel,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(72.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconButton(
                            onClick = { refreshSubscriptions() },
                            enabled = hasSubscriptions,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                        ) {
                            Icon(Icons.Outlined.Sync, contentDescription = s.subscriptionRefreshButton)
                        }
                        if (showAutoButton) {
                            IconButton(
                                onClick = { autoConnectFastest() },
                                enabled = canAutoConnect && !autoRunning,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF3A351D))
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = s.autoSelectServerButton)
                            }
                        }
                    }

                    if (hasSubscriptions) {
                        Text(
                            text = buildString {
                                append(if (subExpired) s.simpleSubscriptionExpired else s.simpleSubscriptionActive)
                                subExpiry?.let {
                                    append(" · ")
                                    append(it)
                                }
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
            }
            return@Scaffold
        }

        // Зона подключения (карточка + ряд кнопок) закреплена сверху; список серверов скроллится под ней.
        @Composable
        fun ConnectArea() {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val canAutoConnect = showAutoButton && locations.any { it.config?.isComplete() == true }
                val pingRunning = pingsState is org.olcbox.app.ui.features.locations.PingsState.Loading

                HomeConnectCard(
                    isPro = subIsPro,
                    used = subUsed,
                    expiry = subExpiry,
                    expired = subExpired,
                    pingMs = selectedPingMs,
                    isVpnConnected = state.isVpnConnected,
                    isVpnLoading = state.isVpnLoading,
                    connectedSinceEpochMs = state.connectedSinceEpochMs,
                    connectLabel = primaryActionLabel,
                    onConnectClick = {
                        if (requiresSetup) isAddSheetOpen = true else onToggleClick()
                    },
                    hasSubscriptions = hasSubscriptions,
                    onRefreshSubscriptions = { refreshSubscriptions() },
                    pingRunning = pingRunning,
                    canPing = locations.isNotEmpty(),
                    onPingClick = { refreshHttpPings() },
                    canAutoConnect = canAutoConnect,
                    autoRunning = autoRunning,
                    onAutoClick = { autoConnectFastest() },
                    showAutoButton = showAutoButton
                )

                extraConnectContent?.let { extra -> extra() }
            }
        }

        fun androidx.compose.foundation.lazy.LazyListScope.locationItems() {
            if (selectionMode) {
                item(key = "selection-bar") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { exitSelection() }) {
                                Icon(Icons.Outlined.Close, contentDescription = s.cancel)
                            }
                            Text(
                                text = s.selectedCount(selectedIds.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(start = 4.dp)
                            )
                            IconButton(
                                onClick = {
                                    // Resolve selected rows to folder member keys (whole subscription or
                                    // single custom location), de-duplicated, then pick a target folder.
                                    val keys = selectedIds.toList()
                                        .mapNotNull { id -> locations.firstOrNull { it.storageId == id } }
                                        .map { it.folderMemberKey() }
                                        .distinct()
                                    if (keys.isNotEmpty()) chooseFolderForMembers = keys
                                    exitSelection()
                                },
                                enabled = selectedIds.isNotEmpty()
                            ) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = s.moveToFolder)
                            }
                            IconButton(
                                onClick = {
                                    val ids = selectedIds.toList()
                                    if (ids.isNotEmpty()) requestDelete(PendingDelete.Subscription(ids))
                                    exitSelection()
                                },
                                enabled = selectedIds.isNotEmpty()
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            locationSelectorContent(
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                onToggleSelect = { toggleSelected(it) },
                onStartSelection = { startSelection(it) },
                onRefreshClick = { targetIds ->
                    refreshHttpPings(targetIds)
                },
                onAddSubscriptionClick = {
                    isAddSheetOpen = true
                },
                hasLoaded = locationViewModel.hasLoadedLocations,
                twoColumns = twoColumns,
                hideSubscriptionHeaders = hideSubscriptionHeaders,
                locations = locations,
                selectedLocationId = locationViewModel.selectedLocationId,
                pingsState = pingsState,
                onLocationSelected = { id ->
                    locationViewModel.selectLocation(id) {
                        viewModel.loadCurrentConfig()
                        viewModel.restartVpnIfRunning()
                    }
                },
                onLocationSettingsClick = { id ->
                    onOpenLocationSettings(id)
                },
                onAddLocationClick = {
                    onAddLocation()
                },
                onDeleteSubscription = { ids ->
                    requestDelete(PendingDelete.Subscription(ids))
                },
                onDeleteLocation = { ids ->
                    requestDelete(PendingDelete.Location(ids))
                },
                onSetSubscriptionAutoUpdate = { url, enabled ->
                    locationViewModel.setSubscriptionAutoUpdate(url, enabled)
                },
                onRefreshSubscription = { url ->
                    refreshOneSubscription(url)
                },
                collapsedGroups = collapsedGroups,
                pinnedGroups = pinnedGroups,
                pingSortedGroups = pingSortedGroups,
                pingSortDescendingGroups = pingSortDescendingGroups,
                pinnedCustomLocations = pinnedCustomLocations,
                customLocationsPingSorted = customLocationsPingSorted,
                customLocationsPingSortDescending = customLocationsPingSortDescending,
                onToggleGroupCollapsed = onToggleGroupCollapsed,
                onToggleGroupPinned = onToggleGroupPinned,
                onToggleGroupPingSort = onToggleGroupPingSort,
                onToggleCustomLocationPinned = onToggleCustomLocationPinned,
                onToggleCustomLocationsPingSort = onToggleCustomLocationsPingSort,
                customGroups = customGroups,
                onToggleFolderCollapsed = onToggleFolderCollapsed,
                onToggleFolderPinned = onToggleFolderPinned,
                onRenameFolder = { folder -> folderDialog = FolderDialog.Rename(folder.id, folder.name) },
                onDeleteFolder = { id -> pendingFolderDelete = id },
                onRequestMoveToFolder = { keys -> chooseFolderForMembers = keys }
            )

            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // Основной экран (desktop wide или телефон) рисуется ТОЛЬКО когда не активен упрощённый
        // вид: раньше это были два независимых if, из-за чего простой режим накладывался на основной.
        if (!neonSimple && !simpleMode && wideLayout) {
            // Desktop: зона подключения закреплена в левой панели, список серверов скроллится справа.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    ConnectArea()
                }
                Box(
                    modifier = Modifier.weight(1.15f).fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = scrollState,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxHeight()
                            .padding(start = 8.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        locationItems()
                    }
                }
            }
        } else if (!neonSimple && !simpleMode) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Закреплённая зона подключения — всегда на экране, список скроллится под ней.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ConnectArea()
                }
                LazyColumn(
                    state = scrollState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    locationItems()
                }
            }
        }

        if (neonSimple && neonSheetOpen) {
            // Компактный пикер серверов: быстрая смена + проверка пинга + добавление подписки.
            // Тяжёлое управление (папки/удаление/мультивыбор) сюда намеренно не тащим.
            ModalBottomSheet(
                onDismissRequest = { neonSheetOpen = false },
                containerColor = org.olcbox.app.ui.features.home.neon.NeonPalette.Surface
            ) {
                val neonRows = locations
                    .filter { it.config?.isComplete() == true }
                    .map { item ->
                        val (rowFlag, rowName) = org.olcbox.app.util.parseEmojiAndName(
                            item.fullName,
                            item.metadata?.subscription?.icon.orEmpty()
                        )
                        org.olcbox.app.ui.features.home.neon.NeonServerRow(
                            id = item.storageId,
                            flag = rowFlag,
                            name = rowName.ifBlank { item.fullName },
                            protocol = item.config
                                ?.let { org.olcbox.app.ui.features.home.neon.neonProtocolLabel(it) }
                                .orEmpty(),
                            pingMs = pingMapForPicker[item.storageId],
                            isCurrent = item.storageId == locationViewModel.selectedLocationId
                        )
                    }
                org.olcbox.app.ui.features.home.neon.NeonServerPicker(
                    rows = neonRows,
                    pingRunning = pingsLoading,
                    pingLabel = s.pingCheck,
                    pingingLabel = s.pinging,
                    addSubscriptionLabel = s.addSubscription,
                    onSelect = { id ->
                        neonSheetOpen = false
                        // Смена сервера: при активном туннеле этот же путь сам переподнимет соединение.
                        locationViewModel.selectLocation(id) {
                            viewModel.loadCurrentConfig()
                            viewModel.restartVpnIfRunning()
                        }
                    },
                    onPingAll = { refreshHttpPings() },
                    onAddSubscription = {
                        neonSheetOpen = false
                        isAddSheetOpen = true
                    },
                    onClose = { neonSheetOpen = false }
                )
            }
        }

        if (isLogsSheetOpen) {
            val logs by viewModel.logs.collectAsState()

            LogsSheet(
                logs = logs,
                onSaveClick = {
                    onSaveLogsRequested(
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        },
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onShareClick = {
                    viewModel.onShareLogs(
                        onShared = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        },
                        onError = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onDismiss = {
                    isLogsSheetOpen = false
                }
            )
        }

        if (isAddSheetOpen) {
            AddConfigurationSheet(
                canScanQr = canScanQr,
                hasSubscriptions = hasSubscriptions,
                onDismiss = {
                    isAddSheetOpen = false
                },
                onScanQrClick = {
                    isAddSheetOpen = false
                    onScanQrRequested()
                },
                onPasteLinkClick = {
                    isAddSheetOpen = false
                    onImportFromClipboardRequested(
                        {
                            scope.launch {
                                snackbarHostState.showSnackbar(s.importedFromClipboard)
                            }
                        },
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onImportFileClick = {
                    isAddSheetOpen = false
                    onImportFileRequested()
                },
                onUpdateSubscriptionsClick = {
                    isAddSheetOpen = false
                    refreshSubscriptions()
                },
                onAddCustomLocationClick = {
                    isAddSheetOpen = false
                    onAddLocation()
                },
                onCreateGroupClick = {
                    isAddSheetOpen = false
                    folderDialog = FolderDialog.Create(emptyList())
                }
            )
        }

        pendingDelete?.let { request ->
            val (title, message) = when (request) {
                is PendingDelete.Subscription -> s.deleteSubscriptionTitle to
                    s.deleteSubscriptionMessage(request.ids.size)
                is PendingDelete.Location -> s.deleteLocationTitle to
                    s.deleteLocationMessage(request.ids.size)
                PendingDelete.AllSubscriptions -> s.deleteAllSubscriptionsTitle to
                    s.deleteAllSubscriptionsMessage
                PendingDelete.AllConfigs -> s.deleteAllConfigsTitle to
                    s.deleteAllConfigsMessage
                PendingDelete.Unreachable -> s.deleteUnreachableTitle to
                    s.deleteUnreachableMessage
                PendingDelete.Duplicates -> s.deleteDuplicatesTitle to
                    s.deleteDuplicatesMessage
            }
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(title) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = {
                        executeDelete(request)
                        pendingDelete = null
                    }) {
                        Text(s.delete, color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text(s.cancel) }
                }
            )
        }

        // Create / rename folder: a single text field dialog.
        folderDialog?.let { dialog ->
            var name by remember(dialog) { mutableStateOf(dialog.initialName) }
            AlertDialog(
                onDismissRequest = { folderDialog = null },
                title = { Text(if (dialog is FolderDialog.Rename) s.folderRename else s.newFolderTitle) },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(s.folderNameHint) }
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = {
                            val trimmed = name.trim()
                            when (dialog) {
                                is FolderDialog.Rename -> onRenameFolder(dialog.id, trimmed)
                                is FolderDialog.Create -> onCreateFolder(trimmed, dialog.memberKeys)
                            }
                            folderDialog = null
                        }
                    ) { Text(if (dialog is FolderDialog.Rename) s.folderSave else s.folderCreate) }
                },
                dismissButton = {
                    TextButton(onClick = { folderDialog = null }) { Text(s.cancel) }
                }
            )
        }

        // "Choose a folder" for the selected items: pick an existing folder or create a new one.
        chooseFolderForMembers?.let { memberKeys ->
            AlertDialog(
                onDismissRequest = { chooseFolderForMembers = null },
                title = { Text(s.chooseFolderTitle) },
                text = {
                    Column {
                        TextButton(onClick = {
                            folderDialog = FolderDialog.Create(memberKeys)
                            chooseFolderForMembers = null
                        }) { Text(s.newFolderOption) }
                        customGroups.forEach { folder ->
                            TextButton(onClick = {
                                onAddToFolder(folder.id, memberKeys)
                                chooseFolderForMembers = null
                            }) { Text(folder.name) }
                        }
                        // Pull the items out of every folder (back to the main list).
                        if (customGroups.isNotEmpty()) {
                            TextButton(onClick = {
                                onRemoveFromFolder(memberKeys)
                                chooseFolderForMembers = null
                            }) { Text(s.removeFromFolder, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { chooseFolderForMembers = null }) { Text(s.cancel) }
                }
            )
        }

        // Delete folder confirmation.
        pendingFolderDelete?.let { id ->
            AlertDialog(
                onDismissRequest = { pendingFolderDelete = null },
                title = { Text(s.folderDeleteTitle) },
                text = { Text(s.folderDeleteMessage) },
                confirmButton = {
                    TextButton(onClick = {
                        onDeleteFolder(id)
                        pendingFolderDelete = null
                    }) { Text(s.delete, color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingFolderDelete = null }) { Text(s.cancel) }
                }
            )
        }
    }
}

private sealed interface FolderDialog {
    val initialName: String
    data class Create(val memberKeys: List<String>) : FolderDialog {
        override val initialName: String get() = ""
    }
    data class Rename(val id: String, val name: String) : FolderDialog {
        override val initialName: String get() = name
    }
}

private sealed interface PendingDelete {
    data class Subscription(val ids: List<String>) : PendingDelete
    data class Location(val ids: List<String>) : PendingDelete
    data object AllSubscriptions : PendingDelete
    data object AllConfigs : PendingDelete
    data object Unreachable : PendingDelete
    data object Duplicates : PendingDelete
}

@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
private fun ConnectionTimer(
    isConnected: Boolean,
    connectedSinceEpochMs: Long = 0L,
    onSecretTap: () -> Unit = {},
) {
    var elapsed by remember { mutableStateOf(0L) }
    // Derive the elapsed time from the REAL connection start (persisted in the VPN service, not a
    // UI-local clock), so closing and reopening the app no longer resets the timer to 0.
    LaunchedEffect(isConnected, connectedSinceEpochMs) {
        if (isConnected && connectedSinceEpochMs > 0L) {
            while (true) {
                val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                elapsed = ((now - connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                delay(1000)
            }
        } else {
            elapsed = 0L
        }
    }
    val hours = elapsed / 3600
    val minutes = (elapsed % 3600) / 60
    val seconds = elapsed % 60
    val time = "${hours.pad()}:${minutes.pad()}:${seconds.pad()}"

    var taps by remember { mutableStateOf(0) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = LocalStrings.current.connectionTime,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = time,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 32.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
            // Tap the timer 5× to unlock Experimental settings (Android dev-options style).
            modifier = Modifier.clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                taps++
                if (taps >= 5) {
                    taps = 0
                    onSecretTap()
                }
            }
        )
    }
}

private fun Long.pad(): String = this.toString().padStart(2, '0')

/** Фаза «замершего» фонового рисунка: используется, когда VPN не подключён. */
private const val FROZEN_PHASE = 0.35f

@Composable
private fun ConnectedTechBackground(modifier: Modifier = Modifier, animate: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "connectedTechBackground")
    val animatedPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "connectedTechBackgroundPhase"
    )
    // Пока VPN не подключён, фон «замерший»: анимированную фазу не читаем.
    val phase = if (animate) animatedPhase else FROZEN_PHASE

    Canvas(modifier = modifier) {
        val centerX = size.width * 0.5f
        val centerY = size.height * 0.49f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0758E8).copy(alpha = 0.2f), Color.Transparent),
                center = Offset(centerX, centerY),
                radius = size.width * 0.8f
            )
        )

        val columns = 38
        val rows = 9
        val verticalSpread = size.height * 0.28f
        for (column in 0 until columns) {
            val horizontal = column / (columns - 1f)
            val envelope = sin(horizontal.toDouble() * PI).toFloat().coerceAtLeast(0f)
            val waveCenter = centerY +
                sin(horizontal.toDouble() * PI * 2.7 + phase.toDouble()).toFloat() *
                size.height * 0.075f

            for (row in 0 until rows) {
                val vertical = row / (rows - 1f) * 2f - 1f
                val shimmer = (
                    sin(
                        phase.toDouble() * 1.3 +
                            horizontal.toDouble() * 18.0 +
                            vertical.toDouble() * 2.1
                    ) * 0.5 + 0.5
                    ).toFloat().coerceIn(0f, 1f)
                val x = horizontal * size.width +
                    sin(
                        phase.toDouble() +
                            vertical.toDouble() * 1.5 +
                            horizontal.toDouble() * 9.0
                    ).toFloat() *
                    14.dp.toPx() * envelope
                val y = waveCenter +
                    vertical * verticalSpread * envelope +
                    sin(
                        phase.toDouble() * 1.1 +
                            horizontal.toDouble() * 14.0 +
                            vertical.toDouble() * 2.0
                    ).toFloat() *
                    size.height * 0.012f
                val fade = (0.22f + envelope * 0.78f) * (1f - abs(vertical) * 0.55f)
                val alpha = (0.12f + shimmer * 0.5f) * fade
                val color = if (row % 3 == 0) Color(0xFF22BFFF) else Color(0xFF246BFF)

                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = 0.9.dp.toPx() + shimmer * 1.8.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }
    }
}

@Composable
private fun SubscriptionsRefreshRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
    }
}
