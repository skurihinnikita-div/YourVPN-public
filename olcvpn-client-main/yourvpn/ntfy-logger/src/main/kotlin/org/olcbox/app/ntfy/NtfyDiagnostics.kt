package org.olcbox.app.ntfy

import android.util.Log

/**
 * Диагностический мост для ntfy.
 *
 * Модуль ntfy-logger не зависит от UI-слоя приложения, поэтому приложение устанавливает сюда sink
 * (журнал приложения). Каждое диагностическое сообщение ntfy пишется и в logcat, и в журнал — так
 * проблемы отправки видны в разделе «Логи» независимо от того, включён ли захват полного logcat.
 */
object NtfyDiagnostics {

    const val TAG = "NtfyLogger"

    /** Устанавливается приложением: строка -> журнал приложения (без обратной пересылки в ntfy). */
    @Volatile
    var sink: ((String) -> Unit)? = null

    fun log(message: String) {
        Log.i(TAG, message)
        runCatching { sink?.invoke(message) }
    }
}
