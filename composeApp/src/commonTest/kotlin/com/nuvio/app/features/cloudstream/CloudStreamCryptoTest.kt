package com.nuvio.app.features.cloudstream

import kotlin.test.Test
import kotlin.test.assertEquals

class CloudStreamCryptoTest {
    @Test
    fun `sha256 matches standard digest`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            cloudStreamSha256("abc".encodeToByteArray()),
        )
    }
}
