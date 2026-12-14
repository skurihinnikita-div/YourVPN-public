package org.olcbox.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.olcbox.app.data.datasource.LocationsDataSourceImpl
import org.olcbox.app.data.datasource.LocationsRepositoryImpl
import org.olcbox.app.data.exporter.AndroidLogExporter
import org.olcbox.app.data.identity.PersistentDeviceIdentityProvider
import org.olcbox.app.data.importer.AndroidConfigImporter
import org.olcbox.app.migration.LegacyMigration
import org.olcbox.app.ui.activities.AndroidMainScreen
import org.olcbox.app.ui.features.home.HomeScreenViewModel
import org.olcbox.app.ui.features.locations.LocationViewModel
import org.olcbox.app.ui.theme.AppTheme
import org.olcbox.app.update.AppUpdateService
import org.olcbox.app.vpn.AndroidVpnManager

class AppActivity : ComponentActivity() {

    private lateinit var vpnManager: AndroidVpnManager
    private lateinit var viewModel: HomeScreenViewModel
    private lateinit var locationViewModel: LocationViewModel

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission handled
    }

    /**
     * Guards against re-prompting immediately when we return from our OWN system battery dialog:
     * set right before launching it, consumed on the next resume. Without it, returning from the
     * dialog would re-enter onResume and re-open the dialog in a loop.
     */
    private var batteryPromptShown = false

    private companion object {
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
    }

    /**
     * Asks to be exempted from Doze/battery optimization so the VPN keeps running.
     * Re-checked on EVERY foreground (not just the first launch): the user or the system (or an app
     * update) may have re-enabled optimization. We only ever skip the prompt right after our own
     * dialog returns; otherwise it reappears on each launch until the exemption is actually granted.
     * Uses ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, which really turns optimization off for the
     * app (the also-available ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS only opens a list).
     */
    private fun maybePromptBatteryOptimization() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        // Real system state, not a cached flag: stop only once actually exempted.
        if (pm.isIgnoringBatteryOptimizations(packageName)) return

        if (batteryPromptShown) {
            // We just came back from our own dialog; don't immediately reopen it.
            batteryPromptShown = false
            return
        }
        batteryPromptShown = true

        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        }.onFailure {
            // Some OEMs block the direct request; fall back to the general exemption list.
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Restored across a config change so a rotation doesn't reopen the battery dialog.
        batteryPromptShown = savedInstanceState?.getBoolean(KEY_BATTERY_PROMPT_SHOWN) == true

        // Request notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Battery-optimization exemption is checked from onResume (see maybePromptBatteryOptimization)
        // so it also fires every time the app returns to the foreground.

        vpnManager = AndroidVpnManager(this)
        val locationsDataSource = LocationsDataSourceImpl(this)
        val locationsRepository = LocationsRepositoryImpl(locationsDataSource)
        val configImporter = AndroidConfigImporter(this)
        val logExporter = AndroidLogExporter(this)
        val updateService = AppUpdateService(
            deviceIdentityProvider = PersistentDeviceIdentityProvider(locationsDataSource)
        )

        viewModel = HomeScreenViewModel(
            vpnManager = vpnManager,
            locationsRepository = locationsRepository,
            configImporter = configImporter,
            logExporter = logExporter
        )
        locationViewModel = LocationViewModel(
            locationsRepository = locationsRepository
        )

        enableEdgeToEdge()
        setContent {
            val dynamicThemeEnabled by vpnManager.dynamicThemeEnabled.collectAsState()

            AppTheme(useDynamicColor = dynamicThemeEnabled) {
                AndroidMainScreen(
                    viewModel = viewModel,
                    locationViewModel = locationViewModel,
                    vpnManager = vpnManager,
                    appUpdateService = updateService
                )
            }
        }

        handleDeepLink(intent)
        maybeWarnUnofficialBuild()
    }

    /**
     * One-time warning when the running build is NOT signed with the official YourVPN release key —
     * i.e. someone repackaged and re-signed the app (ad/spyware injection, "стырили сборку"). This is
     * tamper-evident only: a repacker can patch this out. Shown once per install; acknowledged flag
     * persisted. Official builds short-circuit immediately.
     */
    private fun maybeWarnUnofficialBuild() {
        if (org.olcbox.app.security.IntegrityGuard.isOfficialInstalled(this)) return
        val prefs = getSharedPreferences("yourvpn_integrity", MODE_PRIVATE)
        if (prefs.getBoolean("unofficial_ack", false)) return
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("⚠ Неофициальная сборка / Unofficial build")
            .setMessage(
                "Эта копия your_vpn подписана не ключом разработчика — она могла быть изменена " +
                    "третьими лицами (реклама, слежка, вредонос). Скачайте оригинал:\n" +
                    "github.com/yanisplugg/olcvpn-client\n\n" +
                    "This your_vpn build is NOT signed by the developer and may have been modified by a " +
                    "third party. Get the official app from:\n" +
                    "github.com/yanisplugg/olcvpn-client"
            )
            .setCancelable(false)
            .setPositiveButton("OK") { dialog, _ ->
                prefs.edit().putBoolean("unofficial_ack", true).apply()
                dialog.dismiss()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        // Если настройки только что переехали со старой сборки - предложить её удалить (один раз).
        LegacyMigration.promptLegacyUninstallOnce(this)
        // Reinforce the battery exemption until granted (Doze otherwise kills the tunnel in idle).
        maybePromptBatteryOptimization()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Survive a config change (rotation): otherwise a recreated Activity resets the flag and the
        // battery dialog reopens even though the user is still looking at the first one.
        outState.putBoolean(KEY_BATTERY_PROMPT_SHOWN, batteryPromptShown)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /** Handles yourvpn:// deep links: import/{payload} and control/{start|stop|restart}. */
    private fun handleDeepLink(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (!uri.scheme.equals("yourvpn", ignoreCase = true)) return

        when (uri.host?.lowercase()) {
            // yourvpn://import deep-link removed (URL schemes disabled); internal control links remain.
            "control" -> {
                when (uri.lastPathSegment?.lowercase()) {
                    "start" -> if (!viewModel.state.value.isVpnConnected) viewModel.ToggleVpn()
                    "stop" -> if (viewModel.state.value.isVpnConnected) viewModel.ToggleVpn()
                    "restart" -> viewModel.restartVpnIfRunning()
                    // Widget "Auto" button: raise the signal the Home screen consumes to run the
                    // fastest-server search (needs the app foreground to ping every node + show progress).
                    "auto" -> org.olcbox.app.widget.WidgetAutoSignal.request()
                }
            }
        }
    }
}
