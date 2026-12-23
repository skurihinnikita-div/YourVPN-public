package org.olcbox.app.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The active-location fingerprint decides whether a subscription refresh must be re-applied to the
 * LIVE tunnel. It must be stable for display-only changes (a panel renaming a server) and for the
 * app-side WireGuard cache that changes on its own, but must change when the panel rotates anything
 * the running core dials with (password, VK hashes, peer).
 */
class LocationConfigFingerprintTest {

    private fun wdtt(password: String = "pw", hashes: String = "hashA,hashB") = LocationConfig(
        name = "AMS8",
        engine = EngineType.VkTurn,
        vkturn = VkTurnConfig(
            core = VkTurnConfig.CORE_WDTT,
            wdttPeer = "203.0.113.7",
            wdttPort = 56000,
            wdttPassword = password,
            vkLink = hashes,
            listenPort = 9000,
        ),
    )

    @Test
    fun identicalConfigsShareFingerprint() {
        assertEquals(wdtt().connectionFingerprint(), wdtt().connectionFingerprint())
    }

    @Test
    fun displayOnlyChangesAreIgnored() {
        val base = wdtt()
        val renamed = base.copy(name = "AMS8 (Новое имя)", description = "описание из панели")
        assertEquals(base.connectionFingerprint(), renamed.connectionFingerprint())
    }

    @Test
    fun cachedWireGuardConfigIsIgnored() {
        val base = wdtt()
        val withCache = base.copy(
            vkturn = base.vkturn!!.copy(wdttWgConfig = "[Interface]\nPrivateKey = c2VjcmV0\n")
        )
        assertEquals(base.connectionFingerprint(), withCache.connectionFingerprint())
    }

    @Test
    fun rotatedPasswordChangesFingerprint() {
        assertNotEquals(
            wdtt().connectionFingerprint(),
            wdtt(password = "новый-пароль").connectionFingerprint()
        )
    }

    @Test
    fun rotatedHashesChangeFingerprint() {
        assertNotEquals(
            wdtt().connectionFingerprint(),
            wdtt(hashes = "hashC,hashD").connectionFingerprint()
        )
    }

    @Test
    fun movedPeerChangesFingerprint() {
        val base = wdtt()
        val moved = base.copy(vkturn = base.vkturn!!.copy(wdttPeer = "198.51.100.9", wdttPort = 56000))
        assertNotEquals(base.connectionFingerprint(), moved.connectionFingerprint())
    }
}
