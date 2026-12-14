package org.olcbox.app.ui.features.locations

import org.olcbox.app.ui.i18n.LocalStrings
import org.olcbox.app.ui.i18n.LocalizationState
import org.olcbox.app.ui.i18n.stringsFor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.olcbox.app.data.importer.VkTurnDraft
import org.olcbox.app.data.model.AdvancedCoreConfig
import org.olcbox.app.data.model.MasterDnsConfig
import org.olcbox.app.data.model.OpenFluxConfig
import org.olcbox.app.data.model.SnolcConfig
import org.olcbox.app.data.model.EngineType
import org.olcbox.app.data.model.ExtraRoom
import org.olcbox.app.data.model.RoutingProfile
import org.olcbox.app.data.model.LocationConfig
import org.olcbox.app.data.model.ProxyCore
import org.olcbox.app.data.model.ProxyProfile
import org.olcbox.app.data.model.VkTurnConfig
import org.olcbox.app.data.model.WdttPlusOptions
import org.olcbox.app.ui.components.PingButton
import org.olcbox.app.ui.features.home.HomeScreenViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationSettingsTopBar(
    shareEnabled: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit
) {
    TopAppBar(
        title = { Text(LocalStrings.current.locationSettingsTitle) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
        },
        actions = {
            IconButton(
                onClick = onShare,
                enabled = shareEnabled,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(48.dp),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share location"
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationSettingsScreen(
    viewModel: LocationViewModel,
    homeViewModel: HomeScreenViewModel,
    // "Подтверждение удаления" from app settings. The home screen already honours it for
    // subscriptions and bulk deletes; the per-config delete button below is the one place that used
    // to wipe a location on the first tap regardless of the setting.
    confirmBeforeDelete: Boolean = true,
    onShareLocationRequested: (LocationConfig) -> Unit = {},
    onBack: () -> Unit
) {
    val s = LocalStrings.current
    val config = viewModel.editingConfig
    val name = viewModel.editingName
    val isSaving = viewModel.isSaving
    val normalizedTransport = LocationConfig.normalizeTransport(
        config.transport,
        config.bypassProvider
    )
    // No WindowInsets.ime here (issue #40): the activity runs adjustPan like the rest of the app, and in
    // that mode Compose's IME insets are not reliable — after a long-press "Вставить" toolbar the value
    // stuck at the keyboard height once the keyboard was gone, so imePadding() left the bottom half of
    // the screen black and the Save bar hidden. adjustPan already moves the focused field above the
    // keyboard, so the screen needs no IME handling of its own.
    var confirmDelete by remember { mutableStateOf(false) }
    fun deleteNow() {
        viewModel.editingId?.let { id -> viewModel.deleteLocation(id) { onBack() } } ?: onBack()
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(s.deleteLocationTitle) },
            text = { Text(s.deleteLocationMessage) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; deleteNow() }) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(s.cancel) }
            }
        )
    }

    Scaffold(
        topBar = {
            LocationSettingsTopBar(
                shareEnabled = viewModel.isFormValid && !isSaving,
                onBack = onBack,
                onShare = { onShareLocationRequested(viewModel.editingConfig) }
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ActionsBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    showDelete = viewModel.editingId != null,
                    isSaving = isSaving,
                    isFormValid = viewModel.isFormValid,
                    onDelete = { if (confirmBeforeDelete) confirmDelete = true else deleteNow() },
                    onSave = {
                        viewModel.saveEditing {
                            homeViewModel.loadCurrentConfig()
                            homeViewModel.restartVpnIfRunning()
                            onBack()
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SettingsTextField(
                    value = name,
                    onValueChange = viewModel::onNameChanged,
                    label = s.fieldName,
                    placeholder = s.locationNamePlaceholder,
                    enabled = !isSaving,
                    isError = viewModel.nameError != null,
                    supportingText = viewModel.nameError,
                    leadingIcon = Icons.Rounded.Public,
                    onClear = { viewModel.onNameChanged("") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
            }

            item {
                EngineSelector(
                    selected = config.engine,
                    enabled = !isSaving,
                    onSelected = viewModel::onEngineChanged
                )
            }

            // Routing profile applies wherever a rule-capable core runs (sing-box / Xray): every
            // engine except pure Stealth (olcRTC has no routing layer).
            if (config.engine != EngineType.Stealth) {
                item {
                    RoutingProfileSelector(
                        selected = config.routingProfileId,
                        profiles = homeViewModel.routingProfileChoices(),
                        enabled = !isSaving,
                        onSelected = viewModel::onRoutingProfileChanged
                    )
                }
            }

            if (config.engine == EngineType.Standard || config.engine == EngineType.Chain) {
                // Main proxy (основной аутбаунд) is the always-on primary outbound, but its editor field
                // is hidden by request — it comes from the imported/subscription config (config.proxy)
                // and is applied as-is. Only the core options + the optional second (cascade) proxy show.
                item {
                    CoreSelector(
                        selected = config.core,
                        enabled = !isSaving,
                        // xhttp / FakeDNS configs can only run on xray-core — lock out sing-box.
                        singBoxLocked = config.requiresXray(),
                        onSelected = viewModel::onCoreChanged
                    )
                }
                // Advanced core options appear only when a specific core (not Auto) is chosen.
                if (config.core != ProxyCore.Auto) {
                    item {
                        AdvancedCoreSection(
                            core = config.core,
                            advanced = config.advanced ?: AdvancedCoreConfig(),
                            enabled = !isSaving,
                            onChange = viewModel::updateAdvanced
                        )
                    }
                }
                // Optional SECOND (cascade) proxy. Toggling it on reveals a second link chained ON TOP
                // of the main: traffic → main → second. Toggling off clears it (→ main only).
                item {
                    var additionalOn by remember(config.proxy2 != null) {
                        mutableStateOf(config.proxy2 != null)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VkTurnSwitchRow(
                            label = LocalStrings.current.enableAdditionalProxy,
                            checked = additionalOn,
                            enabled = !isSaving,
                            onCheckedChange = { on ->
                                additionalOn = on
                                if (!on) viewModel.onProxy2LinkChanged("")
                            }
                        )
                        if (additionalOn) {
                            ProxyField(
                                title = LocalStrings.current.additionalProxySection,
                                subtitle = LocalStrings.current.additionalProxySubtitle,
                                link = viewModel.editingProxy2Link,
                                currentProxy = config.proxy2,
                                error = viewModel.proxy2Error,
                                enabled = !isSaving,
                                onChange = viewModel::onProxy2LinkChanged
                            )
                        }
                    }
                }
            }

            if (config.engine == EngineType.VkTurn) {
                vkTurnSection(
                    draft = viewModel.editingVkTurn,
                    enabled = !isSaving,
                    onChange = viewModel::updateVkTurnDraft,
                )
            }

            if (config.engine == EngineType.MasterDns) {
                masterDnsSection(
                    config = viewModel.editingMasterDns,
                    enabled = !isSaving,
                    onChange = viewModel::updateMasterDns,
                )
            }

            if (config.engine == EngineType.Snolc) {
                snolcSection(
                    config = viewModel.editingSnolc,
                    enabled = !isSaving,
                    onChange = viewModel::updateSnolc,
                )
            }

            if (config.engine == EngineType.OpenFlux) {
                openFluxSection(
                    config = viewModel.editingOpenFlux,
                    enabled = !isSaving,
                    onChange = viewModel::updateOpenFlux,
                )
            }

            if (config.engine == EngineType.Stealth || config.engine == EngineType.Chain) {
            item {
                ConnectionTypePicker(
                    selectedProvider = config.bypassProvider,
                    serviceProvider = viewModel.editingServiceProvider,
                    enabled = !isSaving,
                    onProviderSelected = viewModel::onBypassProviderChanged
                )
            }

            if (!isJitsiProvider(config.bypassProvider)) {
                item {
                    ProviderPicker(
                        selectedProvider = config.bypassProvider,
                        enabled = !isSaving,
                        onProviderSelected = viewModel::onBypassProviderChanged
                    )
                }
            }

            if (LocationConfig.supportedTransportsForProvider(config.bypassProvider).size > 1) {
                item {
                    TransportPicker(
                        selectedProvider = config.bypassProvider,
                        selectedTransport = config.transport,
                        enabled = !isSaving,
                        onTransportSelected = viewModel::onTransportChanged
                    )
                }
            }

            if (normalizedTransport == LocationConfig.TRANSPORT_VP8CHANNEL) {
                item {
                    Vp8OptionsCard(
                        fps = config.vp8Fps,
                        batch = config.vp8Batch,
                        enabled = !isSaving,
                        onFpsChanged = viewModel::onVp8FpsChanged,
                        onBatchChanged = viewModel::onVp8BatchChanged
                    )
                }
            }

            item {
                SettingsTextField(
                    value = config.id,
                    onValueChange = viewModel::onServerChanged,
                    label = roomIdLabel(config.bypassProvider),
                    placeholder = roomIdPlaceholder(config.bypassProvider),
                    enabled = !isSaving,
                    isError = viewModel.serverError != null,
                    supportingText = viewModel.serverError,
                    leadingIcon = Icons.Rounded.MeetingRoom,
                    onClear = { viewModel.onServerChanged("") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = roomKeyboardType(config.bypassProvider),
                        imeAction = ImeAction.Next
                    )
                )
            }

            item {
                SettingsTextField(
                    value = config.key,
                    onValueChange = viewModel::onPasswordChanged,
                    label = LocalStrings.current.encryptionKey,
                    placeholder = "64 hex characters",
                    enabled = !isSaving,
                    isError = viewModel.keyError != null,
                    supportingText = viewModel.keyError,
                    leadingIcon = Icons.Rounded.Key,
                    onClear = { viewModel.onPasswordChanged("") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
            }

            item {
                MultiRoomSection(
                    enabled = config.multiRoomEnabled,
                    rooms = config.extraRooms,
                    mainProvider = config.bypassProvider,
                    saving = isSaving,
                    isChain = config.engine == EngineType.Chain,
                    bondEnabled = config.multiRoomBond,
                    bondPort = config.bondPort.takeIf { it > 0 }?.toString() ?: "",
                    onToggle = viewModel::onMultiRoomToggle,
                    onAdd = viewModel::onExtraRoomAdd,
                    onChange = viewModel::onExtraRoomChanged,
                    onRemove = viewModel::onExtraRoomRemoved,
                    onBondToggle = viewModel::onMultiRoomBondToggle,
                    onBondPortChange = viewModel::onBondPortChanged
                )
            }

            }

            item {
                PingButton(
                    homeViewModel = homeViewModel,
                    configGetter = { viewModel.editingConfig }
                )
            }
        }
    }
}

/** Multi-room (Stealth/Chain): toggle + up to [LocationConfig.MAX_EXTRA_ROOMS] extra rooms (provider/room/key). */
@Composable
private fun MultiRoomSection(
    enabled: Boolean,
    rooms: List<ExtraRoom>,
    mainProvider: String,
    saving: Boolean,
    isChain: Boolean,
    bondEnabled: Boolean,
    bondPort: String,
    onToggle: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onChange: (Int, (ExtraRoom) -> ExtraRoom) -> Unit,
    onRemove: (Int) -> Unit,
    onBondToggle: (Boolean) -> Unit,
    onBondPortChange: (String) -> Unit
) {
    val providers = listOf(
        LocationConfig.PROVIDER_TELEMOST,
        LocationConfig.PROVIDER_WB_STREAM,
        LocationConfig.PROVIDER_JITSI
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(
            title = "Мультикомната",
            subtitle = "До ${LocationConfig.MAX_EXTRA_ROOMS + 1} комнат одновременно — скорость складывается (балансировка по соединениям)"
        )
        VkTurnSwitchRow(
            label = "Включить мультикомнату",
            checked = enabled,
            enabled = !saving,
            onCheckedChange = onToggle
        )
        if (enabled) {
            // Stage-2 bond (Chain only): aggregate the SINGLE proxy flow across rooms instead of
            // round-robining connections. Needs the bond reassembler running on the olcRTC server.
            if (isChain) {
                VkTurnSwitchRow(
                    label = "Бондинг потока (Stage-2)",
                    checked = bondEnabled,
                    enabled = !saving,
                    onCheckedChange = onBondToggle
                )
                if (bondEnabled) {
                    VkTurnField(
                        value = bondPort,
                        onValueChange = { v -> onBondPortChange(v.filter(Char::isDigit)) },
                        label = "Порт bond-сервера",
                        placeholder = "${LocationConfig.DEFAULT_BOND_PORT} (по умолчанию) — на сервере olcRTC",
                        enabled = !saving,
                        keyboardType = KeyboardType.Number
                    )
                }
            }
            rooms.forEachIndexed { index, room ->
                val prov = room.provider.ifBlank { mainProvider }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Комната ${index + 2}",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemove(index) }, enabled = !saving) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Удалить")
                        }
                    }
                    SettingsDropdown(
                        label = "Провайдер",
                        selectedValue = prov,
                        options = providers,
                        enabled = !saving,
                        onValueSelected = { v -> onChange(index) { it.copy(provider = v, transport = "") } },
                        valueLabel = { it }
                    )
                    // Per-room transport: each room may run a DIFFERENT transport than the main one (the
                    // data model + multiRoomSpecs already honour ExtraRoom.transport). Only offered when
                    // the provider actually supports more than one, mirroring the main transport row.
                    if (LocationConfig.supportedTransportsForProvider(prov).size > 1) {
                        TransportPicker(
                            selectedProvider = prov,
                            selectedTransport = room.transport,
                            enabled = !saving,
                            onTransportSelected = { v -> onChange(index) { it.copy(transport = v) } }
                        )
                    }
                    SettingsTextField(
                        value = room.room,
                        onValueChange = { v -> onChange(index) { it.copy(room = v) } },
                        label = roomIdLabel(prov),
                        placeholder = roomIdPlaceholder(prov),
                        enabled = !saving,
                        isError = false,
                        supportingText = null,
                        leadingIcon = Icons.Rounded.MeetingRoom,
                        onClear = { onChange(index) { it.copy(room = "") } },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = roomKeyboardType(prov),
                            imeAction = ImeAction.Next
                        )
                    )
                    SettingsTextField(
                        value = room.key,
                        onValueChange = { v -> onChange(index) { it.copy(key = v) } },
                        label = LocalStrings.current.encryptionKey,
                        placeholder = "64 hex",
                        enabled = !saving,
                        isError = false,
                        supportingText = null,
                        leadingIcon = Icons.Rounded.Key,
                        visualTransformation = PasswordVisualTransformation(),
                        onClear = { onChange(index) { it.copy(key = "") } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                    )
                }
            }
            if (rooms.size < LocationConfig.MAX_EXTRA_ROOMS) {
                Button(onClick = onAdd, enabled = !saving) {
                    Text("Добавить комнату")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(
    title: String,
    subtitle: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EngineSelector(
    selected: EngineType,
    enabled: Boolean,
    onSelected: (EngineType) -> Unit
) {
    // OpenFlux has no iOS engine. The build platform, not UIDevice.systemName — that one reads
    // "iPadOS" on an iPad, which a check for "iOS" would miss.
    val options = remember {
        val ios = org.olcbox.app.update.UpdatePlatform.current().os == "ios"
        listOf(
            EngineType.Stealth,
            EngineType.Standard,
            EngineType.Chain,
            EngineType.VkTurn,
            EngineType.MasterDns,
            EngineType.OpenFlux,
            EngineType.Snolc
        ).filterNot { ios && (it == EngineType.OpenFlux || it == EngineType.Snolc) }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(title = LocalStrings.current.engineSection, subtitle = engineSubtitle(selected))

        // ONE cohesive block: a single rounded outline drawn ONCE around all engines, with thin
        // inner dividers between the cells. Two equal-width cells per row; the row height tracks the
        // tallest cell (IntrinsicSize.Min) so the vertical divider spans it.
        val shape = RoundedCornerShape(20.dp)
        val outline = MaterialTheme.colorScheme.outline
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(BorderStroke(1.dp, outline), shape)
        ) {
            options.chunked(2).forEachIndexed { rowIndex, rowOptions ->
                if (rowIndex > 0) HorizontalDivider(color = outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    rowOptions.forEachIndexed { colIndex, engine ->
                        if (colIndex > 0) VerticalDivider(color = outline)
                        EngineCell(
                            label = engineLabel(engine),
                            selected = selected == engine,
                            enabled = enabled,
                            onClick = { onSelected(engine) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowOptions.size == 1) {
                        VerticalDivider(color = outline)
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A single segment of the 2×2 engine block: fills its half, highlights (filled + check) when selected. */
@Composable
private fun EngineCell(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val content = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProxyField(
    title: String,
    subtitle: String,
    link: String,
    currentProxy: ProxyProfile?,
    error: String?,
    enabled: Boolean,
    onChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionTitle(
            title = title,
            subtitle = subtitle
        )
        OutlinedTextField(
            value = link,
            onValueChange = onChange,
            label = { Text(LocalStrings.current.proxyLinkOrConfig) },
            placeholder = { Text("vless://…  or  { \"type\": … }") },
            enabled = enabled,
            isError = error != null,
            supportingText = {
                val text = error
                    ?: currentProxy?.let { "${engineProtocolLabel(it.type)} · ${it.displayName()}" }
                if (text != null) Text(text)
            },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * MasterDNS (DNS tunnel) editor: the tunnel domain(s), the shared encryption key + cipher, and the DNS
 * resolvers that reach them. The client carries TCP inside ordinary DNS queries to the MasterDnsVPN
 * server and serves a local SOCKS5 the TUN bridge consumes directly. Several resolvers are the point
 * of the protocol — it spreads traffic across all of them, duplicates packets on lossy links and drops
 * resolvers that stop answering — so the field takes a list.
 */
private fun LazyListScope.masterDnsSection(
    config: MasterDnsConfig,
    enabled: Boolean,
    onChange: ((MasterDnsConfig) -> MasterDnsConfig) -> Unit,
) {
    item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = "MasterDNS — туннель через DNS",
                subtitle = "Домен и ключ шифрования от твоего MasterDNS-сервера; резолверы — любые UDP-DNS, которые его дотягивают"
            )
            OutlinedTextField(
                value = config.domains,
                onValueChange = { v -> onChange { it.copy(domains = v) } },
                label = { Text("Домен(ы) туннеля") },
                placeholder = { Text("v.example.com, v2.example.com") },
                enabled = enabled,
                minLines = 1,
                modifier = Modifier.fillMaxWidth()
            )
            VkTurnField(
                value = config.encryptionKey,
                onValueChange = { v -> onChange { it.copy(encryptionKey = v.trim()) } },
                label = "Ключ шифрования",
                placeholder = "содержимое encrypt_key.txt с сервера",
                enabled = enabled
            )
            MasterDnsEncryptionSelector(
                selected = config.encryptionMethod,
                enabled = enabled,
                onSelected = { v -> onChange { it.copy(encryptionMethod = v) } }
            )
            OutlinedTextField(
                value = config.resolvers,
                onValueChange = { v -> onChange { it.copy(resolvers = v) } },
                label = { Text("DNS-резолверы (UDP)") },
                placeholder = { Text("1.1.1.1, 8.8.8.8:53, 192.168.1.0/30") },
                supportingText = {
                    Text("Через запятую или с новой строки. Чем больше живых резолверов, тем стабильнее и быстрее туннель.")
                },
                enabled = enabled,
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            MasterDnsTuningRow(
                config = config,
                enabled = enabled,
                onChange = onChange
            )
        }
    }

    // Optional proxy chained ON TOP of the MasterDNS tunnel: traffic → MasterDNS → proxy → internet (the
    // proxy server is dialled THROUGH the MasterDNS SOCKS), so the public exit is the proxy. Same idea as
    // "proxy over VK-TURN".
    proxyOverTunnelSection(
        tunnel = "MasterDNS",
        exitName = "MasterDNS-сервер",
        proxyLink = config.proxyLink,
        proxyCore = config.proxyCore,
        enabled = enabled,
        onLinkChange = { v -> onChange { it.copy(proxyLink = v) } },
        onCoreChange = { v -> onChange { it.copy(proxyCore = v) } },
    )
}

/**
 * "Proxy over <tunnel>": a VLESS/Trojan/SS server dialled THROUGH the tunnel's local SOCKS, so the public
 * exit is that proxy instead of the tunnel's own server. Shared by the MasterDNS and OpenFlux editors.
 */
private fun LazyListScope.proxyOverTunnelSection(
    tunnel: String,
    exitName: String,
    proxyLink: String,
    proxyCore: ProxyCore,
    enabled: Boolean,
    onLinkChange: (String) -> Unit,
    onCoreChange: (ProxyCore) -> Unit,
) {
    item {
        var proxyOn by remember(proxyLink.isNotBlank()) {
            mutableStateOf(proxyLink.isNotBlank())
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = "Прокси поверх $tunnel",
                subtitle = "VLESS/Trojan/SS, который дозванивается ЧЕРЕЗ туннель $tunnel — выходной IP будет прокси, а не $exitName"
            )
            VkTurnSwitchRow(
                label = "Прокси поверх $tunnel",
                checked = proxyOn,
                enabled = enabled,
                onCheckedChange = { on ->
                    proxyOn = on
                    if (!on) onLinkChange("")
                }
            )
            if (proxyOn) {
                OutlinedTextField(
                    value = proxyLink,
                    onValueChange = onLinkChange,
                    label = { Text(LocalStrings.current.proxyLink) },
                    placeholder = { Text("vless://… / trojan://… / ss://…") },
                    enabled = enabled,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                CoreSelector(
                    selected = proxyCore,
                    enabled = enabled,
                    onSelected = onCoreChange
                )
            }
        }
    }
}

/**
 * Detailed VK-TURN (freeturn + WireGuard) editor. Every field feeds [VkTurnDraft]; the view model
 * rebuilds the freeturn:// link and the sing-box WireGuard outbound from it on each change.
 */
private fun LazyListScope.vkTurnSection(
    draft: VkTurnDraft,
    enabled: Boolean,
    onChange: ((VkTurnDraft) -> VkTurnDraft) -> Unit,
) {
    item {
        VkTurnLinksField(
            value = draft.vkLink,
            enabled = enabled,
            onChange = { v -> onChange { it.copy(vkLink = v) } }
        )
    }

    // VK-TURN transport core: freeturn (default) vs WDTT. WDTT aggregates a single WG flow across the
    // VK call-links via chunk-affinity dispatch; it dials its own wdtt-server and reuses the WG exit below.
    item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = "Транспортное ядро VK-TURN",
                subtitle = "freeturn — стандартный клиент; qWDTT — агрегация одного WG-потока по звонкам, TURN по TCP, маскировка под аудио/видео"
            )
            SettingsDropdown(
                label = "Ядро",
                selectedValue = draft.core.ifBlank { VkTurnConfig.CORE_FREETURN },
                options = listOf(VkTurnConfig.CORE_FREETURN, VkTurnConfig.CORE_WDTT),
                enabled = enabled,
                onValueSelected = { v -> onChange { it.copy(core = v) } },
                valueLabel = { if (it == VkTurnConfig.CORE_WDTT) "qWDTT (агрегация по звонкам)" else "freeturn (стандарт)" }
            )
            if (draft.core == VkTurnConfig.CORE_WDTT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VkTurnField(
                        value = draft.wdttPeer,
                        onValueChange = { v -> onChange { it.copy(wdttPeer = v.trim()) } },
                        label = "IP сервера WDTT",
                        placeholder = "203.0.113.7",
                        enabled = enabled,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.weight(2f)
                    )
                    VkTurnField(
                        value = draft.wdttPort,
                        onValueChange = { v -> onChange { it.copy(wdttPort = v.filter(Char::isDigit)) } },
                        label = "Порт",
                        placeholder = "56000",
                        enabled = enabled,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                }
                VkTurnField(
                    value = draft.wdttPassword,
                    onValueChange = { v -> onChange { it.copy(wdttPassword = v) } },
                    label = "Пароль WDTT",
                    placeholder = "ключ WRAP выводится из пароля",
                    enabled = enabled
                )
                VkTurnField(
                    value = draft.wdttWorkers,
                    onValueChange = { v -> onChange { it.copy(wdttWorkers = v.filter(Char::isDigit)) } },
                    label = "Воркеры WDTT (0 — по умолчанию)",
                    placeholder = "0 — авто; кратно 9, максимум 108",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number
                )
                WdttPlusAdvanced(
                    options = draft.wdttPlus,
                    enabled = enabled,
                    onChange = { transform -> onChange { it.copy(wdttPlus = transform(it.wdttPlus)) } }
                )
            }
        }
    }

    // freeturn-only transport/exit section — entirely hidden for the WDTT core (it connects purely by the
    // wdtt-server IP[:port] above and fetches its WireGuard config from the server).
    if (draft.core != VkTurnConfig.CORE_WDTT) item {
        val isWdtt = false
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = LocalStrings.current.freeturnTransportSection,
                subtitle = LocalStrings.current.freeturnTransportSubtitle
            )
            // freeturn-specific peer/transport/obfuscation fields — hidden for the WDTT core, which uses
            // its own wdtt-server + password block above.
            if (!isWdtt) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VkTurnField(
                        value = draft.peerHost,
                        onValueChange = { v -> onChange { it.copy(peerHost = v) } },
                        label = LocalStrings.current.serverHost,
                        placeholder = "203.0.113.7",
                        enabled = enabled,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.weight(2f)
                    )
                    VkTurnField(
                        value = draft.peerPort,
                        onValueChange = { v -> onChange { it.copy(peerPort = v.filter(Char::isDigit)) } },
                        label = LocalStrings.current.port,
                        placeholder = "56000",
                        enabled = enabled,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                }
                SettingsDropdown(
                    label = LocalStrings.current.transportToRelay,
                    selectedValue = draft.transport.ifBlank { "tcp" },
                    options = listOf("tcp", "udp"),
                    enabled = enabled,
                    onValueSelected = { v -> onChange { it.copy(transport = v) } },
                    valueLabel = { it }
                )
            }
            // Exit outbound. WireGuard/AmneziaWG are UDP (freeturn udprelay); a proxy exit is TCP
            // (freeturn tcpfwd). The freeturn payload mode is derived from this choice in the
            // composer, so it is set here too to keep the stored draft consistent.
            SettingsDropdown(
                label = LocalStrings.current.modeTunnelPayload,
                selectedValue = draft.outbound.ifBlank { VkTurnConfig.OUTBOUND_WIREGUARD },
                options = listOf(
                    VkTurnConfig.OUTBOUND_WIREGUARD,
                    VkTurnConfig.OUTBOUND_AMNEZIAWG,
                    VkTurnConfig.OUTBOUND_PROXY,
                ),
                enabled = enabled,
                onValueSelected = { v ->
                    onChange { it.copy(outbound = v, mode = if (v == VkTurnConfig.OUTBOUND_PROXY) "tcp" else "udp") }
                },
                valueLabel = { o ->
                    when (o) {
                        VkTurnConfig.OUTBOUND_WIREGUARD -> "WireGuard (udp)"
                        VkTurnConfig.OUTBOUND_AMNEZIAWG -> "AmneziaWG (udp)"
                        else -> "Proxy · vless/trojan/ss (tcp)"
                    }
                }
            )
            // Obfuscation + stream count are freeturn-only knobs; the WDTT core sets its own obf/WRAP
            // from the password and scales via "workers" above.
            if (!isWdtt) {
                SettingsDropdown(
                    label = LocalStrings.current.obfuscationProfile,
                    selectedValue = draft.obfProfile.ifBlank { "rtpopus" },
                    // The obf profile MUST match the server (panel): rtpopus2 needs a freeturn 1.3+ server,
                    // rtpopus3 a 1.4+ one — pick one the panel/VPS also speaks, else the obf desyncs.
                    options = listOf("none", "rtpopus", "rtpopus2", "rtpopus3"),
                    enabled = enabled,
                    onValueSelected = { v -> onChange { it.copy(obfProfile = v) } },
                    valueLabel = { it }
                )
                VkTurnField(
                    value = draft.obfKey,
                    onValueChange = { v -> onChange { it.copy(obfKey = v) } },
                    label = LocalStrings.current.obfuscationKey,
                    placeholder = "64 hex characters",
                    enabled = enabled
                )
                VkTurnField(
                    value = draft.streams,
                    onValueChange = { v -> onChange { it.copy(streams = v.filter(Char::isDigit)) } },
                    label = LocalStrings.current.streamsParallel,
                    placeholder = "10 (default) — more = faster, more VK churn",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number
                )
                // Multi-server: a toggle enables running extra freeturn:// servers (one per line, up to
                // 5) ALONGSIDE the primary, load-balanced per connection. WireGuard exit only. The VK
                // call links are PARTITIONED across servers, so for a real speed gain add MORE VK call
                // links above (each server takes a share); one shared call can't be split for more speed.
                if (draft.outbound == VkTurnConfig.OUTBOUND_WIREGUARD) {
                    VkTurnSwitchRow(
                        label = "Несколько серверов (ускорение)",
                        checked = draft.freeturnMultiServer,
                        enabled = enabled,
                        onCheckedChange = { v -> onChange { it.copy(freeturnMultiServer = v) } }
                    )
                    if (draft.freeturnMultiServer) {
                        val extraLines = draft.extraFreeturnUris.split('\n')
                            .map { it.trim() }.filter { it.startsWith("freeturn://", ignoreCase = true) }
                        val overCap = extraLines.size > 5
                        OutlinedTextField(
                            value = draft.extraFreeturnUris,
                            onValueChange = { v -> onChange { it.copy(extraFreeturnUris = v) } },
                            label = { Text("Доп. серверы freeturn (до 5, по одной ссылке в строке)") },
                            placeholder = { Text("freeturn://…") },
                            enabled = enabled,
                            minLines = 2,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            if (overCap) "Слишком много серверов — будут использованы первые 5 доп. (всего 6)."
                            else "Всего серверов: ${extraLines.size + 1}. Для прироста скорости добавь больше VK-ссылок выше — они делятся между серверами.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overCap) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // WireGuard/AmneziaWG key block — hidden for the WDTT core (keys come from the server, not the user).
    if (draft.core != VkTurnConfig.CORE_WDTT && draft.outbound != VkTurnConfig.OUTBOUND_PROXY) item {
        val isAwg = draft.outbound == VkTurnConfig.OUTBOUND_AMNEZIAWG
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = if (isAwg) "AmneziaWG" else "WireGuard",
                subtitle = LocalStrings.current.wireguardSubtitle
            )
            VkTurnField(
                value = draft.wgPrivateKey,
                onValueChange = { v -> onChange { it.copy(wgPrivateKey = v.trim()) } },
                label = LocalStrings.current.privateKey,
                placeholder = "client private key (base64)",
                enabled = enabled
            )
            VkTurnField(
                value = draft.wgPeerPublicKey,
                onValueChange = { v -> onChange { it.copy(wgPeerPublicKey = v.trim()) } },
                label = LocalStrings.current.peerPublicKey,
                placeholder = "server public key (base64)",
                enabled = enabled
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VkTurnField(
                    value = draft.wgAddress,
                    onValueChange = { v -> onChange { it.copy(wgAddress = v.trim()) } },
                    label = LocalStrings.current.addressField,
                    placeholder = "10.7.1.2/32",
                    enabled = enabled,
                    modifier = Modifier.weight(2f)
                )
                VkTurnField(
                    value = draft.wgMtu,
                    onValueChange = { v -> onChange { it.copy(wgMtu = v.filter(Char::isDigit)) } },
                    label = "MTU",
                    placeholder = "1280",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VkTurnField(
                    value = draft.wgDns,
                    onValueChange = { v -> onChange { it.copy(wgDns = v.trim()) } },
                    label = LocalStrings.current.dns,
                    placeholder = "1.1.1.1",
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                )
                VkTurnField(
                    value = draft.listenPort,
                    onValueChange = { v -> onChange { it.copy(listenPort = v.filter(Char::isDigit)) } },
                    label = LocalStrings.current.listenPort,
                    placeholder = "9000",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VkTurnField(
                    value = draft.wgAllowedIps,
                    onValueChange = { v -> onChange { it.copy(wgAllowedIps = v.trim()) } },
                    label = LocalStrings.current.allowedIps,
                    placeholder = "0.0.0.0/0",
                    enabled = enabled,
                    modifier = Modifier.weight(2f)
                )
                VkTurnField(
                    value = draft.wgKeepalive,
                    onValueChange = { v -> onChange { it.copy(wgKeepalive = v.filter(Char::isDigit)) } },
                    label = "Keepalive",
                    placeholder = "25",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
            }
            if (isAwg) {
                // AmneziaWG obfuscation knobs (Jc/Jmin/Jmax/S1/S2/H1..H4) — must match the server.
                // H1..H4 are magic-header VALUES OR RANGES ("1000000-2000000"), which is what
                // AmneziaWG 2.0 generates, so those four fields must keep the dash — a digits-only
                // filter silently turned a pasted range into one giant number that matches nothing.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VkTurnField(draft.awgJc, { v -> onChange { it.copy(awgJc = v.filter(Char::isDigit)) } }, "Jc", "4", enabled, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgJmin, { v -> onChange { it.copy(awgJmin = v.filter(Char::isDigit)) } }, "Jmin", "40", enabled, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgJmax, { v -> onChange { it.copy(awgJmax = v.filter(Char::isDigit)) } }, "Jmax", "70", enabled, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VkTurnField(draft.awgS1, { v -> onChange { it.copy(awgS1 = v.filter(Char::isDigit)) } }, "S1", "0", enabled, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgS2, { v -> onChange { it.copy(awgS2 = v.filter(Char::isDigit)) } }, "S2", "0", enabled, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VkTurnField(draft.awgH1, { v -> onChange { it.copy(awgH1 = v.filter { c -> c.isDigit() || c == '-' }) } }, "H1", "1", enabled, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgH2, { v -> onChange { it.copy(awgH2 = v.filter { c -> c.isDigit() || c == '-' }) } }, "H2", "2", enabled, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgH3, { v -> onChange { it.copy(awgH3 = v.filter { c -> c.isDigit() || c == '-' }) } }, "H3", "3", enabled, modifier = Modifier.weight(1f))
                    VkTurnField(draft.awgH4, { v -> onChange { it.copy(awgH4 = v.filter { c -> c.isDigit() || c == '-' }) } }, "H4", "4", enabled, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // Proxy exit (vless/vmess/trojan/ss) — used when outbound == proxy; dialled THROUGH the
    // freeturn TCP listener (mode=tcp).
    if (draft.outbound == VkTurnConfig.OUTBOUND_PROXY) item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = LocalStrings.current.proxyOverVkturn,
                subtitle = LocalStrings.current.proxyOverVkturnSubtitle
            )
            OutlinedTextField(
                value = draft.outboundProxyLink,
                onValueChange = { v -> onChange { it.copy(outboundProxyLink = v) } },
                label = { Text(LocalStrings.current.proxyLink) },
                placeholder = { Text("vless://… / trojan://… / ss://…") },
                enabled = enabled,
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            CoreSelector(
                selected = draft.proxyCore,
                enabled = enabled,
                onSelected = { v -> onChange { it.copy(proxyCore = v) } }
            )
        }
    }

    // Optional proxy chained ON TOP of the tunnel — WireGuard AND AmneziaWG (a proxy exit needs no
    // second hop). A toggle enables or disables it; turning it off clears the link so the composer
    // falls back to the plain tunnel.
    if (draft.outbound != VkTurnConfig.OUTBOUND_PROXY) item {
        var proxyEnabled by remember(draft.chainProxyLink.isNotBlank()) {
            mutableStateOf(draft.chainProxyLink.isNotBlank())
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = LocalStrings.current.proxyOverVkturn,
                subtitle = LocalStrings.current.proxyOverVkturnSubtitle
            )
            VkTurnSwitchRow(
                label = LocalStrings.current.enableProxy,
                checked = proxyEnabled,
                enabled = enabled,
                onCheckedChange = { on ->
                    proxyEnabled = on
                    if (!on) onChange { it.copy(chainProxyLink = "") }
                }
            )
            if (proxyEnabled) {
                OutlinedTextField(
                    value = draft.chainProxyLink,
                    onValueChange = { v -> onChange { it.copy(chainProxyLink = v) } },
                    label = { Text(LocalStrings.current.proxyLink) },
                    placeholder = { Text("vless://… / trojan://… / ss://…") },
                    enabled = enabled,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                CoreSelector(
                    selected = draft.proxyCore,
                    enabled = enabled,
                    onSelected = { v -> onChange { it.copy(proxyCore = v) } }
                )
            }
        }
    }
}

/**
 * Live install-log area shared by the WDTT and MasterDNS installer dialogs. The lines are both
 * hand-selectable (wrapped in a [SelectionContainer]) and copyable in one tap via the "Копировать"
 * button — so the user can paste the full SSH log when reporting an install problem.
 */
@Composable
internal fun InstallLogView(log: List<String>, logScroll: ScrollState) {
    if (log.isEmpty()) return
    val clipboard = LocalClipboardManager.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Лог установки",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        TextButton(onClick = { clipboard.setText(AnnotatedString(log.joinToString("\n"))) }) {
            Text("Копировать")
        }
    }
    SelectionContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 160.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(8.dp)
                .verticalScroll(logScroll)
        ) {
            log.forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = LocalContentColor.current
                )
            }
        }
    }
}

/**
 * OpenFlux editor: the carrier (Yandex Docs or a MAX call) with its coordinates, the DNS server reached
 * through the tunnel. The client serves a local SOCKS5 the TUN bridge consumes directly.
 */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.openFluxSection(
    config: OpenFluxConfig,
    enabled: Boolean,
    onChange: ((OpenFluxConfig) -> OpenFluxConfig) -> Unit,
) {
    item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = "OpenFlux — туннель через сервисы",
                subtitle = "TCP-туннель до твоей выходной ноды на VPS: пакеты идут через Яндекс Документы или звонок в MAX"
            )
            // All three carriers on screen at once: behind a dropdown the new-editor one went unnoticed.
            Text(
                text = "Транспорт",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OpenFluxConfig.TRANSPORTS.forEach { transport ->
                    FilterChip(
                        selected = config.transport == transport,
                        onClick = { onChange { it.copy(transport = transport) } },
                        enabled = enabled,
                        label = {
                            Text(
                                when (transport) {
                                    OpenFluxConfig.TRANSPORT_MAX -> "MAX (звонок)"
                                    OpenFluxConfig.TRANSPORT_VYANDEX -> "Яндекс Документы · новый редактор"
                                    OpenFluxConfig.TRANSPORT_MAILRU -> "Mail.ru Документы"
                                    OpenFluxConfig.TRANSPORT_CUPS -> "cups.online (комната собеседования)"
                                    else -> "Яндекс Документы · старый редактор"
                                }
                            )
                        }
                    )
                }
            }
            if (config.usesMax()) {
                VkTurnField(
                    value = config.maxToken,
                    onValueChange = { v -> onChange { it.copy(maxToken = v.trim()) } },
                    label = "Твой токен MAX (веб)",
                    placeholder = "токен аккаунта, с которого звонит клиент",
                    enabled = enabled
                )
                VkTurnField(
                    value = config.maxUid,
                    onValueChange = { v -> onChange { it.copy(maxUid = v.filter(Char::isDigit)) } },
                    label = "ID аккаунта выходной ноды в MAX",
                    placeholder = "кому звонить; у ноды свой токен",
                    enabled = enabled,
                    isError = config.maxUid.isNotBlank() && config.maxUid.toLongOrNull() == null,
                    keyboardType = KeyboardType.Number
                )
            } else {
                OutlinedTextField(
                    value = config.docUrl,
                    onValueChange = { v -> onChange { it.copy(docUrl = v.trim()) } },
                    label = {
                        Text(
                            when (config.transport) {
                                OpenFluxConfig.TRANSPORT_MAILRU -> "Публичная ссылка на документ Mail.ru"
                                OpenFluxConfig.TRANSPORT_CUPS -> "Ссылка на комнату cups.online"
                                else -> "Ссылка на Яндекс Документ"
                            }
                        )
                    },
                    placeholder = {
                        Text(
                            when (config.transport) {
                                OpenFluxConfig.TRANSPORT_MAILRU -> "https://cloud.mail.ru/public/…"
                                OpenFluxConfig.TRANSPORT_CUPS -> "https://interview.cups.online/live-coding/…"
                                else -> "https://docs.yandex.ru/…"
                            }
                        )
                    },
                    supportingText = {
                        Text(
                            if (config.transport == OpenFluxConfig.TRANSPORT_MAILRU) {
                                "Документ в Облаке Mail.ru, открытый по ссылке на редактирование. Ту же ссылку получает выходная нода."
                            } else if (config.transport == OpenFluxConfig.TRANSPORT_CUPS) {
                                "Комната live-coding на interview.cups.online. Ту же ссылку получает выходная нода."
                            } else if (config.transport == OpenFluxConfig.TRANSPORT_VYANDEX) {
                                "Документ в НОВОМ редакторе Яндекса. Ту же ссылку и тот же транспорт получает выходная нода."
                            } else {
                                "Документ в СТАРОМ редакторе Яндекса (переключается в настройках интерфейса). Ту же ссылку получает выходная нода."
                            }
                        )
                    },
                    enabled = enabled,
                    minLines = 1,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            VkTurnField(
                value = config.dnsServer,
                onValueChange = { v -> onChange { it.copy(dnsServer = v.trim()) } },
                label = "DNS через туннель",
                placeholder = "1.1.1.1:53; пусто — DNS устройства (утекает провайдеру)",
                enabled = enabled,
                keyboardType = KeyboardType.Uri
            )
            VkTurnSwitchRow("Подробный журнал ядра", config.debug, enabled) { v ->
                onChange { it.copy(debug = v) }
            }
            Text(
                "OpenFlux сам трафик не шифрует — остаётся только шифрование сайтов (HTTPS); для полного " +
                    "шифрования включи прокси поверх OpenFlux ниже. Скорость невысокая: это исследовательский " +
                    "туннель на случай, когда остальное заблокировано.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // Proxy over OpenFlux — also the way to get encryption end to end: OpenFlux itself carries plain packets.
    proxyOverTunnelSection(
        tunnel = "OpenFlux",
        exitName = "выходная нода OpenFlux",
        proxyLink = config.proxyLink,
        proxyCore = config.proxyCore,
        enabled = enabled,
        onLinkChange = { v -> onChange { it.copy(proxyLink = v) } },
        onCoreChange = { v -> onChange { it.copy(proxyCore = v) } },
    )
}

private fun LazyListScope.snolcSection(
    config: SnolcConfig,
    enabled: Boolean,
    onChange: ((SnolcConfig) -> SnolcConfig) -> Unit,
) {
    item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(
                title = "snolc — туннель до своей ноды",
                subtitle = "Noise NK поверх TCP: вставь ссылку snolc:// от автоустановки или заполни поля вручную"
            )
            VkTurnField(
                value = "",
                onValueChange = { v ->
                    SnolcConfig.parseUri(v)?.let { (c, _) ->
                        onChange { it.copy(host = c.host, port = c.port, publicKey = c.publicKey) }
                    }
                },
                label = "Ссылка snolc://",
                placeholder = "snolc://host:443?key=…  (вставь — поля ниже заполнятся)",
                enabled = enabled,
                keyboardType = KeyboardType.Uri
            )
            VkTurnField(
                value = config.host,
                onValueChange = { v -> onChange { it.copy(host = v.trim()) } },
                label = "Хост ноды",
                placeholder = "IP или домен VPS",
                enabled = enabled,
                keyboardType = KeyboardType.Uri
            )
            VkTurnField(
                value = config.port.toString(),
                onValueChange = { v -> onChange { it.copy(port = v.filter(Char::isDigit).toIntOrNull() ?: 0) } },
                label = "Порт",
                placeholder = "443",
                enabled = enabled,
                keyboardType = KeyboardType.Number
            )
            VkTurnField(
                value = config.publicKey,
                onValueChange = { v -> onChange { it.copy(publicKey = v.trim()) } },
                label = "Публичный ключ ноды (hex, 64 символа)",
                placeholder = "64 шестнадцатеричных символа",
                enabled = enabled,
                isError = config.publicKey.isNotBlank() && !SnolcConfig(host = "x", publicKey = config.publicKey).isComplete()
            )
            VkTurnSwitchRow("Подробный журнал ядра", config.debug, enabled) { v ->
                onChange { it.copy(debug = v) }
            }
            Text(
                "Трафик между приложением и нодой шифруется Noise; ключ ноды — секрет ссылки. " +
                    "Через ноду идёт TCP, QUIC блокируется.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    proxyOverTunnelSection(
        tunnel = "snolc",
        exitName = "нода snolc",
        proxyLink = config.proxyLink,
        proxyCore = config.proxyCore,
        enabled = enabled,
        onLinkChange = { v -> onChange { it.copy(proxyLink = v) } },
        onCoreChange = { v -> onChange { it.copy(proxyCore = v) } },
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SettingsDropdown(
    label: String,
    selectedValue: String,
    options: List<String>,
    enabled: Boolean,
    onValueSelected: (String) -> Unit,
    valueLabel: (String) -> String
) {
    var expanded by remember { mutableStateOf(false) }
    val canExpand = enabled && options.size > 1

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (canExpand) expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = valueLabel(selectedValue),
            onValueChange = {},
            label = { Text(label) },
            enabled = enabled,
            readOnly = true,
            singleLine = true,
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, canExpand)
                .fillMaxWidth()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(valueLabel(option)) },
                    onClick = {
                        onValueSelected(option)
                        expanded = false
                    },
                    leadingIcon = {
                        if (option == selectedValue) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        }
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

@Composable
private fun Vp8OptionsCard(
    fps: Int,
    batch: Int,
    enabled: Boolean,
    onFpsChanged: (String) -> Unit,
    onBatchChanged: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(
            title = LocalStrings.current.vp8Options,
            subtitle = LocalStrings.current.vp8OptionsSubtitle
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NumericTextField(
                value = fps,
                label = "FPS",
                enabled = enabled,
                onValueChange = onFpsChanged,
                modifier = Modifier.weight(1f)
            )
            NumericTextField(
                value = batch,
                label = "Batch",
                enabled = enabled,
                onValueChange = onBatchChanged,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    enabled: Boolean,
    isError: Boolean,
    supportingText: String?,
    leadingIcon: ImageVector,
    onClear: () -> Unit,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions(),
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        enabled = enabled,
        isError = isError,
        singleLine = true,
        leadingIcon = { Icon(leadingIcon, contentDescription = null) },
        supportingText = supportingText?.let { { Text(it) } },
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            if (value.isNotEmpty() && enabled) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = "Clear")
                }
            }
        }
    )
}

@Composable
private fun NumericTextField(
    value: Int,
    label: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value.takeIf { it > 0 }?.toString().orEmpty(),
        onValueChange = onValueChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next
        ),
        modifier = modifier
    )
}

@Composable
private fun ActionsBar(
    modifier: Modifier = Modifier,
    showDelete: Boolean,
    isSaving: Boolean,
    isFormValid: Boolean,
    onDelete: () -> Unit,
    onSave: () -> Unit
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showDelete) {
            OutlinedIconButton(
                onClick = onDelete,
                modifier = Modifier.size(56.dp),
                enabled = !isSaving,
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = "Delete")
            }

            Spacer(modifier = Modifier.width(14.dp))
        }

        Button(
            onClick = onSave,
            modifier = Modifier
                .weight(1f)
                .height(56.dp),
            enabled = !isSaving && isFormValid,
            shape = CircleShape.copy(all = androidx.compose.foundation.shape.CornerSize(28.dp))
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(LocalStrings.current.save, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun roomIdPlaceholder(provider: String): String {
    return when (LocationConfig.normalizeProvider(provider)) {
        LocationConfig.PROVIDER_TELEMOST -> "12345678901234"
        LocationConfig.PROVIDER_JAZZ -> "room id or any"
        LocationConfig.PROVIDER_WB_STREAM -> "123e4567-e89b-12d3-a456-426614174000"
        LocationConfig.PROVIDER_JITSI -> "https://meet.example.com/room"
        else -> "room id"
    }
}

private fun roomIdLabel(provider: String): String {
    return if (isJitsiProvider(provider)) "Room URL" else "Room ID"
}

private fun roomKeyboardType(provider: String): KeyboardType {
    return if (isJitsiProvider(provider)) KeyboardType.Uri else KeyboardType.Text
}

private fun isJitsiProvider(provider: String): Boolean {
    return LocationConfig.normalizeProvider(provider) == LocationConfig.PROVIDER_JITSI
}

private enum class ConnectionType(val label: String) {
    Service("Service"),
    Jitsi("Jitsi")
}

private fun isBadVkCallLink(value: String): Boolean {
    val v = value.trim()
    if (v.isEmpty()) return false
    val isUrl = v.startsWith("http://", ignoreCase = true) || v.startsWith("https://", ignoreCase = true)
    return isUrl && !v.contains("/call/join/", ignoreCase = true)
}

@Composable
private fun VkTurnLinksField(
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit
) {
    val maxLinks = 5
    val lines = value.split('\n', ',').map { it.trim() }
    fun line(i: Int) = lines.getOrElse(i) { "" }
    fun setLine(i: Int, v: String) {
        val list = MutableList(maxOf(maxLinks, lines.size)) { line(it) }
        list[i] = v
        onChange(list.joinToString("\n").trimEnd('\n'))
    }
    var expanded by remember {
        mutableStateOf((1 until maxLinks).any { line(it).isNotBlank() })
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionTitle(
            title = LocalStrings.current.vkCallLinksSection,
            subtitle = LocalStrings.current.vkCallLinksSubtitle
        )
        VkTurnField(
            value = line(0),
            onValueChange = { setLine(0, it) },
            label = LocalStrings.current.vkCallLink,
            placeholder = "https://vk.com/call/join/…",
            enabled = enabled,
            isError = isBadVkCallLink(line(0))
        )
        VkTurnSwitchRow(LocalStrings.current.additionalCalls, expanded, enabled) { expanded = it }
        if (expanded) {
            for (i in 1 until maxLinks) {
                VkTurnField(
                    value = line(i),
                    onValueChange = { setLine(i, it) },
                    label = LocalStrings.current.vkCallLinkNumbered(i + 1),
                    placeholder = "https://vk.com/call/join/…",
                    enabled = enabled,
                    isError = isBadVkCallLink(line(i))
                )
            }
        }
    }
}

@Composable
private fun VkTurnField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    enabled: Boolean,
    isError: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        enabled = enabled,
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Next
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun VkTurnSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun WdttPlusAdvanced(
    options: WdttPlusOptions,
    enabled: Boolean,
    onChange: ((WdttPlusOptions) -> WdttPlusOptions) -> Unit
) {
    var expanded by remember { mutableStateOf(options.copy(rawMode = false, rawPort = 0) != WdttPlusOptions()) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Режим подключения",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            listOf(false to "WG", true to "Raw").forEach { (raw, label) ->
                FilterChip(
                    selected = options.rawMode == raw,
                    onClick = { onChange { it.copy(rawMode = raw) } },
                    enabled = enabled,
                    label = { Text(label, style = MaterialTheme.typography.titleMedium) },
                    modifier = Modifier.weight(1f).height(48.dp)
                )
            }
        }
        Text(
            text = if (options.rawMode) "Raw — без WireGuard, быстрее" else "WG — WireGuard, любой сервер",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (options.rawMode) {
            VkTurnField(
                value = options.rawPort.takeIf { it > 0 }?.toString().orEmpty(),
                onValueChange = { v -> onChange { it.copy(rawPort = v.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) } },
                label = "Raw-порт сервера",
                placeholder = WdttPlusOptions.DEFAULT_RAW_PORT.toString(),
                enabled = enabled,
                keyboardType = KeyboardType.Number
            )
            Text(
                text = "Для сервера включите режим raw (-listen-raw); ранее настроенный сервер нужно изменить вручную.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        VkTurnSwitchRow("Расширенные настройки qWDTT", expanded, enabled) { expanded = it }
        if (!expanded) return@Column

        VkTurnSwitchRow("TURN по TCP (если сеть режет UDP к VK, напр. Ростелеком)", options.rtNetworkMode, enabled) { v ->
            onChange { it.copy(rtNetworkMode = v) }
        }
        VkTurnSwitchRow("Способ VK Teams (без аккаунта VK и без ссылки на звонок)", options.vkTeams, enabled) { v ->
            onChange { it.copy(vkTeams = v) }
        }
        VkTurnSwitchRow("Маскировка MIX (звук + видео в одном звонке)", options.obfsMiks, enabled) { v ->
            onChange { it.copy(obfsMiks = v) }
        }
        VkTurnSwitchRow("Маскировка под видео (действует без MIX)", options.obfsVideo, enabled && !options.obfsMiks) { v ->
            onChange { it.copy(obfsVideo = v) }
        }
        SettingsDropdown(
            label = "DNS для VK",
            selectedValue = options.goDns.ifBlank { "yandex" },
            options = listOf("yandex", "cloudflare", "google", "doh-yandex", "doh-cloudflare", "doh-google"),
            enabled = enabled,
            onValueSelected = { v -> onChange { it.copy(goDns = if (v == "yandex") "" else v) } },
            valueLabel = { it }
        )
        VkTurnSwitchRow("Старый анонимный путь VK (legacy)", options.vkAnonLegacy, enabled) { v ->
            onChange { it.copy(vkAnonLegacy = v) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VkTurnField(
                value = options.turnHost,
                onValueChange = { v -> onChange { it.copy(turnHost = v.trim()) } },
                label = "IP TURN (вручную)",
                placeholder = "пусто — от VK",
                enabled = enabled,
                keyboardType = KeyboardType.Uri,
                modifier = Modifier.weight(2f)
            )
            VkTurnField(
                value = options.turnPort,
                onValueChange = { v -> onChange { it.copy(turnPort = v.filter(Char::isDigit)) } },
                label = "Порт",
                placeholder = "авто",
                enabled = enabled,
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AdvancedCoreSection(
    core: ProxyCore,
    advanced: AdvancedCoreConfig,
    enabled: Boolean,
    onChange: ((AdvancedCoreConfig) -> AdvancedCoreConfig) -> Unit
) {
    var expanded by remember { mutableStateOf(advanced != AdvancedCoreConfig()) }
    val coreName = if (core == ProxyCore.Xray) "Xray" else "sing-box"
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VkTurnSwitchRow(LocalStrings.current.advancedCoreSettings(coreName), expanded, enabled) { expanded = it }
        if (expanded) {
            VkTurnSwitchRow(LocalStrings.current.muxMultiplex, advanced.muxEnabled, enabled) { v ->
                onChange { it.copy(muxEnabled = v) }
            }
            if (advanced.muxEnabled) {
                if (core == ProxyCore.SingBox) {
                    SettingsDropdown(
                        label = LocalStrings.current.muxProtocol,
                        selectedValue = advanced.muxProtocol.ifBlank { "h2mux" },
                        options = listOf("h2mux", "smux", "yamux"),
                        enabled = enabled,
                        onValueSelected = { v -> onChange { it.copy(muxProtocol = v) } },
                        valueLabel = { it }
                    )
                }
                VkTurnField(
                    value = advanced.muxMaxStreams.toString(),
                    onValueChange = { v ->
                        onChange { it.copy(muxMaxStreams = v.filter(Char::isDigit).toIntOrNull() ?: 8) }
                    },
                    label = LocalStrings.current.maxStreamsField,
                    placeholder = "8",
                    enabled = enabled,
                    keyboardType = KeyboardType.Number
                )
            }
            VkTurnSwitchRow("TCP Fast Open", advanced.tcpFastOpen, enabled) { v ->
                onChange { it.copy(tcpFastOpen = v) }
            }
            VkTurnSwitchRow(LocalStrings.current.sniffDestination, advanced.sniff, enabled) { v ->
                onChange { it.copy(sniff = v) }
            }
            VkTurnSwitchRow(LocalStrings.current.tlsFragmentXray, advanced.tlsFragment, enabled) { v ->
                onChange { it.copy(tlsFragment = v) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoreSelector(
    selected: ProxyCore,
    enabled: Boolean,
    singBoxLocked: Boolean = false,
    onSelected: (ProxyCore) -> Unit
) {
    val options = listOf(ProxyCore.Auto, ProxyCore.SingBox, ProxyCore.Xray)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(
            title = LocalStrings.current.coreSection,
            subtitle = if (singBoxLocked) LocalStrings.current.coreSubtitleXrayOnly else LocalStrings.current.coreSubtitle
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, core ->
                val itemEnabled = enabled && !(singBoxLocked && core == ProxyCore.SingBox)
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = selected == core,
                    onClick = { onSelected(core) },
                    enabled = itemEnabled,
                    label = {
                        Text(
                            text = coreLabel(core),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MasterDnsEncryptionSelector(
    selected: Int,
    enabled: Boolean,
    onSelected: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Шифрование (как на сервере)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MasterDnsConfig.ENCRYPTION_LABELS.forEachIndexed { value, label ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelected(value) },
                    enabled = enabled,
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MasterDnsTuningRow(
    config: MasterDnsConfig,
    enabled: Boolean,
    onChange: ((MasterDnsConfig) -> MasterDnsConfig) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Выбор резолверов",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MASTER_DNS_BALANCING_LABELS.forEach { (value, label) ->
                FilterChip(
                    selected = config.balancingStrategy == value,
                    onClick = { onChange { it.copy(balancingStrategy = value) } },
                    enabled = enabled,
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        Text(
            text = "Дублирование пакетов",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(0 to "По умолчанию", 1 to "1×", 2 to "2×", 3 to "3×", 4 to "4×").forEach { (value, label) ->
                FilterChip(
                    selected = config.packetDuplication == value,
                    onClick = { onChange { it.copy(packetDuplication = value) } },
                    enabled = enabled,
                    label = { Text(label, maxLines = 1) }
                )
            }
        }
        Text(
            text = "Больше копий — выше шанс доставки на рваном канале, но и трафика больше.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val MASTER_DNS_BALANCING_LABELS = listOf(
    0 to "По умолчанию",
    1 to "Случайно",
    3 to "Мин. потери",
    4 to "Мин. задержка",
    5 to "Гибрид",
    6 to "Потери → задержка",
    8 to "По кругу среди лучших",
)

private fun coreLabel(core: ProxyCore): String = when (core) {
    ProxyCore.Auto -> stringsFor(LocalizationState.effective).coreAuto
    ProxyCore.SingBox -> "sing-box"
    ProxyCore.Xray -> "Xray"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutingProfileSelector(
    selected: String,
    profiles: List<RoutingProfile>,
    enabled: Boolean,
    onSelected: (String) -> Unit
) {
    val s = LocalStrings.current
    val options = listOf("", RoutingProfile.NONE_ID) + profiles.map { it.id }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(title = s.locationRoutingProfile)
        SettingsDropdown(
            label = s.locationRoutingProfile,
            selectedValue = if (selected in options) selected else "",
            options = options,
            enabled = enabled,
            onValueSelected = onSelected,
            valueLabel = { id ->
                when (id) {
                    "" -> s.locationRoutingGlobalDefault
                    RoutingProfile.NONE_ID -> s.routingProfileNone
                    else -> profiles.firstOrNull { it.id == id }?.displayName() ?: id
                }
            }
        )
    }
}

private fun engineLabel(engine: EngineType): String = when (engine) {
    EngineType.Stealth -> "Stealth"
    EngineType.Standard -> "Standard"
    EngineType.Chain -> "Chain"
    EngineType.VkTurn -> "VK-TURN"
    EngineType.MasterDns -> "MasterDNS"
    EngineType.OpenFlux -> "OpenFlux"
    EngineType.Snolc -> "snolc"
    EngineType.Telemost -> "Telemost"
}

private fun engineSubtitle(engine: EngineType): String = when (engine) {
    EngineType.Stealth -> "olcRTC WebRTC tunnel"
    EngineType.Standard -> "sing-box proxy (VLESS, VMess, Trojan, SS…)"
    EngineType.Chain -> "Proxy wrapped inside the olcRTC tunnel"
    EngineType.VkTurn -> "WireGuard over a VK TURN tunnel (free-turn-proxy)"
    EngineType.MasterDns -> "Туннель через DNS (MasterDnsVPN: несколько резолверов + ARQ)"
    EngineType.OpenFlux -> "TCP-туннель через Яндекс Документы (старый или новый редактор) или звонок MAX до своей выходной ноды"
    EngineType.Snolc -> "Rust-туннель Noise по TCP до своей ноды"
    EngineType.Telemost -> "Telemost Joiner (Android)"
}

private fun engineProtocolLabel(type: String): String = when (type) {
    ProxyProfile.TYPE_VLESS -> "VLESS"
    ProxyProfile.TYPE_VMESS -> "VMess"
    ProxyProfile.TYPE_TROJAN -> "Trojan"
    ProxyProfile.TYPE_SHADOWSOCKS -> "Shadowsocks"
    ProxyProfile.TYPE_AMNEZIAWG -> "AmneziaWG"
    ProxyProfile.TYPE_TRUSTTUNNEL -> "Trust Tunnel"
    ProxyProfile.TYPE_HYSTERIA2 -> "Hysteria2"
    ProxyProfile.TYPE_NAIVE -> "Naive"
    else -> type.uppercase()
}

@Composable
private fun ConnectionTypePicker(
    selectedProvider: String,
    serviceProvider: String,
    enabled: Boolean,
    onProviderSelected: (String) -> Unit
) {
    val normalizedProvider = LocationConfig.normalizeProvider(selectedProvider)
    val selectedIsJitsi = isJitsiProvider(normalizedProvider)
    val normalizedServiceProvider = LocationConfig.normalizeProvider(serviceProvider)
    val options = listOf(ConnectionType.Service, ConnectionType.Jitsi)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionTitle(title = LocalStrings.current.connectionType)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, type ->
                val selected = when (type) {
                    ConnectionType.Service -> !selectedIsJitsi
                    ConnectionType.Jitsi -> selectedIsJitsi
                }
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = selected,
                    onClick = {
                        onProviderSelected(
                            when (type) {
                                ConnectionType.Service -> normalizedServiceProvider
                                ConnectionType.Jitsi -> LocationConfig.PROVIDER_JITSI
                            }
                        )
                    },
                    enabled = enabled,
                    label = {
                        Text(
                            text = type.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ProviderPicker(
    selectedProvider: String,
    enabled: Boolean,
    onProviderSelected: (String) -> Unit
) {
    val selected = LocationConfig.normalizeProvider(selectedProvider)
    val options = LocationConfig.supportedBypassProviders
        .filterNot { it == LocationConfig.PROVIDER_JITSI }

    SettingsDropdown(
        label = "Service",
        selectedValue = selected,
        options = options,
        enabled = enabled,
        onValueSelected = onProviderSelected,
        valueLabel = LocationConfig::providerDisplayName
    )
}

@Composable
private fun TransportPicker(
    selectedProvider: String,
    selectedTransport: String,
    enabled: Boolean,
    onTransportSelected: (String) -> Unit
) {
    val provider = LocationConfig.normalizeProvider(selectedProvider)
    val selected = LocationConfig.normalizeTransport(selectedTransport, provider)
    val options = LocationConfig.supportedTransportsForProvider(provider)

    SettingsDropdown(
        label = "Transport",
        selectedValue = selected,
        options = options,
        enabled = enabled,
        onValueSelected = onTransportSelected,
        valueLabel = LocationConfig::transportDisplayName
    )
}
