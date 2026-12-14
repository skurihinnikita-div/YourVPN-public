package org.olcbox.app.ntfy.sanitizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSanitizerTest {
    
    private val sanitizer = LogSanitizer(allowPii = false)
    private val sanitizerWithPii = LogSanitizer(allowPii = true)
    
    @Test
    fun `sanitize removes token`() {
        val input = "api_key=abc123secret"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertEquals("api_key=[REDACTED]", result.text)
    }
    
    @Test
    fun `sanitize removes password`() {
        val input = "password=mySecretPass123"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertEquals("password=[REDACTED]", result.text)
    }
    
    @Test
    fun `sanitize removes bearer token`() {
        val input = "Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED]"))
    }
    
    @Test
    fun `sanitize removes jwt token`() {
        val input = "token=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIiwiaWF0IjoxNTE2MjM5MDIyfQ.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED]"))
    }
    
    @Test
    fun `sanitize removes email when pii disabled`() {
        val input = "user@example.com"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertEquals("[PII]", result.text)
    }
    
    @Test
    fun `sanitize keeps email when pii allowed`() {
        val input = "user@example.com"
        val result = sanitizerWithPii.sanitize(input)
        assertFalse(result.wasModified)
        assertEquals("user@example.com", result.text)
    }
    
    @Test
    fun `sanitize removes phone when pii disabled`() {
        val input = "Call me at +1-555-123-4567"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[PII]"))
    }
    
    @Test
    fun `sanitize keeps ipv4 for diagnostics`() {
        val input = "Connecting to 203.0.113.7"
        val result = sanitizer.sanitize(input)
        assertFalse(result.wasModified)
        assertEquals(input, result.text)
    }
    
    @Test
    fun `sanitize truncates long base64`() {
        val longBase64 = "A".repeat(200)
        val input = "cert=$longBase64"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[TRUNCATED"))
        assertTrue(result.text.contains("100 chars]"))
    }
    
    @Test
    fun `sanitize removes aws keys`() {
        val input = "aws_access_key_id=AKIAIOSFODNN7EXAMPLE"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED]"))
    }
    
    @Test
    fun `sanitize removes private key header`() {
        val input = "-----BEGIN PRIVATE KEY-----\nMIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSkAgEAAoIBAQD..."
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED]"))
    }

    @Test
    fun `sanitize removes full pem block including body`() {
        val body = "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQ"
        val input = "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED_PEM]"))
        assertFalse(result.text.contains(body))
    }
    
    @Test
    fun `sanitize removes url with password`() {
        val input = "https://user:secretpass@api.example.com/data"
        val result = sanitizer.sanitize(input)
        assertTrue(result.wasModified)
        assertTrue(result.text.contains("[REDACTED]"))
    }
    
    @Test
    fun `sanitize keeps normal text unchanged`() {
        val input = "User logged in successfully"
        val result = sanitizer.sanitize(input)
        assertFalse(result.wasModified)
        assertEquals("User logged in successfully", result.text)
    }
    
    @Test
    fun `sanitize handles empty string`() {
        val result = sanitizer.sanitize("")
        assertFalse(result.wasModified)
        assertEquals("", result.text)
    }
    
    @Test
    fun `sanitize handles null-like input`() {
        val result = sanitizer.sanitize("   ")
        assertFalse(result.wasModified)
    }
}