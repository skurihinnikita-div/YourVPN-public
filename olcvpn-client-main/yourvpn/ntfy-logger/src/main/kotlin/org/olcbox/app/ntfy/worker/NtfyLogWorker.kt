package org.olcbox.app.ntfy.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.olcbox.app.ntfy.NtfyDiagnostics
import org.olcbox.app.ntfy.NtfyLogger
import org.olcbox.app.ntfy.NtfyUploader
import org.olcbox.app.ntfy.config.NtfyConfig
import timber.log.Timber

/**
 * WorkManager воркер для фоновой (периодической) отправки логов в ntfy.
 * Работает в фоне, уважает Constraints (network connected). Сама выгрузка — в [NtfyUploader],
 * чтобы ту же логику можно было выполнить напрямую в процессе ([NtfyLogger.flushNow]).
 */
class NtfyLogWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val config: NtfyConfig by lazy { NtfyConfig.fromContext(applicationContext) }

    override suspend fun doWork(): Result {
        return try {
            processQueue()
            Result.success()
        } catch (e: Exception) {
            NtfyDiagnostics.log("worker failed: ${e.javaClass.simpleName}: ${e.message}")
            Timber.e(e, "NtfyLogWorker failed")
            Result.retry()
        }
    }

    private suspend fun processQueue() {
        // Авто-отправка может быть выключена ползунком «Отправлять логи»: тогда логи остаются
        // локально и на сервер не уходят, даже если воркер запущен по расписанию.
        val logger = NtfyLogger.get()
        if (logger != null && !logger.isAutoSendEnabled()) {
            NtfyDiagnostics.log("worker: auto-send disabled, skip")
            Timber.d("NtfyLogWorker: авто-отправка выключена в настройках, пропуск отправки")
            return
        }
        NtfyUploader.flush(applicationContext, config)
    }
}

/**
 * Расширение для удобного запуска разовой отправки через WorkManager.
 */
fun Context.enqueueNtfyLogWorker(config: NtfyConfig = NtfyConfig.fromContext(this)) {
    // WorkManager может бросить при ленивой инициализации (например, если R8 вырезал Room-классы
    // WorkDatabase в release). ntfy вспомогательный — сбой не должен ронять вызывающий код (в т.ч.
    // старт VPN), поэтому глушим и логируем.
    runCatching {
        val workRequest = OneTimeWorkRequestBuilder<NtfyLogWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag(config.workerName)
            .build()

        WorkManager.getInstance(this)
            .enqueueUniqueWork(config.workerName, ExistingWorkPolicy.REPLACE, workRequest)
    }.onFailure {
        NtfyDiagnostics.log("enqueue one-time work failed: ${it.message}")
        Timber.w(it, "NtfyLogWorker: не удалось поставить разовую задачу отправки")
    }
}

/**
 * Расширение для периодической проверки очереди (фон, если процесс жив).
 */
fun Context.schedulePeriodicNtfyWorker(config: NtfyConfig = NtfyConfig.fromContext(this), intervalMinutes: Long = 15) {
    runCatching {
        val workRequest = PeriodicWorkRequestBuilder<NtfyLogWorker>(intervalMinutes, java.util.concurrent.TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag("${config.workerName}_periodic")
            .build()

        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                "${config.workerName}_periodic",
                ExistingPeriodicWorkPolicy.REPLACE,
                workRequest
            )
    }.onFailure {
        NtfyDiagnostics.log("schedule periodic work failed: ${it.message}")
        Timber.w(it, "NtfyLogWorker: не удалось запланировать периодическую отправку")
    }
}
