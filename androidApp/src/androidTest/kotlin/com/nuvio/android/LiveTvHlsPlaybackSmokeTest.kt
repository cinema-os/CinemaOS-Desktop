package com.nuvio.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the same Media3 HLS engine family used by CinemaOS on an Android TV emulator.
 * The source is selected from the iPMan snapshot's current verified-live set.
 */
@RunWith(AndroidJUnit4::class)
class LiveTvHlsPlaybackSmokeTest {
    @Test
    fun verifiedIpmAnHlsSourceReachesNativePlayerReadyState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val readyOrError = CountDownLatch(1)
        val playbackError = AtomicReference<PlaybackException?>(null)
        lateinit var player: ExoPlayer

        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(context).build()
            player.volume = 0f
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) readyOrError.countDown()
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackError.set(error)
                    readyOrError.countDown()
                }
            })
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri("https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8")
                    .build(),
            )
            player.prepare()
            player.play()
        }

        try {
            assertTrue(
                "The iPMan Al Jazeera HLS source did not reach Media3 STATE_READY within 60 seconds",
                readyOrError.await(60, TimeUnit.SECONDS),
            )
            assertNull("Native HLS playback failed: ${playbackError.get()?.message}", playbackError.get())
            instrumentation.runOnMainSync {
                assertEquals(Player.STATE_READY, player.playbackState)
                assertTrue(
                    "The HLS player did not select a video track",
                    player.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected },
                )
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }
}
