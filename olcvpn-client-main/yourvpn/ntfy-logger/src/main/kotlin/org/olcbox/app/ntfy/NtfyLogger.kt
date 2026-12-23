package org.olcbox.app.ntfy

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.olcbox.app.ntfy.config.NtfyConfig
import org.olcbox.app.ntfy.db.NtfyQueue
import org.olcbox.app.ntfy.model.LogLevel
import org.olcbox.app.ntfy.model.NtfyLogEntry
import org.olcbox.app.ntfy.sanitizer.LogSanitizer
import org.olcbox.app.ntfy.worker.schedulePeriodicNtfyWorker
import timber.log.Timber

/**
 * Основной класс для логирования в ntfy.
 * Интегрируется с Timber, предоставляет API для ручной отправки,
 * управляет очередью, санитизацией и Worker'ом.
 */
class NtfyLogger private constructor(
    private val context: Context,
    private val config: NtfyConfig
) {
    private val queue by lazy { NtfyQueue.getInstance(context) }
    private val sanitizer = LogSanitizer(config.allowPii)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var isInitialized = false

    @Volatile
    private var _lastSuccessfulSend: Long = 0

    // Атомарный дебаунс: сравнение и запись делаются одним CAS, иначе при параллельных вызовах
    // log() несколько потоков могли одновременно увидеть «пора» и запустить лишние flush.
    private val lastEnqueueAtMs = java.util.concurrent.atomic.AtomicLong(0)

    /** Timber-tree, посаженный в [initialize]; нужен, чтобы снять его в [shutdown]. */
    private var timberTree: NtfyTimberTree? = null

    /**
     * Runtime-переключатель авто-отправки (ползунок «Отправлять логи» в настройках приложения).
     * Приоритетнее [NtfyConfig.autoSendEnabled]: сохраняется в SharedPreferences, поэтому его значение
     * известно сразу при холодном старте (до того как UI загрузит настройки). Когда false — логи
     * остаются локально (в очереди/журнале) и не отправляются на сервер.
     */
    @Volatile
    private var autoSendEnabled: Boolean = false

    init {
        _lastSuccessfulSend = loadLastSuccessfulSend()
        autoSendEnabled = loadAutoSendEnabled()
    }

    companion object {
        private const val PREFS = "ntfy_logger"
        private const val KEY_LAST_SEND = "last_successful_send"
        private const val KEY_AUTO_SEND = "auto_send_enabled"

        /**
         * Logcat tag for ntfy diagnostics. The app journal's full-log capture picks this up (it skips
         * only "OlcboxVpnService"), so the whole upload pipeline becomes visible in «Логи» instead of
         * being hidden behind the Timber-only NtfyTimberTree.
         */
        private const val TAG_LOG = "NtfyLogger"

        /** Минимальный интервал между постановками воркера (защита от log storm). */
        private const val ENQUEUE_DEBOUNCE_MS = 5_000L

        /**
         * Маркеры, по которым строкам журнала приложения присваивается уровень WARN/ERROR.
         * Матчим по НАЧАЛУ слова, а не по подстроке: иначе служебные поля вида `probeFail=0`
         * ложно триггерят маркер "fail" и превращают рядовой heartbeat в WARN (весь журнал «failed»
         * и искать проблемы невозможно). Реализовано простым поиском подстроки + проверкой
         * левой границы ([containsWordPrefix]) — дешевле regex на hot-path.
         */
        private val APP_ERROR_MARKERS = listOf(
            "error", "exception", "crash", "fatal", "uncaught", "not responding"
        )
        private val APP_WARN_MARKERS = listOf(
            "warn", "fail", "timeout", "timed out", "unreachable", "refused", "abort", "stalled", "denied",
            // Сокращённые токены журнала (см. ЛОГИ_ФОРМАТ.md). Без них эти строки классифицировались как
            // INFO и отсекались дефолтным порогом minPriority = 4 (WARN) в релизных/CI-сборках, то есть
            // сигналы залипания (первая неудачная проба, столл, заморозка, срабатывание watchdog) не
            // доходили до ntfy. Проверяй этот список при добавлении новых коротких токенов.
            "stall", "pf", "frz", "wd "
        )

        @Volatile
        private var INSTANCE: NtfyLogger? = null

        /** Инициализирует синглтон (вызывать в Application.onCreate()) */
        fun init(application: Application, config: NtfyConfig = NtfyConfig.fromContext(application)): NtfyLogger {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: NtfyLogger(application, config).also { logger ->
                    // Сначала полностью инициализируем, лишь затем публикуем INSTANCE: иначе другой
                    // поток получит экземпляр с isInitialized=false и молча потеряет лог.
                    logger.initialize()
                    INSTANCE = logger
                }
            }
        }

        /** Получает инициализированный экземпляр */
        fun get(): NtfyLogger? = INSTANCE

        /** Принудительно сбрасывает инстанс (для тестов) */
        fun reset() {
            INSTANCE?.shutdown()
            INSTANCE = null
        }

        /** Обновляет время последней успешной отправки из Worker'а. */
        fun updateLastSuccessfulSend(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_SEND, System.currentTimeMillis())
                .apply()
        }
    }

    private fun initialize() {
        if (isInitialized) return

        // Настраиваем Timber (запоминаем tree, чтобы снять его в shutdown()).
        val tree = NtfyTimberTree(this)
        Timber.plant(tree)
        timberTree = tree

        // Планируем периодическую проверку очереди (фон, если процесс жив)
        context.schedulePeriodicNtfyWorker(config)

        isInitialized = true
        // Сразу пробуем отправить накопленное (только если авто-отправка включена)
        if (autoSendEnabled) flushNow()
        NtfyDiagnostics.log(
            "init: topic=${config.topic} token=${if (config.bearerToken.isBlank()) "MISSING" else "set"} " +
                "autoSend=$autoSendEnabled minPriority=${config.minPriority} url=${config.baseUrl}"
        )
        Timber.i("NtfyLogger initialized (minPriority: ${config.minPriority})")
    }

    /**
     * Логирует сообщение с указанным уровнем.
     * Не блокирует вызывающий поток — кладёт в очередь.
     */
    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        if (!isInitialized) {
            Log.w("NtfyLogger", "Not initialized, skipping log: $message")
            return
        }

        if (level.ntfyPriority < config.minPriority) {
            return // Уровень ниже порога
        }

        scope.launch {
            try {
                val fullMessage = buildMessage(tag, message, throwable)
                val sanitized = if (config.sanitizeEnabled) {
                    sanitizer.sanitize(fullMessage)
                } else {
                    org.olcbox.app.ntfy.sanitizer.SanitizedResult(fullMessage, false)
                }

                val entry = NtfyLogEntry(
                    level = level,
                    message = sanitized.text,
                    title = buildTitle(level, tag),
                    tags = buildTags(level),
                    metadata = buildMetadata(tag, throwable)
                )

                val id = queue.insert(entry)
                NtfyDiagnostics.log("queued id=$id level=$level tag=$tag")
                Timber.d("NtfyLogger: queued log id=$id level=$level tag=$tag")

                // Пытаемся сразу отправить, если сеть есть (с дебаунсом, чтобы не дёргать
                // WorkManager-транзакцию на каждое сообщение при log storm).
                val now = System.currentTimeMillis()
                val previous = lastEnqueueAtMs.get()
                if (now - previous >= ENQUEUE_DEBOUNCE_MS &&
                    lastEnqueueAtMs.compareAndSet(previous, now)
                ) {
                    flushNow()
                }
            } catch (e: Exception) {
                Log.e("NtfyLogger", "Failed to queue log", e)
            }
        }
    }

    /** Удобные методы для каждого уровня */
    fun v(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.DEBUG, tag, message, throwable)
    fun d(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.DEBUG, tag, message, throwable)
    fun i(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.INFO, tag, message, throwable)
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.WARN, tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.ERROR, tag, message, throwable)
    fun wtf(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.ERROR, tag, message, throwable)

    /**
     * Публикует строку журнала самого приложения. Приложение логирует через `android.util.Log` /
     * `OlcboxVpnState.addLog`, а не через Timber, поэтому [NtfyTimberTree] такие строки не видит и
     * очередь ntfy оставалась пустой. Уровень определяется по содержимому строки (WARN/ERROR для
     * ошибок, иначе INFO).
     */
    fun logAppLine(tag: String, message: String) {
        // Hot path: called for every journal line. Bail out before any per-line work when the logger
        // is not up yet; the marker check below is a literal substring search with a cheap boundary
        // test, so no lowercased copy or regex Matcher is allocated per line.
        if (message.isBlank() || !isInitialized) return
        val level = when {
            APP_ERROR_MARKERS.any { message.containsWordPrefix(it) } -> LogLevel.ERROR
            APP_WARN_MARKERS.any { message.containsWordPrefix(it) } -> LogLevel.WARN
            else -> LogLevel.INFO
        }
        log(level, tag, message)
    }

    /**
     * true, если [marker] входит в строку как НАЧАЛО слова (не внутри другого слова). Регистр
     * игнорируется. Так `probeFail`/`prefail` не совпадают с маркером "fail", а `PROBE-FAIL` и
     * `failed` — совпадают.
     */
    private fun String.containsWordPrefix(marker: String): Boolean {
        var from = 0
        while (true) {
            val i = indexOf(marker, from, ignoreCase = true)
            if (i < 0) return false
            val c = if (i == 0) null else this[i - 1]
            if (c == null || (!c.isLetterOrDigit() && c != '_')) return true
            from = i + 1
        }
    }

    private fun buildMessage(tag: String, message: String, throwable: Throwable?): String {
        val sb = StringBuilder()
        sb.append("[$tag] ")
        sb.append(message)
        throwable?.let {
            sb.append("\n")
            sb.append(Log.getStackTraceString(it))
        }
        return sb.toString()
    }

    private fun buildTitle(level: LogLevel, tag: String): String = tag

    private fun buildTags(level: LogLevel): String {
        val baseTags = "android"
        val levelTag = when (level) {
            LogLevel.ERROR -> "rotating_light"
            LogLevel.WARN -> "warning"
            LogLevel.INFO -> "information_source"
            LogLevel.DEBUG -> "mag"
        }
        return "$baseTags,$levelTag"
    }

    private fun buildMetadata(tag: String, throwable: Throwable?): String? {
        return try {
            JSONObject().apply {
                put("tag", tag)
                put("throwable", throwable?.javaClass?.simpleName ?: JSONObject.NULL)
                put("thread", Thread.currentThread().name)
                put("timestamp", System.currentTimeMillis())
            }.toString()
        } catch (e: Exception) {
            null
        }
    }

    /** Полностью останавливает логгер (для тестов или shutdown) */
    fun shutdown() {
        scope.cancel()
        // Снимаем Timber-tree: иначе повторный init() (или reset() + init() в тестах) насаживал бы
        // дублирующиеся деревья и каждый лог уходил бы в очередь многократно.
        timberTree?.let { Timber.uproot(it) }
        timberTree = null
        runCatching {
            WorkManager.getInstance(context).let { wm ->
                wm.cancelAllWorkByTag(config.workerName)
                wm.cancelAllWorkByTag("${config.workerName}_periodic")
            }
        }
        isInitialized = false
    }

    /**
     * Триггер отправки при переподключении VPN.
     * Отправляет логи только если с последней успешной отправки прошло >= minSendIntervalMinutes.
     * Возвращает true, если отправка запущена.
     */
    fun triggerSendOnReconnect(): Boolean {
        if (!config.autoSendEnabled || !autoSendEnabled) {
            NtfyDiagnostics.log("trigger: skip (auto-send disabled)")
            return false
        }

        val now = System.currentTimeMillis()
        val minIntervalMs = config.minSendIntervalMinutes * 60_000L
        // Читаем последнее время отправки каждый раз (а не кэш в памяти): воркер пишет его из
        // другого места/потока, и в памяти значение иначе «застывает» на старте процесса.
        val lastSuccessfulSend = loadLastSuccessfulSend()
        if (now - lastSuccessfulSend < minIntervalMs) {
            NtfyDiagnostics.log("trigger: skip (throttled ${(now - lastSuccessfulSend) / 1000}s < ${config.minSendIntervalMinutes}m)")
            Timber.d("NtfyLogger: пропуск отправки при переподключении (с последней отправки прошло ${(now - lastSuccessfulSend) / 1000} сек, мин. ${config.minSendIntervalMinutes} мин)")
            return false
        }

        NtfyDiagnostics.log("trigger: flush now (reconnect)")
        Timber.i("NtfyLogger: запуск отправки логов по триггеру переподключения VPN")
        flushNow()
        return true
    }

    /**
     * Немедленная выгрузка очереди прямо в процессе приложения. Не зависит от WorkManager (который в
     * release-сборке может не запускать задачу) — используется триггером переподключения и при
     * накоплении строк журнала.
     */
    fun flushNow() {
        if (!config.autoSendEnabled || !autoSendEnabled) return
        // Троттлинг: не чаще одного раза в minSendIntervalMinutes с последней УСПЕШНОЙ отправки.
        // Раньше flushNow слал безусловно, из-за чего LogUploadTrigger (обновление подписки) и
        // внутренние вызовы обходили лимит и могли спамить ntfy (429). Периодический Worker шлёт
        // напрямую через NtfyUploader.flush и накопленное не теряется.
        val now = System.currentTimeMillis()
        val minIntervalMs = config.minSendIntervalMinutes * 60_000L
        if (now - loadLastSuccessfulSend() < minIntervalMs) {
            NtfyDiagnostics.log("flushNow: skip (throttled)")
            return
        }
        scope.launch {
            runCatching { NtfyUploader.flush(context, config) }
                .onFailure { NtfyDiagnostics.log("flush failed: ${it.message}") }
        }
    }

    /**
     * Аварийный путь для НЕОБРАБОТАННОГО исключения (краш приложения). Пишет стек в очередь сразу и
     * пытается отправить его без троттлинга: краши редки, а это единственный способ увидеть стек без
     * adb/logcat. Блокирует вызывающий поток ограниченно (процесс всё равно умирает).
     */
    fun reportUncaught(tag: String, throwable: Throwable) {
        runCatching {
            if (!isInitialized) return
            val message = buildMessage(tag, "UNCAUGHT EXCEPTION", throwable)
            val sanitized = if (config.sanitizeEnabled) sanitizer.sanitize(message).text else message
            val entry = NtfyLogEntry(
                level = LogLevel.ERROR,
                message = sanitized,
                title = buildTitle(LogLevel.ERROR, tag),
                tags = buildTags(LogLevel.ERROR),
                metadata = buildMetadata(tag, throwable)
            )
            // queue.insert/flush — suspend, поэтому синхронно через runBlocking: обработчик краша и так
            // работает на пути завершения процесса, а без блокировки запись может не успеть до kill.
            runBlocking {
                queue.insert(entry)
                if (config.autoSendEnabled && autoSendEnabled) {
                    withTimeoutOrNull(8_000) {
                        runCatching { NtfyUploader.flush(context, config) }
                    }
                }
            }
        }
    }

    /** Вызывается при успешной отправке батча из Worker'а */
    fun onBatchSentSuccessfully() {
        _lastSuccessfulSend = System.currentTimeMillis()
        saveLastSuccessfulSend(_lastSuccessfulSend)
    }

    /**
     * Устанавливает режим авто-отправки из настроек приложения и сохраняет его, чтобы он был
     * известен сразу при следующем холодном старте (до загрузки UI-настроек).
     */
    fun setAutoSendEnabled(enabled: Boolean) {
        autoSendEnabled = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_SEND, enabled)
            .apply()
    }

    /** Текущий режим авто-отправки (учитывает пользовательскую настройку и сборку). */
    fun isAutoSendEnabled(): Boolean = autoSendEnabled && config.autoSendEnabled

    private fun loadAutoSendEnabled(): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_SEND, config.autoSendEnabled)

    private fun saveLastSuccessfulSend(timestamp: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SEND, timestamp)
            .apply()
    }

    private fun loadLastSuccessfulSend(): Long {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SEND, 0)
    }
}

/**
 * Timber Tree для автоматического перехвата логов и отправки в ntfy.
 */
class NtfyTimberTree(private val logger: NtfyLogger) : Timber.Tree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val level = when (priority) {
            Log.DEBUG -> LogLevel.DEBUG
            Log.INFO -> LogLevel.INFO
            Log.WARN -> LogLevel.WARN
            Log.ERROR, Log.ASSERT -> LogLevel.ERROR
            else -> LogLevel.DEBUG
        }

        val tagStr = tag ?: "UNKNOWN"

        // Не логируем сами ntfy логи (защита от зацикливания)
        if (tagStr.startsWith("Ntfy") || tagStr.startsWith("okhttp", ignoreCase = true)) return

        logger.log(level, tagStr, message, t)
    }
}
