package org.olcbox.app.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

/**
 * Управление автозапуском приложения в Windows через реестр HKCU\Software\Microsoft\Windows\CurrentVersion\Run.
 * Работает без UAC (пользовательская ветка реестра). На не-Windows вызовы бросают — вызывать только при
 * [org.olcbox.app.CurrentAppInfo.isWindows].
 */
object WindowsAutoStart {

    private const val APP_NAME = "your_vpn"
    private const val RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"

    /** Текущий статус автозапуска (читается из реестра). */
    fun isEnabled(): Boolean = runCatching {
        Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, APP_NAME)
    }.getOrDefault(false)

    /** Включить/выключить автозапуск. */
    fun setEnabled(enabled: Boolean): Boolean = runCatching {
        if (enabled) {
            // Путь к исполняемому файлу текущего процесса
            val exePath = ProcessHandle.current().info().command().orElse(null)
                ?: return@runCatching false
            // Сохраняем в кавычках на случай пробелов в пути
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, APP_NAME, "\"$exePath\"")
        } else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, APP_NAME)) {
            Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, APP_NAME)
        }
        true
    }.getOrDefault(false)

    /** Переключить состояние (toggle). */
    fun toggle(): Boolean = setEnabled(!isEnabled())
}
