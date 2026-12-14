package org.olcbox.app.ntfy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.olcbox.app.ntfy.config.NtfyConfig
import org.olcbox.app.ntfy.model.LogLevel
import org.olcbox.app.ntfy.model.NtfyLogEntry
import org.olcbox.app.ntfy.model.SendResult

class NtfyLoggerTest {
    
    @Test
    fun `log level priority mapping`() {
        assertEquals(2, LogLevel.DEBUG.ntfyPriority)
        assertEquals(3, LogLevel.INFO.ntfyPriority)
        assertEquals(4, LogLevel.WARN.ntfyPriority)
        assertEquals(5, LogLevel.ERROR.ntfyPriority)
    }
    
    @Test
    fun `entry priority matches level`() {
        val entry = NtfyLogEntry(level = LogLevel.WARN, message = "test", title = "Test")
        assertEquals(4, entry.priority)
    }
    
    @Test
    fun `entry is ready when nextRetryAt is zero`() {
        val entry = NtfyLogEntry(level = LogLevel.INFO, message = "test", title = "Test", nextRetryAt = 0)
        assertTrue(entry.isReady())
    }
    
    @Test
    fun `entry not ready when nextRetryAt in future`() {
        val entry = NtfyLogEntry(level = LogLevel.INFO, message = "test", title = "Test", nextRetryAt = System.currentTimeMillis() + 10000)
        assertFalse(entry.isReady())
    }
    
    @Test
    fun `withIncrementedRetry increases count and sets nextRetryAt`() {
        val entry = NtfyLogEntry(
            level = LogLevel.ERROR,
            message = "test",
            title = "Test",
            retryCount = 0,
            nextRetryAt = 0
        )
        
        val updated = entry.withIncrementedRetry(1000, 5000)
        
        assertEquals(1, updated.retryCount)
        assertTrue(updated.nextRetryAt > System.currentTimeMillis())
        assertTrue(updated.nextRetryAt <= System.currentTimeMillis() + 5000)
    }
    
    @Test
    fun `withIncrementedRetry caps at maxDelay`() {
        val entry = NtfyLogEntry(
            level = LogLevel.ERROR,
            message = "test",
            title = "Test",
            retryCount = 10, // large retry count
            nextRetryAt = 0
        )
        
        val updated = entry.withIncrementedRetry(1000, 5000)
        
        assertTrue(updated.nextRetryAt <= System.currentTimeMillis() + 5000)
    }
    
    @Test
    fun `send result success`() {
        val result = SendResult.Success(42)
        assertEquals(42, result.entryId)
    }
    
    @Test
    fun `send result retry`() {
        val entry = NtfyLogEntry(level = LogLevel.INFO, message = "test", title = "Test")
        val result = SendResult.Retry(entry)
        assertEquals(entry, result.entry)
    }
    
    @Test
    fun `send result failed`() {
        val entry = NtfyLogEntry(level = LogLevel.INFO, message = "test", title = "Test")
        val result = SendResult.Failed(entry, "Connection timeout")
        assertEquals(entry, result.entry)
        assertEquals("Connection timeout", result.error)
    }
    
    @Test
    fun `send result dropped`() {
        val result = SendResult.Dropped(123, "Max retries exceeded")
        assertEquals(123, result.entryId)
        assertEquals("Max retries exceeded", result.reason)
    }
    
    @Test
    fun `config from gradle properties`() {
        val config = NtfyConfig(
            baseUrl = "https://custom.ntfy.sh",
            topic = "custom-topic",
            minPriority = 4
        )
        
        assertEquals("https://custom.ntfy.sh", config.baseUrl)
        assertEquals("custom-topic", config.topic)
        assertEquals(4, config.minPriority)
        assertEquals("https://custom.ntfy.sh/custom-topic", config.endpointUrl)
    }
    
    @Test
    fun `log level min priority filtering`() {
        val config = NtfyConfig(minPriority = LogLevel.WARN.ntfyPriority)
        
        assertTrue(LogLevel.ERROR.ntfyPriority >= config.minPriority)
        assertTrue(LogLevel.WARN.ntfyPriority >= config.minPriority)
        assertFalse(LogLevel.INFO.ntfyPriority >= config.minPriority)
        assertFalse(LogLevel.DEBUG.ntfyPriority >= config.minPriority)
    }
}