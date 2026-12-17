package com.nuvio.app.features.streams

import android.app.Application
import android.content.Context
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StreamLinkCacheTokenTest {
    private val key = StreamLinkCacheRepository.contentKey(type = "movie", videoId = "tt123")

    @Before
    fun initialize() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("nuvio_stream_link_cache", Context.MODE_PRIVATE).edit().clear().commit()
        StreamLinkCacheStorage.initialize(context)
    }

    @Test
    fun linksWithExpiringCredentialsOrHostsAreDiscarded() {
        val urls = listOf(
            "https://cdn.example.com/file?token=abc",
            "https://cdn.example.com/file?Expires=1234",
            "https://cdn.example.com/file?X-Amz-Signature=abc",
            "https://cdn.example.com/file?X-Amz-Expires=60",
            "https://cdn.example.com/file?%74oken=abc",
            "https://bucket.r2.cloudflarestorage.com/file",
            "https://pixeldrain.dev/file",
            "https://cdn.pixeldrain.com/file",
            "https://video-downloads.googleusercontent.com/file",
        )

        for (url in urls) {
            saveLink(url)
            assertNull(StreamLinkCacheRepository.getValid(key, ONE_HOUR_MS), url)
        }
    }

    @Test
    fun previouslySavedSignedLinkIsDiscardedOnRead() {
        val url = "https://cdn.example.com/file?token=abc"
        val entry = CachedStreamLink(url, "1080p", "Test", "addon:test", epochMs())
        val hashedKey = "stream_link_" + key.fold(0L) { acc, c -> acc * 31 + c.code }.toULong()
        StreamLinkCacheStorage.saveEntry(
            hashedKey,
            kotlinx.serialization.json.Json.encodeToString(CachedStreamLink.serializer(), entry),
        )

        assertNull(StreamLinkCacheRepository.getValid(key, ONE_HOUR_MS))
        assertNull(StreamLinkCacheStorage.loadEntry(hashedKey))
    }

    @Test
    fun ordinaryDirectLinkCanStillBeReused() {
        val url = "https://pixeldrain.com.example.com/file?quality=1080"
        saveLink(url)
        assertEquals(url, StreamLinkCacheRepository.getValid(key, ONE_HOUR_MS)?.url)
    }

    private fun saveLink(url: String) {
        StreamLinkCacheRepository.save(
            contentKey = key,
            url = url,
            streamName = "1080p",
            addonName = "Test",
            addonId = "addon:test",
        )
    }

    private companion object {
        const val ONE_HOUR_MS = 60L * 60L * 1000L
    }
}
