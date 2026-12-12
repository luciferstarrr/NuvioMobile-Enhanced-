package com.nuvio.app.features.cloudstream

import java.security.MessageDigest

internal actual fun cloudStreamSha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { byte -> "%02x".format(byte) }
