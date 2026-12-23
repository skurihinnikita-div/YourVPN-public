package org.olcbox.app.ui.features.home.neon

import org.olcbox.app.data.model.EngineType
import org.olcbox.app.data.model.LocationConfig
import org.olcbox.app.data.model.ProxyProfile
import org.olcbox.app.data.model.VkTurnConfig

/**
 * Личный кабинет (веб-панель) для входа и управления подпиской: по этой ссылке ведёт стрелка
 * карточки подписки, а когда подписка ещё не добавлена — карточка называется «Войти в личный кабинет».
 */
internal const val PROINSTALLS_CABINET_URL = "https://lk.proinstalls.ru/client/login"

/**
 * Человекочитаемая метка протокола выбранного сервера (VLESS, AmneziaWG, WDTT и т.п.).
 * Берётся из реальных данных локации — для строки «VLESS · 45 ms» на карточке сервера.
 */
internal fun neonProtocolLabel(config: LocationConfig): String = when (config.engine) {
    EngineType.Stealth -> "olcRTC"
    EngineType.Standard, EngineType.Chain -> config.proxy?.let { neonProxyLabel(it.type) } ?: "sing-box"
    EngineType.VkTurn -> when (config.vkturn?.core) {
        VkTurnConfig.CORE_WDTT -> "WDTT"
        else -> "VK-TURN"
    }
    EngineType.MasterDns -> "MasterDNS"
    EngineType.OpenFlux -> "OpenFlux"
    EngineType.Snolc -> "snolc"
    EngineType.Telemost -> "Telemost"
}

private fun neonProxyLabel(type: String): String = when (type) {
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
