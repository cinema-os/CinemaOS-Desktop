package com.nuvio.app.features.streams.cinema

/**
 * Small stand-ins for the android.util classes the scrapers were written against, so the same
 * sources compile for Android and for desktop (plain JVM).
 */
internal object Base64 {
    const val DEFAULT = 0
    const val NO_WRAP = 2

    /** Lenient like android.util.Base64.DEFAULT: ignores line breaks and tolerates missing padding. */
    fun decode(input: String, @Suppress("UNUSED_PARAMETER") flags: Int): ByteArray =
        java.util.Base64.getMimeDecoder().decode(input)

    fun encodeToString(input: ByteArray, flags: Int): String =
        if (flags and NO_WRAP != 0) {
            java.util.Base64.getEncoder().encodeToString(input)
        } else {
            java.util.Base64.getMimeEncoder(76, "\n".toByteArray()).encodeToString(input) + "\n"
        }
}

/** Debug logging is dropped on desktop; scrapers only use it for tracing. */
internal object Log {
    fun d(@Suppress("UNUSED_PARAMETER") tag: String, @Suppress("UNUSED_PARAMETER") message: String): Int = 0
}
