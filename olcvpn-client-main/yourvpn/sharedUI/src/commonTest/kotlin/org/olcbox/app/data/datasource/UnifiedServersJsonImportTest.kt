package org.olcbox.app.data.datasource

import kotlinx.coroutines.test.runTest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import org.olcbox.app.data.importer.UnifiedServersJsonParser
import org.olcbox.app.data.model.EngineType
import org.olcbox.app.data.model.LocationBundleV4
import org.olcbox.app.data.model.LocationEntry
import org.olcbox.app.data.model.LocationConfig
import org.olcbox.app.data.model.LocationMetadata
import org.olcbox.app.data.model.ProxyProfile
import org.olcbox.app.data.model.SubscriptionMetadata
import org.olcbox.app.data.model.TelemostConfig
import org.olcbox.app.data.model.VkTurnConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * One `vpn.servers.full` JSON carries vless + AmneziaWG + WDTT at once and must import as a flat list
 * of locations, each mapped onto the app's existing engine/proxy models.
 */
class UnifiedServersJsonImportTest {

    private class FakeLocationsDataSource(var stored: LocationBundleV4? = null) : LocationsDataSource {
        override suspend fun loadLocationBundle(): LocationBundleV4? = stored

        override suspend fun saveLocationBundle(bundle: LocationBundleV4) {
            stored = bundle
        }

        override suspend fun loadLegacyLocations(): List<Pair<String, String>> = emptyList()

        override suspend fun loadLegacyActiveLocationId(): String? = null
    }

    private val catalogue = """
        {
          "schema": "vpn.servers.full",
          "version": 1,
          "updatedAt": "2026-10-02T06:10:00Z",
          "servers": {
            "vless": [
              {
                "id": 1663,
                "name": "NL Amsterdam 9",
                "protocol": "vless",
                "address": "132.243.235.72",
                "port": 443,
                "uuid": "7f3a2c1e-9b4d-4a6f-8c11-2d5e6f7a8b90",
                "flow": "xtls-rprx-vision",
                "network": "tcp",
                "security": "reality",
                "sni": "yahoo.com",
                "publicKey": "Pq8sT7vK3nR9xW2mB5dY1cA6fH4eL0jQ8uZ3oT6iS2k",
                "shortId": "abcd1234",
                "fingerprint": "chrome",
                "uri": "vless://7f3a2c1e-9b4d-4a6f-8c11-2d5e6f7a8b90@132.243.235.72:443?security=reality&type=tcp#NL"
              }
            ],
            "awg": [
              {
                "id": 270,
                "name": "CZ Praga 4",
                "protocol": "amneziawg",
                "address": "13.143.234.7",
                "port": 56001,
                "fileName": "13.143.234.7_Praga_4.conf",
                "config": "[Interface]\nPrivateKey = 6Jv3mS9t2YbP0qRcW7fXk1aH4nE8uL5dZ3oV6iT0sQk=\nAddress = 10.8.1.5/32\nJc = 4\nJmin = 40\nJmax = 70\nS1 = 86\nS2 = 574\nH1 = 1234567890\nH2 = 2345678901\nH3 = 3456789012\nH4 = 4567890123\n\n[Peer]\nPublicKey = 9pLw2YhQ7rVt3FmZ8xKc5AnB1dE4gU6iS0oJ2bN7tXk=\nEndpoint = 13.143.234.7:56001\nAllowedIPs = 0.0.0.0/0\n"
              }
            ],
            "wdtt": [
              {
                "id": 130,
                "name": "WDTT Amsterdam",
                "protocol": "wdtt",
                "address": "132.243.235.72",
                "dtlsPort": 56000,
                "wgPort": 56001,
                "listenPort": 9000,
                "password": "Tkd3SkJy9bbzuHZJ",
                "hashes": "hash1,hash2",
                "workersPerHash": 9,
                "maxDevices": 5,
                "iphone": "wdtt://132.243.235.72:56000:56001:9000:Tkd3SkJy9bbzuHZJ:hash1,hash2",
                "uri": "qwdtt://config?host=132.243.235.72&dtlsPort=56000&wgPort=56001&listenPort=9000&password=Tkd3SkJy9bbzuHZJ&hashes=hash1,hash2&workersPerHash=9"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun importsAllThreeProtocolsAsAFlatList() = runTest {
        val source = FakeLocationsDataSource()

        LocationsRepositoryImpl(source).importText(catalogue)

        val imported = source.stored
        assertNotNull(imported)
        assertEquals(3, imported.locations.size)
        assertEquals(imported.locations.first().storageId, imported.activeLocationId)

        val vless = imported.locations.first { it.location.proxy?.type == ProxyProfile.TYPE_VLESS }.location
        assertEquals(EngineType.Standard, vless.engine)
        assertEquals("NL Amsterdam 9", vless.name)
        assertEquals("132.243.235.72", vless.proxy?.server)
        assertEquals(443, vless.proxy?.serverPort)
        assertEquals("7f3a2c1e-9b4d-4a6f-8c11-2d5e6f7a8b90", vless.proxy?.uuid)
        assertEquals(ProxyProfile.SECURITY_REALITY, vless.proxy?.security)
        assertEquals("xtls-rprx-vision", vless.proxy?.flow)
        assertEquals("Pq8sT7vK3nR9xW2mB5dY1cA6fH4eL0jQ8uZ3oT6iS2k", vless.proxy?.realityPublicKey)
        assertEquals("abcd1234", vless.proxy?.realityShortId)

        val awg = imported.locations.first { it.location.proxy?.type == ProxyProfile.TYPE_AMNEZIAWG }.location
        assertEquals(EngineType.Standard, awg.engine)
        assertEquals("CZ Praga 4", awg.name)
        assertEquals("13.143.234.7", awg.proxy?.server)
        assertEquals(56001, awg.proxy?.serverPort)
        assertTrue(awg.proxy?.awgConfig?.contains("Jc = 4") == true, awg.proxy?.awgConfig.toString())
        assertEquals(true, awg.proxy?.isComplete())

        val wdtt = imported.locations.first { it.location.engine == EngineType.VkTurn }.location
        val vk = wdtt.vkturn
        assertNotNull(vk)
        assertEquals(VkTurnConfig.CORE_WDTT, vk.core)
        assertEquals("132.243.235.72", vk.wdttPeer)
        assertEquals(56000, vk.wdttPort)
        assertEquals("Tkd3SkJy9bbzuHZJ", vk.wdttPassword)
        assertEquals(9, vk.wdttWorkers)
        assertEquals(9000, vk.listenPort)
        assertEquals("hash1\nhash2", vk.vkLink)
        assertEquals(true, vk.isStorable())
    }

    @Test
    fun importsAllProtocolsFromFullSubscriptionUrl() = runTest {
        val source = FakeLocationsDataSource()
        val fullCatalogue = catalogue.replace(
            "\"wdtt\": [",
            "\"telemost\": [{\"id\":\"telemost-id\",\"name\":\"Telemost\",\"protocol\":\"telemost\",\"callUrl\":\"https://telemost.yandex.ru/j/room\",\"mode\":\"video\"}],\n            \"wdtt\": ["
        )
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) {
                respond("", status = HttpStatusCode.NotFound)
            } else {
                respond(fullCatalogue, headers = headersOf("profile-update-interval", "3600"))
            }
        })
        val repository = LocationsRepositoryImpl(source, client)

        assertTrue(repository.importText("https://panel.test/api/subscription/token/full.json"))

        val imported = source.stored
        assertNotNull(imported)
        assertEquals(4, imported.locations.size)
        assertTrue(imported.locations.any { it.subscriptionProtocol == "vless" })
        assertTrue(imported.locations.any { it.subscriptionProtocol == "awg" })
        assertTrue(imported.locations.any { it.subscriptionProtocol == "wdtt" })
        assertEquals(1, imported.locations.count { it.location.engine == EngineType.Telemost })
    }

    @Test
    fun protocolsAbsentFromProtocolStatusDefaultToAvailable() {
        // Regression: `str()` returns "" for a MISSING protocolStatus key, and the status `when`
        // previously treated that "" as an unknown value -> `unavailable`. So when the panel listed
        // only telemost in protocolStatus, vless/awg/wdtt present in servers{} were marked
        // `unavailable` (keep-old, import-nothing) and ONLY telemost was imported.
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[{"id":1,"name":"x","protocol":"vless","uri":"vless://11111111-2222-3333-4444-555555555555@example.com:443?security=tls#x"}],"awg":[],"wdtt":[],"telemost":[{"id":"t","name":"t","protocol":"telemost","callUrl":"https://telemost.yandex.ru/j/room","mode":"video"}]},"protocolStatus":{"telemost":"available"}}"""
        )
        assertNotNull(catalog)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, catalog.protocols.getValue("vless").status)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, catalog.protocols.getValue("awg").status)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, catalog.protocols.getValue("wdtt").status)
    }

    @Test
    fun fallsBackToUriWhenVlessFieldsAreMissing() = runTest {
        val source = FakeLocationsDataSource()
        val json = """
            {"schema":"vpn.servers.full","servers":{"vless":[
              {"name":"Fallback","protocol":"vless",
               "uri":"vless://11111111-2222-3333-4444-555555555555@example.com:443?security=tls&type=tcp#Fallback"}
            ]}}
        """.trimIndent()

        LocationsRepositoryImpl(source).importText(json)

        val imported = source.stored
        assertNotNull(imported)
        assertEquals(1, imported.locations.size)
        val profile = imported.locations.first().location.proxy
        assertEquals("example.com", profile?.server)
        assertEquals(443, profile?.serverPort)
        assertEquals("11111111-2222-3333-4444-555555555555", profile?.uuid)
    }

    @Test
    fun ignoresJsonWithoutTheServersContainer() {
        assertNull(UnifiedServersJsonParser.parse("""{"links":["vless://x@y:443"]}"""))
        assertNull(UnifiedServersJsonParser.parse("""{"outbounds":[]}"""))
    }

    @Test
    fun acceptsEmptyFullEnvelopeAndUnknownFields() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[]},"futureProtocol":[{}],"futureField":true}"""
        )
        assertNotNull(catalog)
        assertTrue(catalog.locations.isEmpty())
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, catalog.protocols.getValue("telemost").status)
    }

    @Test
    fun absentTelemostStatusIsSafeForLegacyEnvelopeButExplicitAvailableCanRevoke() {
        val legacy = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[]}}"""
        )
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, legacy?.protocols?.get("telemost")?.status)

        val older = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"vless":[],"awg":[],"wdtt":[]}}"""
        )
        assertEquals(UnifiedServersJsonParser.PROTOCOL_UNAVAILABLE, older?.protocols?.get("telemost")?.status)

        val authoritative = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"vless":[],"awg":[],"wdtt":[]},"protocolStatus":{"telemost":"available"}}"""
        )
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, authoritative?.protocols?.get("telemost")?.status)
    }

    @Test
    fun unknownAndUnavailableStatusesAreSafeAndRevokedIsExplicit() {        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"telemost":[]},"protocolStatus":{"telemost":"future-status","wdtt":"unavailable","awg":"revoked"}}"""
        )
        assertNotNull(catalog)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_UNAVAILABLE, catalog.protocols.getValue("telemost").status)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_UNAVAILABLE, catalog.protocols.getValue("wdtt").status)
        assertEquals(UnifiedServersJsonParser.PROTOCOL_REVOKED, catalog.protocols.getValue("awg").status)
    }

    @Test
    fun parsesTelemostAndKeepsPanelIdStableWhenCallUrlRotates() {
        fun parse(callUrl: String) = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"telemost":[{"id":"stable-id","name":"Same name","protocol":"telemost","callUrl":"$callUrl","mode":"video","updatedAt":"2026-12-03T08:10:00Z"}]}}"""
        )!!.protocols.getValue("telemost").records.single()

        val first = parse("https://telemost.yandex.ru/j/old-room")
        val next = parse("https://telemost.yandex.ru/j/new-room")
        assertEquals(first.panelId, next.panelId)
        assertEquals("old-room", first.location.telemost?.callUrl?.substringAfterLast('/'))
        assertEquals("new-room", next.location.telemost?.callUrl?.substringAfterLast('/'))
        assertEquals(EngineType.Telemost, next.location.engine)
    }

    @Test
    fun parsesThreeTelemostUrlsAndRejectsAmbiguousOrInvalidPools() {
        fun parse(telemost: String) = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","version":1,"servers":{"telemost":[$telemost]}}"""
        )!!.protocols.getValue("telemost").records.singleOrNull()?.location?.telemost

        val urls = listOf("one", "two", "three").joinToString(",") {
            "\"https://telemost.yandex.ru/j/$it\""
        }
        val parsed = parse("""{"id":"pool","protocol":"telemost","mode":"video","callUrls":[$urls],"deviceLimit":2}""")
        assertEquals(listOf("https://telemost.yandex.ru/j/one", "https://telemost.yandex.ru/j/two", "https://telemost.yandex.ru/j/three"), parsed?.callUrls)
        assertEquals(2, parsed?.deviceLimit)
        assertEquals(listOf("https://telemost.yandex.ru/j/one"), parse("""{"id":"short","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/one"]}""")?.callUrls)
        assertEquals(
            listOf("https://telemost.yandex.ru/j/one", "https://telemost.yandex.ru/j/three"),
            parse("""{"id":"duplicate","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/one","https://telemost.yandex.ru/j/one","https://telemost.yandex.ru/j/three"]}""")?.callUrls
        )
        assertEquals(
            listOf("https://telemost.yandex.ru/j/one", "https://telemost.yandex.ru/j/two", "https://telemost.yandex.ru/j/three"),
            parse("""{"id":"four","protocol":"telemost","mode":"video","callUrls":[$urls,"https://telemost.yandex.ru/j/four"]}""")?.callUrls
        )
        assertEquals(
            listOf("https://telemost.yandex.ru/j/legacy", "https://telemost.yandex.ru/j/one", "https://telemost.yandex.ru/j/two"),
            parse("""{"id":"primary","protocol":"telemost","mode":"video","callUrls":[$urls],"callUrl":"https://telemost.yandex.ru/j/legacy"}""")?.callUrls
        )
        assertEquals(3, parse("""{"id":"limit","protocol":"telemost","mode":"video","callUrls":[$urls],"deviceLimit":-1}""")?.deviceLimit)
    }

    @Test
    fun acceptsTelemostOnlyEnvelopeWithoutSchemaAndVersion() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"servers":{"telemost":[{"id":"session_id","name":"Название локации","protocol":"telemost","callUrl":"https://telemost.yandex.ru/j/primary","callUrls":["https://telemost.yandex.ru/j/primary"],"deviceLimit":3,"mode":"video"}]},"protocolStatus":{"telemost":"available"}}"""
        )
        val record = catalog?.protocols?.get("telemost")?.records?.single()
        assertEquals("Название локации", record?.location?.name)
        assertEquals(listOf("https://telemost.yandex.ru/j/primary"), record?.location?.telemost?.effectiveCallUrls)
    }

    @Test
    fun telemostRecordsWithSameNameBecomeOneLocationWithMergedLinks() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","version":1,"servers":{"telemost":[
                {"id":"room-a","name":"New York","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/a"]},
                {"id":"room-b","name":"new   york","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/b"]},
                {"id":"room-c","name":"New York","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/c"]},
                {"id":"room-d","name":"New York","protocol":"telemost","mode":"video","callUrls":["https://telemost.yandex.ru/j/d"]}
            ]}}"""
        )
        val records = catalog!!.protocols.getValue("telemost").records
        assertEquals(1, records.size)
        assertEquals("room-a", records.single().panelId)
        assertEquals(
            listOf("https://telemost.yandex.ru/j/a", "https://telemost.yandex.ru/j/b", "https://telemost.yandex.ru/j/c"),
            records.single().location.telemost?.callUrls
        )
    }

    @Test
    fun skipsUnknownModeAndMalformedCallUrlWithoutFailingEnvelope() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","servers":{"telemost":[{"id":"unsupported","name":"x","protocol":"telemost","callUrl":"https://telemost.yandex.ru/j/room","mode":"future"},{"id":"bad-url","name":"x","protocol":"telemost","callUrl":"http://evil.test/j/room","mode":"video"}]}}"""
        )
        assertNotNull(catalog)
        assertTrue(catalog.protocols.getValue("telemost").records.isEmpty())
    }

    @Test
    fun emptyAvailableRevokesTelemostWhileUnavailablePreservesIt() = runTest {
        val url = "https://panel.test/api/subscription/token/full.json"
        val location = LocationConfig(
            name = "Telemost",
            engine = EngineType.Telemost,
            telemost = TelemostConfig(panelId = "room-id", callUrl = "https://telemost.yandex.ru/j/old-room")
        ).normalized()
        val old = LocationEntry.from(
            storageId = "imported_unified_telemost_room-id",
            location = location,
            subscriptionUrl = url
        ).copy(subscriptionProtocol = "telemost", subscriptionServerId = "room-id")
        val source = FakeLocationsDataSource(
            LocationBundleV4(activeLocationId = old.storageId, locations = listOf(old), subscriptionUrls = listOf(url))
        )
        var body = """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[]},"protocolStatus":{"telemost":"unavailable"}}"""
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) {
                respond("", status = HttpStatusCode.NotFound)
            } else {
                respond(body, headers = headersOf("profile-update-interval", "3600"))
            }
        })
        val repo = LocationsRepositoryImpl(source, client)

        assertTrue(repo.importText(url))
        assertEquals("https://telemost.yandex.ru/j/old-room", source.stored!!.locations.single().telemost?.callUrl)
        body = """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[]},"protocolStatus":{"telemost":"available"}}"""
        // Консервативная чистка (вариант A, e9d1a6c): сервер удаляется только после ДВУХ подряд
        // полных ответов без него, поэтому один available-пустой ответ — лишь первый «промах».
        assertTrue(repo.importText(url))
        assertTrue(
            source.stored!!.locations.any { it.location.engine == EngineType.Telemost },
            "после одного «промаха» Telemost ещё жив"
        )
        // Второй подряд «промах» — Telemost удаляется.
        assertTrue(repo.importText(url))
        assertTrue(
            source.stored!!.locations.none { it.location.engine == EngineType.Telemost },
            "после двух подряд «промахов» Telemost удалён"
        )
    }

    @Test
    fun reimportUpdatesRotatedCallUrlAndKeepsPanelKey() = runTest {
        val url = "https://panel.test/api/subscription/token/full.json"
        fun response(callUrl: String) = """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[{"id":"stable-room-id","name":"Room","protocol":"telemost","callUrl":"$callUrl","mode":"video"}]}}"""
        val source = FakeLocationsDataSource()
        var body = response("https://telemost.yandex.ru/j/first-room")
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) respond("", status = HttpStatusCode.NotFound)
            else respond(body, headers = headersOf("profile-update-interval", "3600"))
        })
        val repo = LocationsRepositoryImpl(source, client)
        assertTrue(repo.importText(url))
        val firstId = source.stored!!.locations.single().storageId
        body = response("https://telemost.yandex.ru/j/rotated-room")
        assertTrue(repo.importText(url))
        val updated = source.stored!!.locations.single()
        assertEquals(firstId, updated.storageId)
        assertEquals("stable-room-id", updated.subscriptionServerId)
        assertEquals("https://telemost.yandex.ru/j/rotated-room", updated.telemost?.callUrl)
    }

    @Test
    fun newUnifiedEntriesReceiveFreshSubscriptionMetadata() = runTest {
        val url = "https://panel.test/api/subscription/token/full.json"
        fun response(id: String) = """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[{"id":"$id","name":"New room","protocol":"telemost","callUrl":"https://telemost.yandex.ru/j/room","mode":"video"}]}}"""
        var body = response("first-room")
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) respond("", status = HttpStatusCode.NotFound)
            else respond(body, headers = headersOf(
                "profile-update-interval" to listOf("3600"),
                "subscription-userinfo" to listOf("upload=1024; download=2048; total=1048576; expire=1893456000")
            ))
        })
        val source = FakeLocationsDataSource()
        val repo = LocationsRepositoryImpl(source, client)

        assertTrue(repo.importText(url))
        body = response("new-room")
        assertEquals(1, repo.refreshSubscription(url))
        val entry = source.stored!!.locations.single()
        val subscription = entry.metadata?.subscription
        assertNotNull(subscription)
        assertEquals(1, subscription.updateIntervalHours)
        assertNotNull(subscription.lastRefreshAtEpochMs)
        assertEquals("3 KB", subscription.used)
        assertEquals(1_893_456_000_000L, subscription.expiresAtEpochMs)
    }

    @Test
    fun unifiedRefreshKeepsSubscriptionAutoUpdatePreference() = runTest {
        val url = "https://panel.test/api/subscription/token/full.json"
        val body = """{"schema":"vpn.servers.full","version":1,"servers":{"vless":[],"awg":[],"wdtt":[],"telemost":[{"id":"room","name":"Room","protocol":"telemost","callUrl":"https://telemost.yandex.ru/j/room","mode":"video"}]}}"""
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) respond("", status = HttpStatusCode.NotFound)
            else respond(body, headers = headersOf("profile-update-interval" to listOf("3600")))
        })
        val originalMetadata = SubscriptionMetadata(
            autoUpdateEnabled = false,
            used = "7 MiB",
            expiresAtEpochMs = 1_893_456_000_000L
        )
        val entry = LocationEntry.from(
            storageId = "imported_unified_telemost_room",
            location = LocationConfig(
                name = "Room",
                engine = EngineType.Telemost,
                telemost = TelemostConfig(panelId = "room", callUrl = "https://telemost.yandex.ru/j/room")
            ),
            subscriptionUrl = url,
            metadata = LocationMetadata(subscription = originalMetadata)
        ).copy(subscriptionProtocol = "telemost", subscriptionServerId = "room")
        val source = FakeLocationsDataSource(
            LocationBundleV4(
                locations = listOf(entry),
                subscriptionUrls = listOf(url),
                subscriptionMetadata = mapOf(url to originalMetadata)
            )
        )
        val repo = LocationsRepositoryImpl(source, client)

        assertEquals(1, repo.refreshSubscription(url))
        val refreshed = source.stored!!.locations.single().metadata!!.subscription!!
        assertEquals(false, refreshed.autoUpdateEnabled)
        assertEquals("7 MiB", refreshed.used)
        assertEquals(1_893_456_000_000L, refreshed.expiresAtEpochMs)
        assertNotNull(refreshed.lastRefreshAtEpochMs)
    }

    @Test
    fun importsProfilesEnvelopeWithWdttObjectsAndLinks() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"profiles":[
                {"id":42,"name":"Finland","protocol":"wdtt","address":"94.159.112.132","dtlsPort":56000,"password":"K8Gwwqfac5UvHaZh","hashes":"h1,h2","workersPerHash":9,"listenPort":9000},
                "qwdtt://config?name=Second&peer=1.2.3.4&hashes=a,b&port=9000&pass=secret"
            ]}"""
        )
        assertNotNull(catalog)
        val wdtt = catalog!!.protocols.getValue("wdtt").records
        assertEquals(2, wdtt.size)
        assertEquals("42", wdtt[0].panelId)
        assertEquals(EngineType.VkTurn, wdtt[0].location.engine)
        assertEquals("94.159.112.132", wdtt[0].location.vkturn?.wdttPeer)
        assertEquals("1.2.3.4", wdtt[1].location.vkturn?.wdttPeer)
    }

    @Test
    fun importsProfilesEnvelopeFromUrlAsLocations() = runTest {
        val url = "https://lk.proinstalls.ru/api/subscription/token"
        val body = """{"profiles":[{"id":"p1","name":"Finland","protocol":"wdtt","address":"94.159.112.132","password":"pw","hashes":"h1","listenPort":9000}]}"""
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/info")) respond("", status = HttpStatusCode.NotFound)
            else respond(body, headers = headersOf("profile-update-interval", "3600"))
        })
        val source = FakeLocationsDataSource()
        val repo = LocationsRepositoryImpl(source, client)

        assertTrue(repo.importText(url))
        val entry = source.stored!!.locations.single()
        assertEquals(EngineType.VkTurn, entry.location.engine)
        assertEquals("94.159.112.132", entry.location.vkturn?.wdttPeer)
        assertEquals("wdtt", entry.subscriptionProtocol)
    }

    @Test
    fun ignoresRoutingProfilesEnvelope() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"profiles":[{"id":"r1","name":"Route","rules":[{"domain":"example.com"}]}]}"""
        )
        assertNull(catalog)
    }

    @Test
    fun importsHysteriaFamilyFromServersEnvelope() {
        val catalog = UnifiedServersJsonParser.parseCatalog(
            """{"schema":"vpn.servers.full","version":1,
               "servers":{"hysteria":[{"address":"89.125.137.208","id":9011,"lastUsed":null,"name":"NO Norway","port":4433,"protocol":"hysteria2","uri":"hysteria2://4c6bg751gkkpnxiq@89.125.137.208:4433?security=tls&alpn=h3&sni=89.125.137.208&obfs=salamander&obfs-password=4q8tioxol2kf5ugm"}]},
               "protocolStatus":{"telemost":"available"}}"""
        )
        assertNotNull(catalog)
        val records = catalog!!.protocols.getValue("hysteria")
        assertEquals(UnifiedServersJsonParser.PROTOCOL_AVAILABLE, records.status)
        val record = records.records.single()
        assertEquals("9011", record.panelId)
        assertEquals(EngineType.Standard, record.location.engine)
        assertEquals("NO Norway", record.location.name)
        val proxy = record.location.proxy
        assertNotNull(proxy)
        assertEquals(ProxyProfile.TYPE_HYSTERIA2, proxy.type)
        assertEquals("89.125.137.208", proxy.server)
        assertEquals(4433, proxy.serverPort)
        assertEquals(ProxyProfile.SECURITY_TLS, proxy.security)
        assertEquals("salamander", proxy.hy2Obfs)
        assertEquals("4q8tioxol2kf5ugm", proxy.hy2ObfsPassword)
        assertEquals("89.125.137.208", proxy.sni)
    }
}
