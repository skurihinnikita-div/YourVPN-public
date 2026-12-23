package org.olcbox.app.vpn.dns

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.util.Random

/**
 * Проверка выбранного DNS: обычный DNS-запрос по UDP (:53) или DoH POST (`application/dns-message`).
 *
 * Логика как в qWDTT (`GoDnsProbe.kt`): A-запрос на [PROBE_HOST], таймаут по умолчанию 2 с,
 * результат — «ok + задержка (мс)» либо понятная ошибка. Только чтение: ничего не меняет.
 */
object DnsProbe {

    /** Имя, которое резолвим при проверке: DNS для VK должен уметь его разворачивать. */
    private const val PROBE_HOST = "login.vk.ru"

    data class Result(
        val ok: Boolean,
        val latencyMs: Long,
        val detail: String
    )

    /**
     * Проверяет значение в формате ядра (`custom:IP`, `doh:URL`, пресеты). Возвращает первый успешный
     * ответ; если ни один не ответил — ошибку с пояснением.
     */
    suspend fun check(arg: String, timeoutMs: Int = 2_000): Result {
        val (plain, doh) = org.olcbox.app.data.model.DnsPresets.probeTargets(arg)
        val errors = mutableListOf<String>()

        plain.forEach { server ->
            val res = probeUdp(server, timeoutMs)
            if (res.ok) return res.copy(detail = "UDP $server · ${res.detail}")
            errors += "UDP $server: ${res.detail}"
        }
        doh.forEach { endpoint ->
            val res = probeDoh(endpoint, timeoutMs)
            if (res.ok) return res.copy(detail = "DoH $endpoint · ${res.detail}")
            errors += "DoH $endpoint: ${res.detail}"
        }
        return Result(
            ok = false,
            latencyMs = 0L,
            detail = errors.firstOrNull() ?: "нет адресов для проверки"
        )
    }

    private suspend fun probeUdp(server: String, timeoutMs: Int): Result = withContext(Dispatchers.IO) {
        val host: String
        val port: Int
        val trimmed = server.trim()
        val colon = trimmed.lastIndexOf(':')
        if (colon > 0 && !trimmed.contains("]:")) {
            host = trimmed.substring(0, colon).trim('[', ']')
            port = trimmed.substring(colon + 1).toIntOrNull() ?: 53
        } else {
            host = trimmed.trim('[', ']')
            port = 53
        }
        val query = buildQueryA(PROBE_HOST)
        val start = System.nanoTime()
        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val addr = InetAddress.getByName(host)
                socket.send(DatagramPacket(query, query.size, addr, port))
                val buf = ByteArray(512)
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                val elapsed = (System.nanoTime() - start) / 1_000_000
                val ok = hasAnswer(buf, packet.length)
                Result(ok, elapsed, if (ok) "$elapsed мс" else "ответ без A-записи")
            }
        }.getOrElse { e ->
            Result(false, 0L, e.message ?: "ошибка UDP")
        }
    }

    private suspend fun probeDoh(endpoint: String, timeoutMs: Int): Result = withContext(Dispatchers.IO) {
        val query = buildQueryA(PROBE_HOST)
        val start = System.nanoTime()
        runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
            }
            conn.outputStream.use { it.write(query) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { it.readBytes() } ?: ByteArray(0)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            if (code !in 200..299) {
                Result(false, elapsed, "HTTP $code")
            } else {
                val ok = hasAnswer(body, body.size)
                Result(ok, elapsed, if (ok) "$elapsed мс" else "ответ без A-записи")
            }
        }.getOrElse { e ->
            Result(false, 0L, e.message ?: "ошибка DoH")
        }
    }

    /** Минимальный DNS A-запрос для [hostname] (recursion desired). */
    private fun buildQueryA(hostname: String): ByteArray {
        val out = ByteArrayOutputStream()
        val data = DataOutputStream(out)
        val txId = Random().nextInt(0xFFFF)
        data.writeShort(txId)
        data.writeShort(0x0100)      // flags: standard query, recursion desired
        data.writeShort(1)           // QDCOUNT
        data.writeShort(0)           // ANCOUNT
        data.writeShort(0)           // NSCOUNT
        data.writeShort(0)           // ARCOUNT
        hostname.split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            data.writeByte(bytes.size)
            data.write(bytes)
        }
        data.writeByte(0)            // конец имени
        data.writeShort(1)           // QTYPE = A
        data.writeShort(1)           // QCLASS = IN
        data.flush()
        return out.toByteArray()
    }

    /** Проверяет, что в ответе есть хотя бы одна A-запись и RCODE == 0. */
    private fun hasAnswer(packet: ByteArray, length: Int): Boolean {
        if (length < 12) return false
        val input = DataInputStream(packet.inputStream())
        return runCatching {
            input.readShort()                       // txId
            val flags = input.readShort().toInt()
            val rcode = flags and 0x000F
            val answers = input.readUnsignedShort()
            rcode == 0 && answers > 0
        }.getOrDefault(false)
    }
}
