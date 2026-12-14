package org.olcbox.app.ntfy.db

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.olcbox.app.ntfy.model.LogLevel
import org.olcbox.app.ntfy.model.NtfyLogEntry
import java.io.File

/**
 * Персистентная очередь логов на файловом журнале (JSON-массив).
 *
 * Заменяет Room: не требует annotation processor (kapt/KSP), переживает отсутствие сети и
 * перезапуск процесса. Объём очереди невелик (десятки-сотни записей), поэтому каждая операция
 * читает и перезаписывает файл целиком под мьютексом — этого достаточно.
 */
class NtfyQueue private constructor(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val mutex = Mutex()

    private suspend fun <T> locked(block: () -> T): T =
        mutex.withLock { withContext(Dispatchers.IO) { block() } }

    private fun load(): MutableList<NtfyLogEntry> {
        if (!file.exists()) return mutableListOf()
        return try {
            val text = file.readText()
            if (text.isBlank()) return mutableListOf()
            val array = JSONArray(text)
            val result = ArrayList<NtfyLogEntry>(array.length())
            for (i in 0 until array.length()) {
                result.add(fromJson(array.getJSONObject(i)))
            }
            result
        } catch (e: Exception) {
            // Повреждённый файл — сохраняем для диагностики и начинаем заново, чтобы не блокировать логирование.
            runCatching { file.copyTo(File(file.parentFile, "$FILE_NAME.corrupt"), overwrite = true) }
            mutableListOf()
        }
    }

    private fun save(entries: List<NtfyLogEntry>) {
        try {
            val array = JSONArray()
            for (entry in entries) array.put(toJson(entry))
            // Атомарная запись: temp + rename, иначе крах в момент writeText теряет всю очередь.
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            // Не даём ошибкам записи падать в вызывающий поток.
        }
    }

    /** Добавить запись, назначая ей автоинкрементный id. */
    suspend fun insert(entry: NtfyLogEntry): Long = locked {
        var entries = load()
        if (entries.size >= MAX_ENTRIES) {
            entries = ArrayList(entries.sortedByDescending { it.timestamp }.take(MAX_ENTRIES - 1))
        }
        val newId = (entries.maxOfOrNull { it.id } ?: 0L) + 1L
        entries.add(entry.copy(id = newId))
        save(entries)
        newId
    }

    suspend fun update(entry: NtfyLogEntry): Int = locked {
        val entries = load()
        val index = entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            entries[index] = entry
            save(entries)
            1
        } else {
            0
        }
    }

    suspend fun deleteById(id: Long): Int = deleteByIds(listOf(id))

    /** Удаляет пачку записей за один проход (вместо N полных перезаписей файла). */
    suspend fun deleteByIds(ids: Collection<Long>): Int = locked {
        if (ids.isEmpty()) return@locked 0
        val entries = load()
        val before = entries.size
        val idSet = ids.toHashSet()
        entries.removeAll { it.id in idSet }
        val removed = before - entries.size
        if (removed > 0) save(entries)
        removed
    }

    suspend fun deleteFailed(maxRetries: Int): Int = locked {
        val entries = load()
        val before = entries.size
        entries.removeAll { it.retryCount >= maxRetries }
        val removed = before - entries.size
        if (removed > 0) save(entries)
        removed
    }

    /** Готовые к отправке записи: время пришло и лимит попыток ещё не исчерпан. */
    suspend fun getAllReadyEntries(now: Long, maxRetries: Int): List<NtfyLogEntry> = locked {
        load()
            .filter { it.nextRetryAt <= now && it.retryCount < maxRetries }
            .sortedBy { it.timestamp }
    }

    suspend fun pruneOldEntries(keepCount: Int): Int = locked {
        val entries = load()
        if (entries.size <= keepCount) {
            0
        } else {
            val kept = entries.sortedByDescending { it.timestamp }.take(keepCount)
            save(kept)
            entries.size - kept.size
        }
    }

    private fun toJson(entry: NtfyLogEntry): JSONObject = JSONObject().apply {
        put("id", entry.id)
        put("level", entry.level.name)
        put("message", entry.message)
        put("title", entry.title)
        put("tags", entry.tags)
        put("timestamp", entry.timestamp)
        put("retryCount", entry.retryCount)
        put("nextRetryAt", entry.nextRetryAt)
        put("lastError", entry.lastError ?: JSONObject.NULL)
        put("metadata", entry.metadata ?: JSONObject.NULL)
    }

    private fun fromJson(obj: JSONObject): NtfyLogEntry = NtfyLogEntry(
        id = obj.optLong("id", 0L),
        level = runCatching { LogLevel.valueOf(obj.optString("level", LogLevel.INFO.name)) }
            .getOrDefault(LogLevel.INFO),
        message = obj.optString("message", ""),
        title = obj.optString("title", ""),
        tags = obj.optString("tags", ""),
        timestamp = obj.optLong("timestamp", 0L),
        retryCount = obj.optInt("retryCount", 0),
        nextRetryAt = obj.optLong("nextRetryAt", 0L),
        lastError = obj.optString("lastError").takeIf { obj.has("lastError") && !obj.isNull("lastError") },
        metadata = obj.optString("metadata").takeIf { obj.has("metadata") && !obj.isNull("metadata") }
    )

    companion object {
        private const val FILE_NAME = "ntfy_log_queue.json"
        private const val MAX_ENTRIES = 500

        @Volatile
        private var INSTANCE: NtfyQueue? = null

        fun getInstance(context: Context): NtfyQueue {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: NtfyQueue(context).also { INSTANCE = it }
            }
        }
    }
}
