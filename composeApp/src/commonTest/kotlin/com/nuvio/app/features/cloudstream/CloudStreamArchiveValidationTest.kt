package com.nuvio.app.features.cloudstream

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CloudStreamArchiveValidationTest {
    @Test
    fun `accepts ZIP local file header used by cs3 packages`() {
        assertTrue(byteArrayOf(0x50, 0x4b, 0x03, 0x04).map(Int::toByte).toByteArray().isCloudStreamArchive())
    }

    @Test
    fun `rejects empty and non ZIP payloads`() {
        assertFalse(byteArrayOf().isCloudStreamArchive())
        assertFalse("not an archive".encodeToByteArray().isCloudStreamArchive())
        assertFalse(byteArrayOf(0x50, 0x4b, 0x05, 0x06).map(Int::toByte).toByteArray().isCloudStreamArchive())
    }
}
