package org.olcbox.app.data.importer

import org.olcbox.app.data.model.ProxyProfile
import org.olcbox.app.data.model.VkTurnConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Композер обязан переносить ВСЕ параметры AmneziaWG 2.0/3.0, а не только Jc/Jmin/Jmax/S1/S2/H1..H4.
 * Иначе любой round-trip профиля (декомпоз → композ, например при открытии настроек локации или
 * пересборке freeturn://-ссылки) теряет S3/S4, специальные junk-пакеты I1..I5 и прочие ключи 2.0
 * (J1..J3, Itime, ContentPaddingAddition, Rekey*, RandomTrailers, DisableCookies): рукопожатие
 * проходит (S1/S2/H1/H2 совпадают), а данные не идут — ровно случай «в AmneziaVPN работает, а у нас
 * нет».
 */
class VkTurnAwgObfuscationRoundTripTest {

    private fun awgIni(): String = """
        [Interface]
        PrivateKey = priv
        Address = 10.7.1.2/32
        DNS = 1.1.1.1
        MTU = 1280
        Jc = 3
        Jmin = 42
        Jmax = 84
        S1 = 67
        S2 = 33
        S3 = 36
        S4 = 15
        H1 = 98110912-135509537
        H2 = 810406925-1095232917
        H3 = 1099221271-1402852516
        H4 = 1629599815-1931648577
        I1 = <r 227>
        HeaderProtectionKey = AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=
        ContentPaddingAddition = 0x1234-0x5678
        RekeyAfterTime = 120
        RandomTrailers = on
        DisableCookies = on
        Itime = 60
        J1 = <r 100>

        [Peer]
        PublicKey = pub
        Endpoint = 127.0.0.1:9000
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    private fun legacyIni(): String = """
        [Interface]
        PrivateKey = priv
        Address = 10.7.1.2/32
        MTU = 1280
        Jc = 4
        Jmin = 40
        Jmax = 70
        S1 = 0
        S2 = 0
        H1 = 1
        H2 = 2
        H3 = 3
        H4 = 4

        [Peer]
        PublicKey = pub
        Endpoint = 127.0.0.1:9000
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    private fun roundTrip(ini: String): String {
        val original = ProxyProfile(
            type = ProxyProfile.TYPE_AMNEZIAWG,
            server = "127.0.0.1",
            serverPort = 9000,
            awgConfig = ini,
        )
        val draft = VkTurnComposer.decompose(
            VkTurnConfig(outbound = VkTurnConfig.OUTBOUND_AMNEZIAWG),
            original,
        )
        return VkTurnComposer.compose(draft, "test").second.awgConfig
    }

    @Test
    fun awg20ObfuscationSurvivesDecomposeComposeRoundTrip() {
        val rebuilt = roundTrip(awgIni())

        val mustSurvive = listOf(
            "S3 = 36",
            "S4 = 15",
            "I1 = <r 227>",
            "HeaderProtectionKey = AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
            "H1 = 98110912-135509537",
            "Jc = 3",
            // Прочие ключи 2.0/3.0 — «сырой остаток» (awgExtra).
            "ContentPaddingAddition = 0x1234-0x5678",
            "RekeyAfterTime = 120",
            "RandomTrailers = on",
            "DisableCookies = on",
            "Itime = 60",
            "J1 = <r 100>",
        )
        for (line in mustSurvive) {
            assertTrue(rebuilt.contains(line), "потерян параметр «$line»; результат:\n$rebuilt")
        }
    }

    @Test
    fun legacyProfileEmitsNoV2Extras() {
        val rebuilt = roundTrip(legacyIni())
        for (line in listOf("S3 =", "S4 =", "I1 =", "I2 =", "HeaderProtectionKey =", "RandomTrailers =", "DisableCookies =", "J1 =")) {
            assertFalse(rebuilt.contains(line), "1.x-профиль не должен эмитить «$line»; результат:\n$rebuilt")
        }
    }
}
