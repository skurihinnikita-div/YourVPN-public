package org.olcbox.app.data.datasource

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import org.olcbox.app.data.identity.DeviceIdentityProvider
import org.olcbox.app.data.model.LocationBundleV4
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Консервативная чистка подписки (вариант A):
 * - сервер, отсутствующий в успешном полном ответе, удаляется только после ДВУХ подряд таких ответов;
 * - при частичном ответе (каталог исчез, хотя подписка была каталоговой) ничего не удаляется;
 * - пустой ответ не оставляет подписку без серверов.
 */
class SubscriptionPruneTest {

    /** Минимальный источник данных: хранит бандл в памяти (как в других тестах репозитория). */
    private class FakeSource : LocationsDataSource {
        var stored: LocationBundleV4? = null
        override suspend fun loadLocationBundle(): LocationBundleV4? = stored
        override suspend fun saveLocationBundle(bundle: LocationBundleV4) { stored = bundle }
        override suspend fun loadLegacyLocations(): List<Pair<String, String>> = emptyList()
        override suspend fun loadLegacyActiveLocationId(): String? = null
    }

    private class StaticIdentity(private val value: String) : DeviceIdentityProvider {
        override suspend fun hwid(): String = value
        override suspend fun appId(): String = value
    }

    private fun unified(vararg ids: Int): String {
        val servers = ids.joinToString(",") { id ->
            """{"id":$id,"name":"S$id","protocol":"vless",""" +
                """"uri":"vless://11111111-2222-3333-4444-55555555555$id@h$id.example.com:443?security=tls#S$id"}"""
        }
        return """{"schema":"vpn.servers.full","version":1,""" +
            """"servers":{"vless":[$servers],"awg":[],"wdtt":[],"telemost":[]}}"""
    }

    private fun newRepo(bodyRef: () -> String): Pair<LocationsRepositoryImpl, FakeSource> {
        val source = FakeSource()
        val http = HttpClient(MockEngine { respond(bodyRef()) })
        val repo = LocationsRepositoryImpl(
            dataSource = source,
            httpClient = http,
            deviceIdentityProvider = StaticIdentity("hwid-test")
        )
        return repo to source
    }

    @Test
    fun serverMissingOnceIsKeptAndRemovedOnSecondMiss() = runTest {
        var body = unified(1, 2)
        val (repo, source) = newRepo { body }
        val url = "https://example.test/prune"

        repo.importText(url)
        assertEquals(2, source.stored!!.locations.size, "два сервера после импорта")

        // Первый пропуск: S2 отсутствует — оставляем (счётчик=1).
        body = unified(1)
        repo.refreshSubscription(url)
        assertEquals(2, source.stored!!.locations.size, "после одного пропуска сервер ещё жив")

        // Второй пропуск подряд: удаляем.
        body = unified(1)
        repo.refreshSubscription(url)
        val names = source.stored!!.locations.map { it.name }
        assertEquals(listOf("S1"), names, "после двух пропусков сервер удалён")
    }

    @Test
    fun missingServerCountResetsWhenItComesBack() = runTest {
        var body = unified(1, 2)
        val (repo, source) = newRepo { body }
        val url = "https://example.test/reset"

        repo.importText(url)
        body = unified(1) // miss #1 для S2
        repo.refreshSubscription(url)
        body = unified(1, 2) // S2 вернулся — счётчик должен сброситься
        repo.refreshSubscription(url)
        assertEquals(2, source.stored!!.locations.size)

        body = unified(1) // снова один пропуск — сервер обязан остаться
        repo.refreshSubscription(url)
        assertEquals(
            2, source.stored!!.locations.size,
            "счётчик сбросился после возврата сервера, одного нового пропуска недостаточно"
        )
    }

    @Test
    fun partialCatalogResponseKeepsPreviousServers() = runTest {
        var body = unified(1, 2)
        val (repo, source) = newRepo { body }
        val url = "https://example.test/partial"

        repo.importText(url)
        assertEquals(2, source.stored!!.locations.size)

        // Каталог пропал: приходит только ссылка (как если бы «богатый» ответ не удался).
        body = "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=tls#S9"
        repo.refreshSubscription(url)

        assertEquals(
            2, source.stored!!.locations.size,
            "частичный ответ не должен удалять прежние серверы и не должен подмешивать неполный список"
        )
        assertTrue(source.stored!!.locations.all { it.subscriptionProtocol != null })
    }

    @Test
    fun emptyResponseNeverLeavesSubscriptionEmpty() = runTest {
        var body = unified(1, 2)
        val (repo, source) = newRepo { body }
        val url = "https://example.test/empty"

        repo.importText(url)
        assertEquals(2, source.stored!!.locations.size)

        body = unified() // протокол available, но список пуст
        repo.refreshSubscription(url)
        assertEquals(2, source.stored!!.locations.size, "пустой ответ оставляет прежние серверы")
    }
}
