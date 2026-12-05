package com.example.askfaculty

import com.example.askfaculty.data.remote.StorageService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityHardeningTest {

    @Test
    fun sanitizePathSegment_stripsTraversalAndSlashes() {
        val evil = "../../etc/passwd?token=abc"
        val cleaned = StorageService.sanitizePathSegment(evil)
        assertFalse(cleaned.contains(".."))
        assertFalse(cleaned.contains("/"))
        assertFalse(cleaned.contains("\\"))
        assertTrue(cleaned.isNotBlank())
    }

    @Test
    fun sanitizePathSegment_blankInputProducesSafeFallback() {
        val cleaned = StorageService.sanitizePathSegment("...")
        assertTrue(cleaned == "file")
    }
}
