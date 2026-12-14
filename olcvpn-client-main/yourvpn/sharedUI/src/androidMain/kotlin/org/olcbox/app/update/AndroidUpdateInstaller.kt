package org.olcbox.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.olcbox.app.data.datasource.withProxyAuthentication
import org.olcbox.app.data.repository.SubscriptionFetchProxy
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

class AndroidUpdateInstaller(
    context: Context,
    private val proxyProvider: () -> SubscriptionFetchProxy? = { null }
) {
    private val appContext = context.applicationContext

    fun canRequestPackageInstalls(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                appContext.packageManager.canRequestPackageInstalls()
    }

    fun unknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openUnknownSourcesSettings(): Result<Unit> = runCatching {
        appContext.startActivity(unknownSourcesSettingsIntent())
    }

    fun installIntent(file: File): Intent {
        return installIntent(uriFor(file), file.name)
    }

    fun relaunchIntent(): Intent? {
        return appContext.packageManager
            .getLaunchIntentForPackage(appContext.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private fun installIntent(uri: Uri, name: String): Intent {
        return Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = uri
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            setDataAndType(uri, mimeType(name))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun uriFor(file: File): Uri {
        return FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
    }

    /**
     * Downloads the new APK in full and verifies its signature against the official key before it is
     * returned to the installer — a MITM-swapped download can never reach [PackageInstaller].
     */
    suspend fun resolveUpdateApk(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = runCatching {
        val full = download(info.asset, onProgress).getOrThrow()
        val expectedSha256 = info.asset.sha256?.trim()
        if (expectedSha256.isNullOrBlank() || !Regex("(?i)[0-9a-f]{64}").matches(expectedSha256)) {
            full.delete()
            error("В манифесте отсутствует корректный SHA-256 обновления")
        }
        if (!sha256(full).equals(expectedSha256, ignoreCase = true)) {
            full.delete()
            error("Несовпадение SHA-256 загруженного APK — обновление отклонено")
        }
        requireOfficialApk(full)
        full
    }

    private fun sha256(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Unreadable signature = damaged file (a bad download), not a forged one — say so separately. */
    private fun requireOfficialApk(apk: File) {
        val sha = org.olcbox.app.security.IntegrityGuard.apkSigningSha256(appContext, apk)
        if (sha.equals(org.olcbox.app.security.IntegrityGuard.OFFICIAL_SIGNING_SHA256, ignoreCase = true)) return
        apk.delete()
        if (sha == null) error("Скачанный APK повреждён — попробуйте ещё раз или скачайте с сайта")
        error("Подпись обновления не совпадает — загрузка отклонена")
    }

    suspend fun download(asset: AppUpdateAsset, onProgress: (Float) -> Unit): Result<File> = runCatching {
        val proxy = proxyProvider()
        withProxyAuthentication(proxy) {
            downloadFile(asset, onProgress, proxy)
        }
    }

    private suspend fun downloadFile(
        asset: AppUpdateAsset,
        onProgress: (Float) -> Unit,
        proxy: SubscriptionFetchProxy?
    ): File = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, "updates").apply {
            mkdirs()
        }
        val fileName = asset.name.substringAfterLast('/').ifBlank { "olcbox-update.apk" }
        val target = File(directory, fileName)
        val connection = if (proxy == null) {
            URL(asset.downloadUrl).openConnection()
        } else {
            URL(asset.downloadUrl).openConnection(
                Proxy(Proxy.Type.SOCKS, InetSocketAddress(proxy.host, proxy.port))
            )
        } as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 60_000
        val code = connection.responseCode
        if (code !in 200..299) error("HTTP $code while downloading ${asset.name}")
        val total = connection.contentLengthLong.takeIf { it > 0L } ?: asset.sizeBytes ?: -1L
        var copied = 0L
        connection.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    if (total > 0L) {
                        reportProgress(
                            (copied.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f),
                            onProgress
                        )
                    }
                }
            }
        }
        // A connection closed mid-stream on mobile data ends as a clean EOF, not an exception —
        // without this the truncated APK reached the signature check and was reported as a mismatch.
        if (total > 0L && copied != total) {
            target.delete()
            error("Download interrupted (${copied / 1_048_576} of ${total / 1_048_576} MB) — try again")
        }
        reportProgress(1f, onProgress)
        target
    }

    private suspend fun reportProgress(progress: Float, onProgress: (Float) -> Unit) {
        withContext(Dispatchers.Main.immediate) {
            onProgress(progress)
        }
    }

    private fun mimeType(name: String): String {
        return when {
            name.endsWith(".apk", ignoreCase = true) -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }
}
