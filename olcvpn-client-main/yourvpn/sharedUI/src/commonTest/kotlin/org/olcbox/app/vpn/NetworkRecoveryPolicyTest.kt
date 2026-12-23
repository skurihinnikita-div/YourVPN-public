package org.olcbox.app.vpn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Тесты чистой политики переподключения (Фаза 1). Время передаётся аргументом — прогон
 * детерминирован, Robolectric/устройство не нужны (это и есть причина, по которой политика живёт в
 * `commonMain` без `android.net.*`).
 */
class NetworkRecoveryPolicyTest {

    private fun policy() = NetworkRecoveryPolicy()

    private fun fp(name: String, index: Int = 0) = NetworkFingerprint(name = name, index = index)

    // --- Бэкофф + min-interval (только повторные неудачи) ---

    @Test
    fun backoffGrowsWithPowerAndCapsAtMax() {
        val p = policy()
        // 4 с × 2^attempt (attempt 0..2), затем потолок 30 с.
        assertEquals(10_000L, p.nextRetryDelay()) // 4 с → поднят до min-interval 10 с
        assertEquals(10_000L, p.nextRetryDelay()) // 8 с → поднят до 10 с
        assertEquals(16_000L, p.nextRetryDelay()) // 16 с
        assertEquals(30_000L, p.nextRetryDelay()) // 32 с → кап 30 с
        assertEquals(30_000L, p.nextRetryDelay()) // кап держится
    }

    @Test
    fun resetFailuresRestartsBackoff() {
        val p = policy()
        p.nextRetryDelay()
        p.nextRetryDelay()
        p.nextRetryDelay()
        assertEquals(3, p.failureCount)
        p.resetFailures()
        assertEquals(0, p.failureCount)
        assertEquals(10_000L, p.nextRetryDelay())
    }

    // --- Отпечаток сети ---

    @Test
    fun firstObservationIsReturnedAndResetsFailures() {
        val p = policy()
        val t = p.observeNetwork(fp("Wi-Fi"))
        assertEquals(NetworkChangeKind.Returned, t.kind)
        assertTrue(t.resetFailures)
        assertEquals("Wi-Fi", t.current?.name)
    }

    @Test
    fun sameFingerprintIsSameAndDoesNotReset() {
        val p = policy()
        p.observeNetwork(fp("Wi-Fi", index = 0))
        // Wi-Fi→Wi-Fi смена handle: отпечаток совпадает → «та же» сеть, без реконнекта.
        val t = p.observeNetwork(fp("Wi-Fi", index = 0))
        assertEquals(NetworkChangeKind.Same, t.kind)
        assertFalse(t.resetFailures)
    }

    @Test
    fun transportSwitchIsChangedAndResetsBackoff() {
        val p = policy()
        p.observeNetwork(fp("Wi-Fi"))
        p.nextRetryDelay()
        p.nextRetryDelay()
        assertEquals(2, p.failureCount)

        val t = p.observeNetwork(fp("Mobile"))
        assertEquals(NetworkChangeKind.Changed, t.kind)
        assertTrue(t.resetFailures)
        // Сменили сеть — бэкофф обнулён, ждать 30 с не нужно.
        assertEquals(0, p.failureCount)
    }

    @Test
    fun sameTransportDifferentIndexIsChanged() {
        val p = policy()
        p.observeNetwork(fp("Mobile", index = 1))
        val t = p.observeNetwork(fp("Mobile", index = 2))
        assertEquals(NetworkChangeKind.Changed, t.kind)
        assertTrue(t.resetFailures)
    }

    @Test
    fun networkLossIsLost() {
        val p = policy()
        p.observeNetwork(fp("Wi-Fi"))
        val t = p.observeNetwork(null)
        assertEquals(NetworkChangeKind.Lost, t.kind)
        assertFalse(t.resetFailures)
        assertEquals("wd net down", t.token)
    }

    @Test
    fun tokensCarryWarnMarkerForNtfy() {
        val p = policy()
        // Строки должны начинаться с "wd " — иначе NtfyLogger классифицирует их как INFO и отсечёт
        // порогом WARN (см. ЛОГИ_ФОРМАТ.md).
        assertTrue(p.observeNetwork(fp("Wi-Fi")).token.startsWith("wd "))
        assertTrue(p.observeNetwork(fp("Mobile")).token.startsWith("wd "))
        assertTrue(p.observeNetwork(null).token.startsWith("wd "))
    }

    // --- Кулдаун полного рестарта ---

    @Test
    fun firstFullRestartIsAllowed() {
        val p = policy()
        val plan = p.planFullRestart(requested = true, nowMs = 1_000L)
        assertTrue(plan.fullRestart)
        assertFalse(plan.deferred)
    }

    @Test
    fun fullRestartInsideCooldownIsDeferred() {
        val p = policy()
        assertTrue(p.planFullRestart(requested = true, nowMs = 1_000L).fullRestart)
        val plan = p.planFullRestart(requested = true, nowMs = 1_000L + 60_000L)
        assertFalse(plan.fullRestart)
        assertTrue(plan.deferred)
    }

    @Test
    fun fullRestartAfterCooldownIsAllowed() {
        val p = policy()
        assertTrue(p.planFullRestart(requested = true, nowMs = 1_000L).fullRestart)
        val plan = p.planFullRestart(requested = true, nowMs = 1_000L + 120_000L)
        assertTrue(plan.fullRestart)
        assertFalse(plan.deferred)
    }

    @Test
    fun nonFullRestartIsNeverDeferred() {
        val p = policy()
        val plan = p.planFullRestart(requested = false, nowMs = 1_000L)
        assertFalse(plan.fullRestart)
        assertFalse(plan.deferred)
    }

    @Test
    fun fullRestartBypassesCooldownWhenRequired() {
        val p = policy()
        assertTrue(p.planFullRestart(requested = true, nowMs = 1_000L).fullRestart)
        // Столл TUN/пересборка сплита обязан пройти даже внутри кулдауна.
        val plan = p.planFullRestart(requested = true, nowMs = 1_000L + 60_000L, bypassCooldown = true)
        assertTrue(plan.fullRestart)
        assertFalse(plan.deferred)
        // Но обход всё равно учитывается в кулдауне для следующего обычного запроса.
        val next = p.planFullRestart(requested = true, nowMs = 1_000L + 90_000L)
        assertFalse(next.fullRestart)
        assertTrue(next.deferred)
    }

    // --- Надзор за ядром ---

    @Test
    fun watchdogIntervalRespectsEnergySaver() {
        val p = policy()
        assertEquals(5_000L, p.watchdogIntervalMs(energySaver = false))
        assertEquals(60_000L, p.watchdogIntervalMs(energySaver = true))
    }

    @Test
    fun authTimeoutsEscalateToCriticalAtLimit() {
        val p = policy()
        assertFalse(p.noteAuthTimeout())
        assertFalse(p.noteAuthTimeout())
        assertTrue(p.noteAuthTimeout())
        assertEquals(3, p.authTimeoutCount)
    }

    @Test
    fun authSuccessResetsTimeoutCounter() {
        val p = policy()
        p.noteAuthTimeout()
        p.noteAuthTimeout()
        p.noteAuthSuccess()
        assertFalse(p.noteAuthTimeout())
        assertEquals(1, p.authTimeoutCount)
    }
}
