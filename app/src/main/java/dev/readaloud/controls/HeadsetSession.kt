package dev.readaloud.controls

import android.content.Context
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock

/**
 * A MediaSession so the headset (wired or Bluetooth) play/pause button reaches the app. Android
 * sends media buttons to the active session that played last. Only active while the setting
 * is on and the app is in front: speech stops when the app goes to the background anyway.
 */
class HeadsetSession(context: Context, private val keys: HardwareKeys) {
    private val session = MediaSession(context, "ReadAloud").apply {
        setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() {
                    keys.onMedia(MediaCommand.PLAY)
                }

                override fun onPause() {
                    keys.onMedia(MediaCommand.PAUSE)
                }

                override fun onStop() {
                    keys.onMedia(MediaCommand.STOP)
                }

                override fun onSkipToNext() {
                    keys.onMedia(MediaCommand.NEXT)
                }

                override fun onSkipToPrevious() {
                    keys.onMedia(MediaCommand.PREVIOUS)
                }
            }
        )
    }

    /** Call when the setting, the app's visibility, or what is being spoken changes. */
    fun update(enabled: Boolean, speaking: Boolean, reading: Boolean) {
        if (!enabled) {
            if (session.isActive) session.isActive = false
            return
        }
        val state = when {
            speaking -> PlaybackState.STATE_PLAYING
            reading -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }
        session.setPlaybackState(
            PlaybackState
                .Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS
                ).setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f, SystemClock.elapsedRealtime())
                .build()
        )
        if (!session.isActive) session.isActive = true
    }

    fun deactivate() {
        session.isActive = false
    }

    fun release() = session.release()
}
