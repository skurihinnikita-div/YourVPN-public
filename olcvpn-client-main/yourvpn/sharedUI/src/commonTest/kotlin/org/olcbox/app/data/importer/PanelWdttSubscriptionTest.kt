package org.olcbox.app.data.importer

import org.olcbox.app.data.model.EngineType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The admin panel serves its "light" qWDTT subscription at `/api/subscription/<token>` (the Happ-UA
 * request gets the richer `/full.json`). In that light body every WDTT profile is written with the
 * DISCRETE panel keys `peer` ("host:dtlsPort"), `password`, `hashes`, `workersPerHash`, `listenPort`
 * — the shape the qWDTT app's SubscriptionImport.kt expects.
 */
class PanelWdttSubscriptionTest {

    private val panelLightBody = """
        {
          "subscriptionName": "ProInstalls VPN",
          "description": "subscription",
          "trafficUsedMb": 0.0,
          "trafficLimitMb": 0.0,
          "updatedAt": "2026-12-17T23:00:00Z",
          "version": 1,
          "profiles": [
            { "name": "AMS8", "peer": "203.0.113.7:56000", "password": "K8Gwwqfac5UvHaZh",
              "hashes": "hashA,hashB", "workersPerHash": 9, "listenPort": 9000 }
          ]
        }
    """.trimIndent()

    @Test
    fun panelLightSubscriptionImportsWdttByPeer() {
        val locations = assertNotNull(
            UnifiedServersJsonParser.parse(panelLightBody),
            "the panel's light subscription must import at least one location",
        )
        assertEquals(1, locations.size, "one WDTT profile expected")
        val loc = locations.single()
        assertEquals(EngineType.VkTurn, loc.engine)
        assertEquals("203.0.113.7", loc.vkturn?.wdttPeer)
        assertEquals(56000, loc.vkturn?.wdttPort)
        assertEquals("K8Gwwqfac5UvHaZh", loc.vkturn?.wdttPassword)
        assertEquals("hashA\nhashB", loc.vkturn?.vkLink)
        assertEquals(9, loc.vkturn?.wdttWorkers)
        assertEquals(9000, loc.vkturn?.listenPort)
    }
}
