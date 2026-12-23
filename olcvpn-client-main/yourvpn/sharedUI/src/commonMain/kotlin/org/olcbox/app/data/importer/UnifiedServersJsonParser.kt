package org.olcbox.app.data.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.olcbox.app.data.model.EngineType
import org.olcbox.app.data.model.LocationConfig
import org.olcbox.app.data.model.ProxyProfile
import org.olcbox.app.data.model.VkTurnConfig

/**
 * Parses the unified server catalogue the project distributes as `Пример.json`:
 *
 * ```json
 * {
 *   "schema": "vpn.servers.full",
 *   "version": 1,
 *   "servers": {
 *     "vless": [ { "id": 1663, "name": "🇳🇱 Амстердам 9", "address": "…", "port": 443,
 *                  "uuid": "…", "network": "tcp", "security": "reality", "sni": "…",
 *                  "publicKey": "…", "shortId": "…", "fingerprint": "chrome", "uri": "vless://…" } ],
 *     "awg":   [ { "name": "…", "address": "…", "port": 56001, "config": "[Interface]\n…" } ],
 *     "wdtt":  [ { "name": "…", "address": "…", "dtlsPort": 56000, "wgPort": 56001,
 *                  "listenPort": 9000, "password": "…", "hashes": "a,b", "workersPerHash": 9,
 *                  "iphone": "wdtt://…", "uri": "qwdtt://config?…" } ]
 *   }
 * }
 * ```
 *
 * One file carries every protocol at once. The families map onto the app's existing models —
 * vless/awg/hysteria onto [EngineType.Standard] + [ProxyProfile] (awg keeps its INI in
 * [ProxyProfile.awgConfig], hysteria2 its params), wdtt onto [EngineType.VkTurn] + [VkTurnConfig]
 * with [VkTurnConfig.CORE_WDTT]. No new protocol is introduced.
 *
 * Parsing prefers the discrete fields; the embedded `uri`/`iphone` strings are only consulted as a
 * fallback when the fields are missing/incomplete (`uri` for vless, `uri` for hysteria2 — which
 * carries the auth/obfs — and `uri`/`iphone` for wdtt).
 */
object UnifiedServersJsonParser {

    const val SCHEMA = "vpn.servers.full"
    const val PROTOCOL_AVAILABLE = "available"
    const val PROTOCOL_REVOKED = "revoked"
    const val PROTOCOL_UNAVAILABLE = "unavailable"

    data class ServerRecord(
        val protocol: String,
        val panelId: String,
        val location: LocationConfig
    )

    data class ProtocolRecords(
        val status: String,
        val records: List<ServerRecord>
    )

    data class Catalog(val protocols: Map<String, ProtocolRecords>) {
        val locations: List<LocationConfig>
            get() = protocols.values.flatMap { it.records }.map { it.location }
    }

    /**
     * Parse a valid full-subscription envelope, including successful empty protocol lists.
     *
     * Two envelopes are accepted:
     *  - `{"servers":{"vless":[…],"awg":[…],"wdtt":[…],"telemost":[…]}}` — the canonical
     *    `vpn.servers.full` file served at `/api/subscription/<token>/full.json`.
     *  - `{"profiles":[…]}` — the panel's lighter `/api/subscription/<token>` body, where each profile
     *    is a wdtt/vless/awg object (or a share link string). Both URLs import identically.
     */
    fun parseCatalog(text: String): Catalog? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{")) return null
        val root = runCatching { Json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return null
        root.obj("servers")?.let { return parseServersEnvelope(root, it) }
        (root["profiles"] as? JsonArray)?.let { return parseProfilesEnvelope(root, it) }
        return null
    }

    private fun parseServersEnvelope(root: JsonObject, servers: JsonObject): Catalog? {
        val schema = root.str("schema")
        if (schema.isNotBlank() && schema != SCHEMA) return null
        val versionElement = root["version"]
        val version = (versionElement as? JsonPrimitive)?.intOrNull
        if (versionElement != null && version != 1) return null
        val statuses = root.obj("protocolStatus")
        val known = listOf("vless", "awg", "wdtt", "hysteria", "telemost")
        val result = linkedMapOf<String, ProtocolRecords>()
        known.forEach { protocol ->
            val array = servers.arr(protocol)
            // `str()` returns "" for a MISSING key, which would fall through to `else` below and mark the
            // protocol `unavailable`. A protocol absent from protocolStatus must be treated as absent
            // (null) so it defaults to `available`, not as an explicit unknown status.
            val rawStatus = statuses?.str(protocol)?.takeIf { it.isNotBlank() }
            val status = when (rawStatus) {
                PROTOCOL_AVAILABLE, PROTOCOL_REVOKED, PROTOCOL_UNAVAILABLE -> rawStatus
                null -> if (protocol != "telemost" || array != null) PROTOCOL_AVAILABLE else PROTOCOL_UNAVAILABLE
                else -> PROTOCOL_UNAVAILABLE
            }
            if (status == PROTOCOL_UNAVAILABLE || status == PROTOCOL_REVOKED) {
                result[protocol] = ProtocolRecords(status, emptyList())
                return@forEach
            }
            // With an explicit available status, an omitted array is an authoritative empty list.
            val parsedRecords = array.orEmpty().mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val explicitId = obj.scalarId("id")
                val parsed = when (protocol) {
                    "vless" -> parseVless(obj)
                    "awg" -> parseAwg(obj)
                    "wdtt" -> parseWdtt(obj)
                    // The `hysteria` array carries hysteria2 entries (auth/obfs/sni live in the `uri`).
                    "hysteria" -> parseHysteria(obj)
                    // Telemost is addressed by its session id; without it there is no stable room key.
                    "telemost" -> explicitId?.let { parseTelemost(obj, it) }
                    else -> null
                } ?: return@mapNotNull null
                // Panel comment (`meta.serverDescription`) → display-only description under the name.
                val location = parsed.copy(description = metaDescription(obj))
                val id = explicitId ?: profileDerivedId(protocol, location) ?: return@mapNotNull null
                ServerRecord(protocol, id, location)
            }
            val records = if (protocol == "telemost") mergeTelemostRecords(parsedRecords) else parsedRecords
            result[protocol] = ProtocolRecords(status, records)
        }
        return Catalog(result)
    }

    /** Compatibility helper for callers that only need the recognized usable locations. */
    fun parse(text: String): List<LocationConfig>? = parseCatalog(text)?.locations

    /**
     * Parses the panel's lighter `{"profiles":[…]}` subscription. Each profile is a wdtt/vless/awg
     * OBJECT (with discrete fields or an embedded `uri`), or a share-link STRING (e.g. `qwdtt://…`).
     * A sibling `links`/`ssConfLinks` array is imported too, so no server is lost when a panel mixes
     * both. Returns null when nothing usable is present, letting the line parsers take over.
     */
    private fun parseProfilesEnvelope(root: JsonObject, profiles: JsonArray): Catalog? {
        val records = mutableListOf<ServerRecord>()
        val seen = mutableSetOf<String>()
        fun add(record: ServerRecord?) {
            if (record != null && seen.add(record.protocol + "|" + record.panelId)) records += record
        }
        profiles.forEach { element ->
            when (element) {
                is JsonObject -> add(recordFromProfileObject(element))
                is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }?.let { add(recordFromLink(it)) }
                else -> Unit
            }
        }
        for (key in listOf("links", "ssConfLinks")) {
            (root[key] as? JsonArray)?.forEach { element ->
                (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { add(recordFromLink(it)) }
            }
        }
        if (records.isEmpty()) return null
        val result = linkedMapOf<String, ProtocolRecords>()
        records.forEach { record ->
            val existing = result[record.protocol]?.records.orEmpty()
            result[record.protocol] = ProtocolRecords(PROTOCOL_AVAILABLE, existing + record)
        }
        return Catalog(result)
    }

    /** Builds a record from one `profiles[]` object, routing by its protocol (or inferring it). */
    private fun recordFromProfileObject(el: JsonObject): ServerRecord? {
        val explicit = el.str("protocol").lowercase()
        val protocol = when {
            explicit == "vless" -> "vless"
            explicit in setOf("awg", "amneziawg", "amnezia-wg") -> "awg"
            explicit in setOf("wdtt", "wdtt-wg", "qwdtt") -> "wdtt"
            else -> inferProfileProtocol(el)
        }
        val location = when (protocol) {
            "vless" -> parseVless(el)
            "awg" -> parseAwg(el)
            "wdtt" -> parseWdtt(el)
            else -> null
        }
        if (location != null) {
            val described = location.copy(description = metaDescription(el))
            val id = el.scalarId("id")
                ?: el.scalarId("profile_id")
                ?: profileDerivedId(protocol, described)
                ?: return null
            return ServerRecord(protocol, id, described)
        }
        // Not one of the unified families (vmess/trojan/ss/hysteria2/…): route via a link the object
        // carries, so a profile object is not silently dropped when it exposes a share link.
        val link = el.str("uri").ifBlank { el.str("link") }.ifBlank { el.str("url") }
        return link.takeIf { it.isNotBlank() }?.let(::recordFromLink)
    }

    /** Infers the protocol of a profile object that carries no explicit `protocol` field. */
    private fun inferProfileProtocol(el: JsonObject): String {
        val uri = el.str("uri")
        return when {
            uri.startsWith("qwdtt://", ignoreCase = true) -> "wdtt"
            uri.startsWith("wdtt://", ignoreCase = true) -> "wdtt"
            uri.startsWith("vless://", ignoreCase = true) -> "vless"
            el.str("config").contains("[Interface]") -> "awg"
            el.str("hashes").isNotBlank() || el.str("password").isNotBlank() -> "wdtt"
            el.str("uuid").isNotBlank() -> "vless"
            else -> ""
        }
    }

    /** Stable fallback id for a profile that omits `id`, derived from the parsed location. */
    private fun profileDerivedId(protocol: String, location: LocationConfig): String? = when (protocol) {
        "wdtt" -> location.vkturn?.wdttPeer?.takeIf { it.isNotBlank() }?.let { "wdtt-$it" }
        "vless" -> location.proxy?.let { p ->
            listOf(p.uuid, p.server).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() }
        }
        "awg" -> location.proxy?.let { p -> "${p.server}:${p.serverPort}".takeIf { p.server.isNotBlank() } }
        "hysteria" -> location.proxy?.let { p -> "${p.server}:${p.serverPort}".takeIf { p.server.isNotBlank() } }
        else -> null
    }

    /** Builds a record from a share-link string (`qwdtt://…` or any supported share link). */
    private fun recordFromLink(link: String): ServerRecord? {
        val trimmed = link.trim()
        QwdttUriParser.parse(trimmed)?.let { q ->
            return ServerRecord("wdtt", "wdtt-${q.peer}", q.toVkTurnLocation())
        }
        val profile = ShareLinkParser.parse(trimmed) ?: return null
        if (!profile.isComplete()) return null
        val protocol = when (profile.type) {
            ProxyProfile.TYPE_VLESS -> "vless"
            ProxyProfile.TYPE_VMESS -> "vmess"
            ProxyProfile.TYPE_TROJAN -> "trojan"
            ProxyProfile.TYPE_SHADOWSOCKS -> "shadowsocks"
            ProxyProfile.TYPE_HYSTERIA2 -> "hysteria2"
            ProxyProfile.TYPE_AMNEZIAWG -> "awg"
            ProxyProfile.TYPE_NAIVE -> "naive"
            else -> "vless"
        }
        val location = LocationConfig(
            name = profile.tag.ifBlank { profile.displayName() },
            engine = EngineType.Standard,
            proxy = profile,
        ).normalized()
        val discriminator = profile.uuid.ifBlank { profile.password }.ifBlank { profile.server }
        return ServerRecord(protocol, "$protocol-$discriminator-${profile.server}:${profile.serverPort}", location)
    }

    private fun parseTelemost(el: JsonObject, panelId: String): LocationConfig? {
        val name = el.str("name")
        if (el.str("protocol") != "telemost" || el.str("mode") != "video") return null
        val callUrlPattern = Regex("^https://telemost\\.yandex\\.ru/j/[A-Za-z0-9_-]+(?:[?#].*)?$")
        val primaryCallUrl = el.str("callUrl").trim().takeIf(callUrlPattern::matches)
        // A bigger-than-expected array is not rejected: keep its valid entries (the pool is capped to
        // three below) so one malformed/extra link never discards the whole pool.
        val poolCallUrls = (el["callUrls"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull?.trim() }
            ?.filter(callUrlPattern::matches)
            .orEmpty()
        val uniqueCallUrls = (listOfNotNull(primaryCallUrl) + poolCallUrls).distinct().take(3)
        if (uniqueCallUrls.isEmpty()) return null
        val requestedDeviceLimit = el.int("deviceLimit") ?: el.int("device_limit")
        val deviceLimit = requestedDeviceLimit?.takeIf { it in 1..3 } ?: 3
        return LocationConfig(
            name = name.ifBlank { "Telemost" },
            engine = EngineType.Telemost,
            telemost = org.olcbox.app.data.model.TelemostConfig(
                panelId = panelId,
                callUrl = uniqueCallUrls.firstOrNull().orEmpty(),
                callUrls = uniqueCallUrls,
                mode = "video",
                updatedAt = el.str("updatedAt"),
                deviceLimit = deviceLimit
            )
        ).normalized()
    }

    /** Combines room records with the same display name into one location with a shared link pool. */
    private fun mergeTelemostRecords(records: List<ServerRecord>): List<ServerRecord> =
        records.groupBy { it.location.name.trim().lowercase().replace(Regex("\\s+"), " ") }
            .values.mapNotNull { group ->
                val first = group.firstOrNull() ?: return@mapNotNull null
                val config = first.location.telemost ?: return@mapNotNull null
                val urls = group.flatMap { it.location.telemost?.effectiveCallUrls.orEmpty() }
                    .distinct()
                    .take(3)
                if (urls.isEmpty()) return@mapNotNull null
                val mergedConfig = config.copy(
                    callUrl = urls.first(),
                    callUrls = urls,
                    updatedAt = group.mapNotNull { it.location.telemost?.updatedAt?.takeIf(String::isNotBlank) }
                        .maxOrNull() ?: config.updatedAt
                )
                first.copy(location = first.location.copy(telemost = mergedConfig).normalized())
            }

    /**
     * Per-server panel comment (`meta.serverDescription`) shown under the location name in the list.
     * The unified `vpn.servers.full` catalogue carries it per server object; blank when absent.
     */
    private fun metaDescription(el: JsonObject): String =
        el.obj("meta")?.str("serverDescription").orEmpty().trim()

    private fun JsonObject.scalarId(key: String): String? {
        val value = this[key] as? JsonPrimitive ?: return null
        if (value.isString && value.contentOrNull.isNullOrBlank()) return null
        return value.contentOrNull?.takeIf { it.isNotBlank() }
    }

    private fun parseVless(el: JsonObject): LocationConfig? {
        val name = el.str("name")
        val uri = el.str("uri")

        // Discrete fields first; the embedded vless:// link is the fallback.
        val server = el.str("address").ifBlank { el.str("server") }
        val port = el.int("port") ?: el.int("server_port") ?: 0
        val uuid = el.str("uuid")
        val fromFields = if (server.isNotBlank() && port in 1..65535 && uuid.isNotBlank()) {
            ProxyProfile(
                tag = name,
                type = ProxyProfile.TYPE_VLESS,
                server = server,
                serverPort = port,
                uuid = uuid,
                flow = el.str("flow"),
                network = networkOf(el.str("network")),
                security = securityOf(el.str("security")),
                sni = el.str("sni"),
                alpn = alpnOf(el),
                fingerprint = el.str("fingerprint"),
                allowInsecure = el.bool("allowInsecure") ?: el.bool("allow_insecure") ?: false,
                realityPublicKey = el.str("publicKey").ifBlank { el.str("public_key") },
                realityShortId = el.str("shortId").ifBlank { el.str("short_id") },
                path = el.str("path"),
                host = el.str("host"),
            )
        } else {
            null
        }

        val profile = fromFields?.takeIf { it.isComplete() }
            ?: uri.takeIf { it.isNotBlank() }?.let { VlessUriParser.parse(it) }?.takeIf { it.isComplete() }
            ?: fromFields
            ?: return null
        if (!profile.isComplete()) return null

        val display = name.ifBlank { profile.tag }.ifBlank { profile.displayName() }
        return LocationConfig(
            name = display,
            engine = EngineType.Standard,
            proxy = profile.copy(tag = display),
        ).normalized()
    }

    private fun parseAwg(el: JsonObject): LocationConfig? {
        val name = el.str("name")
        val config = el.str("config")
        if (config.isBlank()) return null

        var profile = AmneziaWgParser.parse(config) ?: return null
        val server = el.str("address").ifBlank { el.str("server") }
        if (server.isNotBlank()) profile = profile.copy(server = server)
        val port = el.int("port") ?: el.int("server_port") ?: 0
        if (port in 1..65535) profile = profile.copy(serverPort = port)

        val display = name.ifBlank { profile.tag }.ifBlank { "AmneziaWG" }
        return LocationConfig(
            name = display,
            engine = EngineType.Standard,
            proxy = profile.copy(tag = display),
        ).normalized()
    }

    /**
     * Parses a `servers.hysteria` entry. The panel ships the whole `hysteria2://auth@host:port?…`
     * link (auth, obfs, sni, alpn), so the embedded `uri` is the primary source; discrete fields
     * (address/port/password) are only the fallback when the link is absent/incomplete.
     */
    private fun parseHysteria(el: JsonObject): LocationConfig? {
        val name = el.str("name")
        val uri = el.str("uri")

        val fromUri = uri.takeIf { it.isNotBlank() }
            ?.let { ShareLinkParser.parse(it) }
            ?.takeIf { it.type == ProxyProfile.TYPE_HYSTERIA2 && it.isComplete() }
        val fromFields = run {
            val server = el.str("address").ifBlank { el.str("server") }
            val port = el.int("port") ?: el.int("server_port") ?: 0
            if (server.isBlank() || port !in 1..65535) return@run null
            ProxyProfile(
                tag = name,
                type = ProxyProfile.TYPE_HYSTERIA2,
                server = server,
                serverPort = port,
                password = el.str("password").ifBlank { el.str("auth") },
                security = ProxyProfile.SECURITY_TLS, // hysteria2 always runs over QUIC+TLS
                sni = el.str("sni"),
                alpn = alpnOf(el),
                allowInsecure = el.bool("allowInsecure") ?: el.bool("allow_insecure") ?: false,
                hy2Obfs = el.str("obfs").lowercase(),
                hy2ObfsPassword = el.str("obfsPassword").ifBlank { el.str("obfs_password") },
            ).takeIf { it.isComplete() }
        }

        val profile = fromUri ?: fromFields ?: return null
        val display = name.ifBlank { profile.tag }.ifBlank { profile.displayName() }
        return LocationConfig(
            name = display,
            engine = EngineType.Standard,
            proxy = profile.copy(tag = display),
        ).normalized()
    }

    private fun parseWdtt(el: JsonObject): LocationConfig? {
        val name = el.str("name")
        // Panels differ: the unified `full.json` writes `address` + `dtlsPort`, while the light qWDTT
        // subscription (the panel's `/api/subscription/<token>`, what the qWDTT app's SubscriptionImport
        // reads) writes ONE `peer` field, "host:dtlsPort". Accept both — without the `peer` branch every
        // WDTT profile of the light subscription was dropped and the import came back empty.
        var peer = el.str("address").ifBlank { el.str("server") }
        var dtlsPort = el.int("dtlsPort") ?: el.int("dtls_port") ?: 0
        if (peer.isBlank()) {
            val rawPeer = el.str("peer").trim()
            val split = UriCodec.splitHostPort(rawPeer)
            if (split != null) {
                peer = split.first
                if (dtlsPort !in 1..65535) dtlsPort = split.second
            } else {
                peer = rawPeer
            }
        }
        var password = el.str("password").ifBlank { el.str("pass") }
        var hashes = el.str("hashes")
        var workers = el.int("workersPerHash") ?: el.int("workers_per_hash") ?: el.int("workers") ?: 0
        var listenPort = el.int("listenPort") ?: el.int("listen_port") ?: 0

        if (peer.isBlank() || password.isBlank()) {
            parseWdttFallback(el.str("uri"), el.str("iphone"))?.let { fb ->
                if (peer.isBlank()) peer = fb.peer
                if (dtlsPort !in 1..65535) dtlsPort = fb.dtlsPort
                if (password.isBlank()) password = fb.password
                if (hashes.isBlank()) hashes = fb.hashes
                if (workers <= 0) workers = fb.workers
                if (listenPort !in 1..65535) listenPort = fb.listenPort
            }
        }
        if (peer.isBlank() || password.isBlank()) return null

        val display = name.ifBlank { "WDTT $peer" }
        return LocationConfig(
            name = display,
            engine = EngineType.VkTurn,
            vkturn = VkTurnConfig(
                core = VkTurnConfig.CORE_WDTT,
                wdttPeer = peer,
                wdttPort = dtlsPort.takeIf { it in 1..65535 } ?: 0,
                wdttPassword = password,
                wdttWorkers = workers,
                vkLink = splitHashes(hashes).joinToString("\n"),
                listenPort = listenPort.takeIf { it in 1..65535 } ?: LocationConfig.DEFAULT_FREETURN_PORT,
            ),
        ).normalized()
    }

    private data class WdttFallback(
        val peer: String,
        val dtlsPort: Int,
        val password: String,
        val hashes: String,
        val workers: Int,
        val listenPort: Int,
    )

    /**
     * Fallback for a wdtt entry whose discrete fields are missing/incomplete: reads the `uri`
     * (qwdtt://config?host=…&dtlsPort=…&password=…&hashes=…&listenPort=…&workersPerHash=…) or the
     * iOS-style `iphone` (wdtt://host:dtlsPort:wgPort:listenPort:password:hashes).
     */
    private fun parseWdttFallback(uri: String, iphone: String): WdttFallback? {
        if (uri.startsWith("qwdtt://", ignoreCase = true)) {
            val query = UriCodec.parseQuery(uri.substringAfter('?', ""))
            val peer = (query["host"] ?: query["peer"]).orEmpty().trim()
            val pass = (query["password"] ?: query["pass"]).orEmpty().trim()
            if (peer.isNotBlank() && pass.isNotBlank()) {
                return WdttFallback(
                    peer = peer,
                    dtlsPort = (query["dtlsPort"] ?: query["dtls_port"])?.toIntOrNull() ?: 0,
                    password = pass,
                    hashes = query["hashes"].orEmpty(),
                    workers = (query["workersPerHash"] ?: query["workers"])?.toIntOrNull() ?: 0,
                    listenPort = (query["listenPort"] ?: query["port"])?.toIntOrNull() ?: 0,
                )
            }
        }
        if (iphone.startsWith("wdtt://", ignoreCase = true)) {
            val parts = iphone.substring("wdtt://".length).split(':')
            // host:dtlsPort:wgPort:listenPort:password:hash[,hash…]
            if (parts.size >= 6) {
                val host = parts[0].trim()
                val pass = parts[4].trim()
                if (host.isNotBlank() && pass.isNotBlank()) {
                    return WdttFallback(
                        peer = host,
                        dtlsPort = parts[1].trim().toIntOrNull() ?: 0,
                        password = pass,
                        hashes = parts.subList(5, parts.size).joinToString(":"),
                        workers = 0,
                        listenPort = parts[3].trim().toIntOrNull() ?: 0,
                    )
                }
            }
        }
        return null
    }

    private fun networkOf(value: String): String = when (value.trim().lowercase()) {
        "ws", "websocket" -> ProxyProfile.NETWORK_WS
        "grpc" -> ProxyProfile.NETWORK_GRPC
        "http", "h2" -> ProxyProfile.NETWORK_HTTP
        "httpupgrade" -> ProxyProfile.NETWORK_HTTPUPGRADE
        "xhttp", "splithttp" -> ProxyProfile.NETWORK_XHTTP
        else -> ProxyProfile.NETWORK_TCP
    }

    private fun securityOf(value: String): String = when (value.trim().lowercase()) {
        "tls" -> ProxyProfile.SECURITY_TLS
        "reality" -> ProxyProfile.SECURITY_REALITY
        else -> ProxyProfile.SECURITY_NONE
    }

    private fun alpnOf(el: JsonObject): List<String> {
        el.arr("alpn")?.let { arr ->
            val list = arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
            if (list.isNotEmpty()) return list
        }
        return el.str("alpn").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Splits a hash list the way the qWDTT core does: commas, semicolons or whitespace. */
    private fun splitHashes(raw: String): List<String> =
        raw.split(',', ';', '\n', '\r', '\t', ' ').map { it.trim() }.filter { it.isNotEmpty() }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
}
