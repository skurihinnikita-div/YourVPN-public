package org.olcbox.app.update

import org.olcbox.app.desktop.DesktopPaths
import org.olcbox.app.desktop.DesktopOs
import org.olcbox.app.desktop.DesktopRuntimeMode
import java.nio.file.Files
import java.nio.file.Path

/**
 * Подмена текущего portable-exe новым скачанным.
 *
 * Portable — один файл: launcher распаковывает образ в `%LOCALAPPDATA%\your_vpn\portable\<ver>` и
 * запускает приложение, сам завершаясь. Поэтому путь launcher-а берём из маркера `.portable`
 * (launcher записывает туда свой путь, см. portable-launcher/main.go), а не из дерева процессов.
 *
 * JVM держит файл залоченным, поэтому запускаем `.cmd`, который ждёт (повторными попытками `move`),
 * заменяет файл и перезапускает приложение.
 */
internal object DesktopPortableUpdate {

    fun scheduleSwap(newExe: Path): Boolean {
        if (DesktopPaths.os != DesktopOs.Windows) return false
        if (!DesktopRuntimeMode.isPortable) return false
        val targetExe = portableLauncherExe() ?: return false
        return runCatching {
            val script = newExe.parent.resolve("yourvpn-apply-update.cmd")
            // `%` в путях внутри batch-файла надо удвоить, иначе он «съест» часть пути.
            fun bat(p: Path): String = p.toAbsolutePath().toString().replace("%", "%%")
            val src = bat(newExe)
            val dst = bat(targetExe)
            val content = """
                @echo off
                setlocal
                set /a tries=0
                :retry
                move /y "$src" "$dst" >nul 2>&1
                if not errorlevel 1 goto done
                set /a tries+=1
                if %tries% geq 120 goto fail
                ping -n 2 127.0.0.1 >nul
                goto retry
                :done
                start "" "$dst"
                del "%~f0"
                exit /b 0
                :fail
                exit /b 1
            """.trimIndent().replace("\n", "\r\n")
            Files.writeString(script, content)
            ProcessBuilder("cmd.exe", "/c", "start", "/min", "", script.toAbsolutePath().toString())
                .directory(script.parent.toFile())
                .start()
            true
        }.getOrDefault(false)
    }

    /** Путь к portable-exe из маркера `.portable` (launcher пишет туда свой путь). */
    private fun portableLauncherExe(): Path? = runCatching {
        val dir = DesktopRuntimeMode.launcherDir() ?: return null
        val marker = dir.resolve(DesktopRuntimeMode.MARKER_FILE_NAME)
        if (!Files.isReadable(marker)) return null
        val raw = Files.readString(marker).trim()
        if (raw.isEmpty()) return null
        val path = Path.of(raw)
        if (Files.exists(path) && raw.lowercase().endsWith(".exe")) path else null
    }.getOrNull()
}
