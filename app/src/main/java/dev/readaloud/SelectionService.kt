package dev.readaloud

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.OcrResult
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import dev.readaloud.ui.reader.ReaderController
import dev.readaloud.ui.reader.ReaderPhase
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * "Speak" in Android's menu for selected text (T29). Android only offers activities there,
 * so this one hands the text to [SelectionService] and is gone before anything is drawn.
 */
class ReadSelectionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        if (!text.isNullOrBlank()) startForegroundService(SelectionService.read(this, text))
        finish()
    }
}

/**
 * Reads selected text while the user stays in the other app. Android shows a player for it in the
 * notifications and on the lock screen, and headset buttons work. Opening Read Aloud ends it.
 */
class SelectionService : Service() {
    private val app get() = application as ReadAloudApp
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var scope = MainScope()
    private lateinit var controller: ReaderController
    private lateinit var session: MediaSession
    private var closing: Job? = null
    private var lastStart = 0

    /** Something else needs the sound, such as a phone call or another player. */
    private val focus by lazy {
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            ).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change -> if (change < 0) controller.pause() }
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Also after [close], if text is selected before Android has taken the service down. */
    private fun open() {
        running = this
        scope = MainScope()
        // Asked for by name, so it speaks even with the app's voice turned off, like Help.
        controller = ReaderController(app.plainSpeaker, NoPictures, app.feedback, scope, Quiet)
        session = MediaSession(this, "ReadAloudSelection").apply {
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, TITLE).build())
            setCallback(Buttons())
            isActive = true
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, TITLE, NotificationManager.IMPORTANCE_LOW)
        )
        scope.launch {
            controller.ui.collect { ui ->
                when {
                    ui.finished -> close()
                    ui.phase == ReaderPhase.RESULT -> show(ui.speaking)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val text = intent?.getStringExtra(TEXT)
        if (text != null) {
            if (running !== this) open()
            startForeground(NOTIFICATION, notification(playing = true))
            audio.requestAudioFocus(focus)
            // A line break is the end of a paragraph or list item here, not of a printed line.
            controller.readDocument(null) { text.replace(Regex("""\s*\n\s*"""), "\n\n") }
        } else if (running === this) {
            onButton(intent?.action)
        } else {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun onButton(action: String?) {
        when (action) {
            PLAY -> if (!controller.ui.value.speaking) {
                audio.requestAudioFocus(focus)
                controller.togglePause()
            }

            PAUSE -> controller.pause()

            NEXT -> controller.next()

            PREVIOUS -> controller.previous()

            STOP -> close()
        }
    }

    private inner class Buttons : MediaSession.Callback() {
        override fun onPlay() = onButton(PLAY)

        override fun onPause() = onButton(PAUSE)

        override fun onSkipToNext() = onButton(NEXT)

        override fun onSkipToPrevious() = onButton(PREVIOUS)

        override fun onStop() = onButton(STOP)

        override fun onCustomAction(action: String, extras: Bundle?) = onButton(action)

        /** Headset buttons; the setting for them doesn't concern the player on the screen. */
        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean =
            !app.settings.headsetButton || super.onMediaButtonEvent(mediaButtonIntent)
    }

    private fun show(playing: Boolean) {
        session.setPlaybackState(
            PlaybackState
                .Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS
                ).addCustomAction(STOP, "Stop", R.drawable.ic_stop)
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1f,
                    SystemClock.elapsedRealtime()
                ).build()
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(playing))
        closing?.cancel()
        // Not left in the notifications for good when it is paused and forgotten.
        if (!playing) {
            closing = scope.launch {
                delay(FORGOTTEN_MS)
                close()
            }
        }
    }

    /** Doesn't show the text: it could be private, and this is on the lock screen too. */
    private fun notification(playing: Boolean): Notification = Notification
        .Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_read_text)
        .setContentTitle(TITLE)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .setOngoing(true)
        // Android 13 and later take the buttons from the session instead.
        .addAction(button(PREVIOUS, "Previous sentence", android.R.drawable.ic_media_previous))
        .addAction(
            if (playing) {
                button(PAUSE, "Pause", android.R.drawable.ic_media_pause)
            } else {
                button(PLAY, "Resume", android.R.drawable.ic_media_play)
            }
        ).addAction(button(NEXT, "Next sentence", android.R.drawable.ic_media_next))
        .addAction(button(STOP, "Stop", R.drawable.ic_stop))
        .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 3))
        .build()

    private fun button(action: String, label: String, icon: Int): Notification.Action {
        val press = PendingIntent.getService(
            this,
            0,
            Intent(this, SelectionService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, press).build()
    }

    /** Stops reading at once, and never later: by then something else may be speaking. */
    private fun close() {
        if (running !== this) return
        running = null
        controller.hush()
        scope.cancel()
        audio.abandonAudioFocusRequest(focus)
        session.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        // Unless more text is on its way.
        stopSelf(lastStart)
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    /** Selected text needs no recognizing, so no model is loaded. */
    private object NoPictures : OcrEngine {
        override suspend fun recognize(bitmap: Bitmap): OcrResult = error("there is no picture")
    }

    /** "Paused." and the like are left out: over another app, the silence says it. */
    private object Quiet : Speaker {
        override val state = MutableStateFlow(SpeechState())
        override var rate = 1f

        override fun speak(text: String, interrupt: Boolean, startSentence: Int) = Unit

        override fun stop() = Unit
    }

    companion object {
        private const val TEXT = "text"
        private const val PLAY = "dev.readaloud.PLAY"
        private const val PAUSE = "dev.readaloud.PAUSE"
        private const val NEXT = "dev.readaloud.NEXT"
        private const val PREVIOUS = "dev.readaloud.PREVIOUS"
        private const val STOP = "dev.readaloud.STOP"
        private const val CHANNEL = "selection"
        private const val NOTIFICATION = 1
        private const val TITLE = "Reading selected text"
        private const val FORGOTTEN_MS = 10 * 60_000L

        private var running: SelectionService? = null

        fun read(context: Context, text: String): Intent =
            Intent(context, SelectionService::class.java).putExtra(TEXT, text)

        /** Ends the reading. False if there was none. */
        fun end(): Boolean {
            val reading = running ?: return false
            reading.close()
            return true
        }
    }
}
