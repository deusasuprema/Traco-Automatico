package com.tracolivre.automator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class MusicPlaybackService : Service() {
    private lateinit var audioManager: AudioManager
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var resumeAfterFocusGain = false
    private var currentTitle = ""

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> startPlayback(intent)
            ACTION_RESUME -> resumePlayback()
            ACTION_PAUSE -> pausePlayback()
            ACTION_STOP -> stopPlayback()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releasePlayer()
        abandonAudioFocus()
        super.onDestroy()
    }

    private fun startPlayback(intent: Intent) {
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_URI)
        }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val loopMode = intent.getStringExtra(EXTRA_LOOP_MODE).orEmpty()
        if (uri == null) {
            publishState(STATE_ERROR, "Selecione um arquivo de áudio válido.")
            stopSelf()
            return
        }

        currentTitle = title.ifBlank { getString(R.string.music_unknown_track) }
        startForeground(NOTIFICATION_ID, buildNotification(STATE_LOADING))
        releasePlayer()
        if (!requestAudioFocus()) {
            publishState(STATE_ERROR, "Outro app está usando o áudio. Tente tocar novamente.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        publishState(STATE_LOADING, "Preparando áudio…")
        try {
            val newPlayer = MediaPlayer()
            player = newPlayer
            newPlayer.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (uri.scheme == "https" || uri.scheme == "http") {
                    setDataSource(uri.toString())
                } else {
                    setDataSource(this@MusicPlaybackService, uri)
                }
                setOnPreparedListener {
                    it.start()
                    resumeAfterFocusGain = false
                    publishState(STATE_PLAYING, "Tocando no alto-falante do aparelho.")
                    updateNotification(STATE_PLAYING)
                }
                setOnCompletionListener {
                    isLooping = loopMode == LOOP_ONE
                    if (loopMode == LOOP_ONE) {
                        start()
                        publishState(STATE_PLAYING, "Repetindo a música atual.")
                        updateNotification(STATE_PLAYING)
                    } else {
                        publishCompletedState("A música terminou.", loopMode)
                        stopPlayback()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    releasePlayer()
                    abandonAudioFocus()
                    publishState(STATE_ERROR, "Não foi possível reproduzir este arquivo de áudio.")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    true
                }
            }
            newPlayer.prepareAsync()
        } catch (exception: IllegalArgumentException) {
            handlePlaybackError(exception)
        } catch (exception: java.io.IOException) {
            handlePlaybackError(exception)
        } catch (exception: IllegalStateException) {
            handlePlaybackError(exception)
        } catch (exception: SecurityException) {
            handlePlaybackError(exception)
        }
    }

    private fun requestAudioFocus(): Boolean {
        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    player?.setVolume(1f, 1f)
                    if (resumeAfterFocusGain) {
                        player?.start()
                        resumeAfterFocusGain = false
                        publishState(STATE_PLAYING, "Tocando no alto-falante do aparelho.")
                        updateNotification(STATE_PLAYING)
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (shouldKeepPlayingOnTransientFocusLoss()) {
                        resumeAfterFocusGain = false
                        publishState(
                            STATE_PLAYING,
                            "Continuando no volume normal enquanto outro app usa o áudio."
                        )
                        updateNotification(STATE_PLAYING)
                    } else {
                        resumeAfterFocusGain = player?.isPlaying == true
                        player?.pause()
                        publishState(STATE_PAUSED, "Pausado enquanto outro app usa o áudio.")
                        updateNotification(STATE_PAUSED)
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    if (shouldKeepPlayingOnTransientFocusLoss()) {
                        resumeAfterFocusGain = false
                        publishState(
                            STATE_PLAYING,
                            "Continuando no volume normal por sua preferência."
                        )
                        updateNotification(STATE_PLAYING)
                    } else {
                        resumeAfterFocusGain = false
                        player?.pause()
                        publishState(STATE_PAUSED, "Outro app assumiu o áudio. Toque para retomar.")
                        updateNotification(STATE_PAUSED)
                        abandonAudioFocus()
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (!shouldKeepPlayingOnTransientFocusLoss()) {
                        player?.setVolume(0.25f, 0.25f)
                    }
                }
            }
        }

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .setWillPauseWhenDucked(true)
                .build()
            focusRequest = request
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                listener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun resumePlayback() {
        if (player == null) return
        if (!requestAudioFocus()) {
            publishState(STATE_PAUSED, "Outro app está usando o áudio. Tente novamente.")
            return
        }
        player?.start()
        publishState(STATE_PLAYING, "Tocando no alto-falante do aparelho.")
        updateNotification(STATE_PLAYING)
    }

    private fun pausePlayback() {
        resumeAfterFocusGain = false
        if (player?.isPlaying == true) player?.pause()
        abandonAudioFocus()
        publishState(STATE_PAUSED, "Reprodução pausada.")
        updateNotification(STATE_PAUSED)
    }

    private fun stopPlayback() {
        resumeAfterFocusGain = false
        releasePlayer()
        abandonAudioFocus()
        publishState(STATE_STOPPED, "Reprodução parada.")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handlePlaybackError(exception: Exception) {
        android.util.Log.e(TAG, "Audio playback failed", exception)
        releasePlayer()
        abandonAudioFocus()
        publishState(STATE_ERROR, "Não foi possível abrir o arquivo ou stream. Tente outra fonte.")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        player?.setOnPreparedListener(null)
        player?.setOnCompletionListener(null)
        player?.setOnErrorListener(null)
        player?.release()
        player = null
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let(audioManager::abandonAudioFocusRequest)
            focusRequest = null
        }
    }

    private fun shouldKeepPlayingOnTransientFocusLoss(): Boolean =
        getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getBoolean(KEY_CONTINUE_ON_TRANSIENT_FOCUS_LOSS, true)

    private fun publishCompletedState(message: String, loopMode: String) {
        playbackState = STATE_STOPPED
        playbackTitle = currentTitle
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_STATE, STATE_STOPPED)
                .putExtra(EXTRA_TITLE, currentTitle)
                .putExtra(EXTRA_MESSAGE, message)
                .putExtra(EXTRA_COMPLETED, true)
                .putExtra(EXTRA_LOOP_MODE, loopMode)
        )
    }

    private fun publishState(state: String, message: String) {
        playbackState = state
        playbackTitle = currentTitle
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_STATE, state)
                .putExtra(EXTRA_TITLE, currentTitle)
                .putExtra(EXTRA_MESSAGE, message)
        )
    }

    private fun updateNotification(state: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun buildNotification(state: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val action = if (state == STATE_PLAYING || state == STATE_LOADING) {
            ACTION_PAUSE
        } else {
            ACTION_RESUME
        }
        val actionLabel = if (action == ACTION_PAUSE) "Pausar" else "Tocar"
        val actionIcon = if (action == ACTION_PAUSE) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val control = PendingIntent.getService(
            this,
            if (action == ACTION_PAUSE) REQUEST_PAUSE else REQUEST_RESUME,
            Intent(this, MusicPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_accessibility_notification)
            .setContentTitle(currentTitle.ifBlank { getString(R.string.music_notification_title) })
            .setContentText(if (state == STATE_PLAYING) "WeeLife Party DJ · Tocando" else "WeeLife Party DJ · Pausado")
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(state == STATE_PLAYING || state == STATE_LOADING)
            .setOnlyAlertOnce(true)
            .addAction(actionIcon, actionLabel, control)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.music_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.music_notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_PLAY = "com.tracolivre.automator.music.PLAY"
        const val ACTION_RESUME = "com.tracolivre.automator.music.RESUME"
        const val ACTION_PAUSE = "com.tracolivre.automator.music.PAUSE"
        const val ACTION_STOP = "com.tracolivre.automator.music.STOP"
        const val ACTION_STATE_CHANGED = "com.tracolivre.automator.music.STATE_CHANGED"
        const val EXTRA_URI = "audio_uri"
        const val EXTRA_TITLE = "audio_title"
        const val EXTRA_STATE = "playback_state"
        const val EXTRA_MESSAGE = "playback_message"
        const val EXTRA_LOOP_MODE = "loop_mode"
        const val EXTRA_COMPLETED = "playback_completed"
        const val LOOP_NORMAL = "NORMAL"
        const val LOOP_ONE = "ONE"
        const val LOOP_ALL = "ALL"
        const val KEY_CONTINUE_ON_TRANSIENT_FOCUS_LOSS = "continue_on_transient_focus_loss"
        const val STATE_LOADING = "loading"
        const val STATE_PLAYING = "playing"
        const val STATE_PAUSED = "paused"
        const val STATE_STOPPED = "stopped"
        const val STATE_ERROR = "error"

        @Volatile
        var playbackState: String = STATE_STOPPED
            private set

        @Volatile
        var playbackTitle: String = ""
            private set

        private const val CHANNEL_ID = "party_dj_playback"
        private const val PREFERENCES = "party_dj_audio"
        private const val NOTIFICATION_ID = 202
        private const val REQUEST_PAUSE = 203
        private const val REQUEST_RESUME = 204
        private const val TAG = "MusicPlaybackService"
    }
}
