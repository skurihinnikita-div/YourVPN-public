package org.olcbox.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.olcbox.app.desktop.DesktopPaths
import org.olcbox.app.desktop.DesktopOs
import java.awt.Desktop
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteIfExists
import kotlin.io.path.outputStream

/** Что сделал [JvmUpdateInstaller.install], чтобы вызывающий знал, нужно ли завершать приложение. */
sealed interface DesktopUpdateOutcome {
    /** Установщик/новый exe скачан и запущен; дальше обновление доводит система. */
    data class InstallerOpened(val message: String) : DesktopUpdateOutcome

    /** Portable: файл подменяется после выхода процесса — приложение должно корректно завершиться. */
    data class RestartRequired(val message: String) : DesktopUpdateOutcome
}

/**
 * Windows/Linux установка обновления. Всегда качаем файл ПОЛНОСТЬЮ (без дельта-патчей):
 * - установленная версия → запускаем скачанный установщик (тихо на Windows; он же обновит службу);
 * - portable (один exe) → подменяем текущий exe после выхода процесса и перезапускаем.
 */
class JvmUpdateInstaller(
    private val directory: Path = DesktopPaths.appDataDir().resolve("updates")
) {
    suspend fun install(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit = {}
    ): Result<DesktopUpdateOutcome> = runCatching {
        val file = download(info.asset, onProgress)
        if (DesktopAppImage.appDir() != null) {
            runInstaller(file)
            DesktopUpdateOutcome.InstallerOpened("Запущен установщик — подтвердите запрос прав администратора")
        } else if (DesktopPortableUpdate.scheduleSwap(file)) {
            DesktopUpdateOutcome.RestartRequired("Обновление готово — приложение перезапустится")
        } else {
            // Не смогли определить portable-exe: просто открываем скачанный файл.
            openWithDesktop(file, info.asset.downloadUrl)
            DesktopUpdateOutcome.InstallerOpened("Скачано: ${file.fileName}")
        }
    }

    private fun runInstaller(file: Path) {
        if (DesktopPaths.os == DesktopOs.Windows) {
            // Установщик требует прав администратора (PrivilegesRequired=admin) и НЕ должен
            // запускаться тихо: при /VERYSILENT из непривилегированного процесса запрос UAC всплывает,
            // а если пользователя нет за машиной — истекает и установка молча отменяется (ровно то,
            // что «скачалось, но не обновилось»). Поэтому просим права явно и показываем окно установки.
            ProcessBuilder(
                "powershell.exe", "-NoProfile", "-Command",
                // Экранируем одинарные кавычки для строки PowerShell: иначе имя файла из манифеста
                // (недоверенное) позволит инъекцию команды.
                "Start-Process -FilePath '${file.toAbsolutePath().toString().replace("'", "''")}' -Verb RunAs"
            ).start()
        } else {
            openWithDesktop(file, null)
        }
    }

    private fun openWithDesktop(file: Path, fallbackUrl: String?) {
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
        when {
            desktop?.isSupported(Desktop.Action.OPEN) == true -> desktop.open(file.toFile())
            fallbackUrl != null && desktop?.isSupported(Desktop.Action.BROWSE) == true ->
                desktop.browse(URI(fallbackUrl))
            else -> error("Нет системного обработчика для ${file.fileName}")
        }
    }

    private suspend fun download(
        asset: AppUpdateAsset,
        onProgress: (Float) -> Unit
    ): Path = withContext(Dispatchers.IO) {
        Files.createDirectories(directory)
        // Имя берём из манифеста (недоверенно) → оставляем только безопасный basename, чтобы нельзя
        // было записать файл по произвольному пути (path traversal / абсолютный путь).
        val target = directory.resolve(sanitizeFileName(asset.name))
        val connection = URL(asset.downloadUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 60_000
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                error("Ошибка загрузки обновления: HTTP $code")
            }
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
                // A connection dropped mid-stream ends as a clean EOF, not an exception. Without this the
                // truncated file would be handed to the OS as an installer.
                if (total > 0L && copied != total) {
                    target.deleteIfExists()
                    error("Загрузка прервана (${copied / 1_048_576} из ${total / 1_048_576} МБ) — попробуйте ещё раз")
                }
            }
            val expectedSha256 = asset.sha256?.trim()
            if (expectedSha256.isNullOrBlank() || !Regex("(?i)[0-9a-f]{64}").matches(expectedSha256)) {
                target.deleteIfExists()
                error("В манифесте отсутствует корректный SHA-256 обновления")
            }
            if (!sha256(target).equals(expectedSha256, ignoreCase = true)) {
                target.deleteIfExists()
                error("Несовпадение SHA-256 загруженного файла — обновление отклонено")
            }
            reportProgress(1f, onProgress)
            target
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    /** Безопасное имя файла: только basename с допустимыми символами. */
    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_', ' ')
        return cleaned.ifBlank { "yourvpn-update.exe" }.take(120)
    }

    private fun sha256(file: Path): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun reportProgress(progress: Float, onProgress: (Float) -> Unit) {
        withContext(Dispatchers.Main.immediate) {
            onProgress(progress)
        }
    }
}
