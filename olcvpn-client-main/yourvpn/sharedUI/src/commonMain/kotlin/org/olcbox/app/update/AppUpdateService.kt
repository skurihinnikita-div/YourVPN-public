package org.olcbox.app.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.olcbox.app.CurrentAppInfo
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.data.datasource.withProxyAuthentication
import org.olcbox.app.data.identity.DeviceIdentityProvider
import org.olcbox.app.data.repository.SubscriptionFetchProxy

/** Канал релиза. Оставлен один — приложение обновляется только со «стабильного» бакета. */
@Serializable
enum class ReleaseChannel { Stable }

/**
 * Публичный манифест обновлений (`update.json`) в S3-бакете.
 * Управляется скриптом `tools/s3-site/build-s3.ps1`; свой сервер для обновлений не нужен.
 */
@Serializable
data class UpdateManifest(
    val version: String,
    val channel: String = "stable",
    @SerialName("minSupported") val minSupported: String = "",
    val mandatory: Boolean = false,
    val notes: String = "",
    val siteUrl: String? = null,
    val android: Map<String, UpdateAssetRef> = emptyMap(),
    val windows: Map<String, UpdateAssetRef> = emptyMap()
)

@Serializable
data class UpdateAssetRef(
    val file: String,
    val url: String,
    val sha256: String = "",
    val size: Long? = null
)

data class AppUpdateAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long?,
    val updatedAt: String? = null,
    /** SHA-256 из манифеста (lowercase hex); проверяется после загрузки, если задан. */
    val sha256: String? = null
)

data class AppUpdateInfo(
    val channel: ReleaseChannel,
    val version: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val asset: AppUpdateAsset,
    val isUpdateAvailable: Boolean,
    /** Обязательное обновление (нельзя отложить): `mandatory` или текущая версия ниже `minSupported`. */
    val mandatory: Boolean = false
)

/**
 * Проверка обновлений по публичному манифесту в S3.
 *
 * Всегда скачиваем приложение полностью (без дельта-патчей). Установка — платформенная
 * ([org.olcbox.app.update.AndroidUpdateInstaller] на Android, JvmUpdateInstaller на Windows).
 */
class AppUpdateService(
    /** Оставлен для совместимости вызовов; в манифестной схеме не нужен. */
    private val deviceIdentityProvider: DeviceIdentityProvider,
    private val manifestUrl: String = DEFAULT_UPDATE_MANIFEST_URL,
    private val httpClient: HttpClient = createUpdateHttpClient(),
    private val platform: UpdatePlatform = UpdatePlatform.current(),
    private val currentVersion: String = CurrentAppInfo.value.version
) {
    suspend fun check(
        channel: ReleaseChannel,
        proxy: SubscriptionFetchProxy? = null
    ): Result<AppUpdateInfo> = runCatching {
        val manifest = fetchManifest(proxy)
        val asset = selectAsset(manifest, platform)
            ?: error("В манифесте нет сборки для ${platform.os}/${platform.arch}")
        val available = isUpdateAvailable(
            channel = channel,
            releaseTag = manifest.version,
            currentVersion = currentVersion
        )
        AppUpdateInfo(
            channel = channel,
            version = manifest.version.removePrefix("v"),
            htmlUrl = manifest.siteUrl ?: manifestUrl,
            publishedAt = null,
            asset = asset,
            isUpdateAvailable = available,
            mandatory = manifest.mandatory ||
                (manifest.minSupported.isNotBlank() &&
                    compareVersions(currentVersion, manifest.minSupported) < 0)
        )
    }

    suspend fun fetchManifest(proxy: SubscriptionFetchProxy? = null): UpdateManifest {
        val client = if (proxy == null) httpClient else createUpdateHttpClient(proxy)
        return try {
            withProxyAuthentication(proxy) {
                val response = client.get(manifestUrl) {
                    headers {
                        append(HttpHeaders.Accept, "application/json")
                        append(HttpHeaders.UserAgent, CurrentAppInfo.userAgent)
                        // Манифест должен читаться сразу после публикации новой версии.
                        append(HttpHeaders.CacheControl, "no-cache")
                    }
                }
                if (response.status.value !in 200..299) {
                    error("Не удалось получить манифест обновления (HTTP ${response.status.value})")
                }
                json.decodeFromString(UpdateManifest.serializer(), response.bodyAsText())
            }
        } finally {
            if (client !== httpClient) client.close()
        }
    }

    companion object {
        /** Публичный манифест в S3-бакете (его же грузим вручную; свой сервер не нужен). */
        const val DEFAULT_UPDATE_MANIFEST_URL = "https://your-vpn.website.yandexcloud.net/update.json"

        /** Публичная страница загрузки (для «Поделиться приложением»). */
        const val SITE_URL = "https://your-vpn.website.yandexcloud.net/"

        /** Выбор сборки под платформу: Android — по ABI (фолбэк universal), Windows — installer/portable. */
        fun selectAsset(manifest: UpdateManifest, platform: UpdatePlatform): AppUpdateAsset? {
            val ref = when (platform.os) {
                "android" -> platform.androidArchTokens.firstNotNullOfOrNull { manifest.android[it] }
                    ?: manifest.android["universal"]
                "windows" ->
                    if (isPortableDesktopInstall()) {
                        manifest.windows["portable"] ?: manifest.windows["installer"]
                    } else {
                        manifest.windows["installer"] ?: manifest.windows["portable"]
                    }
                else -> null
            } ?: return null
            return AppUpdateAsset(
                name = ref.file,
                downloadUrl = ref.url,
                sizeBytes = ref.size,
                sha256 = ref.sha256.takeIf { it.isNotBlank() }
            )
        }

        fun isUpdateAvailable(
            channel: ReleaseChannel,
            releaseTag: String,
            currentVersion: String
        ): Boolean = compareVersions(releaseTag.removePrefix("v"), currentVersion) > 0

        fun compareVersions(left: String, right: String): Int {
            fun mainPart(v: String) = v.substringBefore('+').substringBefore('-')
            fun prePart(v: String): String? =
                v.substringBefore('+').substringAfter('-', "").ifBlank { null }
            fun nums(v: String) = mainPart(v).split('.', '_').map { it.toIntOrNull() ?: 0 }

            val l = nums(left)
            val r = nums(right)
            for (index in 0 until maxOf(l.size, r.size)) {
                val diff = (l.getOrNull(index) ?: 0) - (r.getOrNull(index) ?: 0)
                if (diff != 0) return diff
            }
            // Ядро одинаковое: релиз (без pre-release) новее, чем pre-release.
            val lp = prePart(left)
            val rp = prePart(right)
            if (lp == null && rp == null) return 0
            if (lp == null) return 1
            if (rp == null) return -1
            val lseg = lp.split('.')
            val rseg = rp.split('.')
            for (index in 0 until maxOf(lseg.size, rseg.size)) {
                val a = lseg.getOrNull(index) ?: return -1
                val b = rseg.getOrNull(index) ?: return 1
                val an = a.toIntOrNull()
                val bn = b.toIntOrNull()
                val diff = if (an != null && bn != null) an - bn else a.compareTo(b)
                if (diff != 0) return diff
            }
            return 0
        }
    }
}

data class UpdatePlatform(
    val os: String,
    val arch: String
) {
    val archTokens: List<String>
        get() = when (arch) {
            "amd64" -> listOf("amd64", "x64", "x86_64")
            "arm64" -> listOf("arm64", "aarch64")
            else -> listOf(arch)
        }

    val androidArchTokens: List<String>
        get() = when (os) {
            "android" -> when (arch.lowercase()) {
                "armeabi-v7a", "armeabi" -> listOf("armeabi-v7a", "armeabi")
                "arm64", "arm64-v8a" -> listOf("arm64-v8a", "arm64")
                "amd64", "x86_64" -> listOf("x86_64", "amd64")
                "x86" -> listOf("x86")
                else -> emptyList()
            }
            else -> emptyList()
        }

    companion object {
        fun current(): UpdatePlatform = currentUpdatePlatform()
    }
}

expect fun currentUpdatePlatform(): UpdatePlatform

/** true, если это portable-сборка Windows (обновляем portable.exe, а не инсталлятором). */
expect fun isPortableDesktopInstall(): Boolean

private val json = Json { ignoreUnknownKeys = true }

private fun createUpdateHttpClient(proxy: SubscriptionFetchProxy? = null): HttpClient =
    createProxyHttpClient(
        subscriptionProxy = proxy,
        connectTimeoutMs = 5_000,
        requestTimeoutMs = 15_000,
        socketTimeoutMs = 15_000
    )
