package org.olcbox.app.vpn

data class AndroidSplitTunnelSettings(
    val mode: AndroidSplitTunnelMode = AndroidSplitTunnelMode.AllApps,
    val proxyPackages: Set<String> = emptySet(),
    val bypassPackages: Set<String> = emptySet()
)

enum class AndroidSplitTunnelMode(val value: String) {
    AllApps("all_apps"),
    ProxySelected("proxy_selected"),
    BypassSelected("bypass_selected_v2");

    companion object {
        fun fromValue(value: String?): AndroidSplitTunnelMode {
            // Legacy "bypass_selected" (written by the old UI, before the bypass mode was re-added) maps
            // to AllApps: an upgrade must not silently flip routing. The re-enabled bypass mode uses the
            // new "bypass_selected_v2" token, so only an explicit new selection turns it on.
            if (value == "bypass_selected") return AllApps
            return entries.firstOrNull { it.value == value } ?: AllApps
        }
    }
}

enum class AndroidSplitTunnelList {
    Proxy,
    Bypass
}

data class AndroidInstalledApp(
    val packageName: String,
    val label: String,
    /** True for apps with no launcher icon (system/background packages that still hold INTERNET). */
    val isSystem: Boolean = false
)
