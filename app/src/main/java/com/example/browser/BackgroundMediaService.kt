package com.example.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.AABrowseApplication
import com.example.MainActivity
import com.example.R

internal data class MediaNotificationTarget(
    val tab: BrowserTab,
    val isPlaying: Boolean
)

internal fun resolveActiveMediaNotificationTarget(
    tabs: List<BrowserTab>,
    playingMediaTabIds: Set<String>,
    pausedMediaTabId: String?
): MediaNotificationTarget? {
    val playingTab = tabs.firstOrNull { !it.isHome && !it.hasRenderCrash && playingMediaTabIds.contains(it.id) }
    if (playingTab != null) {
        return MediaNotificationTarget(tab = playingTab, isPlaying = true)
    }
    if (!pausedMediaTabId.isNullOrBlank()) {
        val pausedTab = tabs.firstOrNull { !it.isHome && !it.hasRenderCrash && it.id == pausedMediaTabId }
        if (pausedTab != null) {
            return MediaNotificationTarget(tab = pausedTab, isPlaying = false)
        }
    }
    return null
}

internal fun shouldKeepWebViewAliveInBackground(
    tabId: String,
    backgroundPlayEnabled: Boolean,
    activeMediaTabId: String?
): Boolean {
    return backgroundPlayEnabled && !activeMediaTabId.isNullOrBlank() && tabId == activeMediaTabId
}

class BackgroundMediaService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var mediaSession: MediaSession? = null
    private var noisyReceiverRegistered: Boolean = false
    private var isForegroundStarted: Boolean = false

    private var currentTitle: String = "Background media playing"
    private var currentHost: String = "AA browse"
    private var currentIsPlaying: Boolean = true
    private var currentPositionMs: Long = PlaybackState.PLAYBACK_POSITION_UNKNOWN
    private var currentDurationMs: Long = -1L
    private var lastUserControlAtMs: Long = 0L
    private var lastUserControlPlaying: Boolean = false
    private var hasAudioFocus: Boolean = false
    private var pausedByTransientFocusLoss: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                hasAudioFocus = false
                if (currentIsPlaying) {
                    applyUserPause(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (currentIsPlaying) {
                    pausedByTransientFocusLoss = true
                    applyUserPause(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (currentIsPlaying) {
                    sendMediaCommand(CMD_DUCK_START)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                sendMediaCommand(CMD_DUCK_END)
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    applyUserPlay()
                }
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && currentIsPlaying) {
                recordUserControl(playing = false)
                currentIsPlaying = false
                releaseWakeLocks()
                sendMediaCommand(CMD_PAUSE)
                refreshSessionAndNotification()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        initMediaSession()
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (!isForegroundStarted) {
                    runCatching {
                        startForegroundCompat(
                            buildNotification(currentTitle, currentHost, isPlaying = false)
                        )
                    }
                }
                handleStopAll()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                if (currentIsPlaying) {
                    applyUserPause()
                } else {
                    applyUserPlay()
                }
            }
            ACTION_REWIND -> {
                if (currentPositionMs >= 0L) {
                    currentPositionMs = (currentPositionMs - 10_000L).coerceAtLeast(0L)
                }
                sendMediaCommand(CMD_REWIND)
                refreshSessionAndNotification()
            }
            ACTION_FORWARD -> {
                if (currentPositionMs >= 0L) {
                    val next = currentPositionMs + 10_000L
                    currentPositionMs = if (currentDurationMs > 0L) next.coerceAtMost(currentDurationMs) else next
                }
                sendMediaCommand(CMD_FORWARD)
                refreshSessionAndNotification()
            }
            ACTION_UPDATE_PROGRESS -> {
                if (!isForegroundStarted) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val prevPlaying = currentIsPlaying
                if (intent.hasExtra(EXTRA_POSITION_MS)) {
                    currentPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, PlaybackState.PLAYBACK_POSITION_UNKNOWN)
                }
                if (intent.hasExtra(EXTRA_DURATION_MS)) {
                    currentDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, -1L)
                }
                if (intent.hasExtra(EXTRA_IS_PLAYING)) {
                    val incomingPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, currentIsPlaying)
                    val sinceControl = SystemClock.elapsedRealtime() - lastUserControlAtMs
                    if (sinceControl > 1400L || incomingPlaying == lastUserControlPlaying) {
                        currentIsPlaying = incomingPlaying
                    }
                }
                if (currentIsPlaying != prevPlaying) {
                    if (currentIsPlaying) {
                        requestAudioFocus()
                        acquireWakeLocks()
                    } else {
                        releaseWakeLocks()
                    }
                    refreshSessionAndNotification()
                } else {
                    updateMediaSessionState()
                }
            }
            else -> {
                val titleExtra = intent?.getStringExtra(EXTRA_TITLE)?.trim()
                val hostExtra = intent?.getStringExtra(EXTRA_HOST)?.trim()
                if (!titleExtra.isNullOrBlank()) currentTitle = titleExtra
                if (!hostExtra.isNullOrBlank()) currentHost = hostExtra
                if (intent?.hasExtra(EXTRA_IS_PLAYING) == true) {
                    val incomingPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, true)
                    val sinceControl = SystemClock.elapsedRealtime() - lastUserControlAtMs
                    if (sinceControl > 1400L || incomingPlaying == lastUserControlPlaying) {
                        currentIsPlaying = incomingPlaying
                    }
                }
                if (intent?.hasExtra(EXTRA_POSITION_MS) == true) {
                    currentPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, currentPositionMs)
                }
                if (intent?.hasExtra(EXTRA_DURATION_MS) == true) {
                    currentDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, currentDurationMs)
                }
                if (currentIsPlaying) {
                    requestAudioFocus()
                    acquireWakeLocks()
                } else {
                    releaseWakeLocks()
                }
                refreshSessionAndNotification()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        pausedByTransientFocusLoss = false
        abandonAudioFocus()
        releaseWakeLocks()
        stopForegroundCompat()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isForegroundStarted = false
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        pausedByTransientFocusLoss = false
        abandonAudioFocus()
        releaseWakeLocks()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun initMediaSession() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession(this, "AABrowseMediaSession").apply {
            setSessionActivity(openPending)
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    applyUserPlay()
                }

                override fun onPause() {
                    applyUserPause()
                }

                override fun onFastForward() {
                    if (currentPositionMs >= 0L) {
                        val next = currentPositionMs + 10_000L
                        currentPositionMs = if (currentDurationMs > 0L) next.coerceAtMost(currentDurationMs) else next
                    }
                    sendMediaCommand(CMD_FORWARD)
                    refreshSessionAndNotification()
                }

                override fun onRewind() {
                    if (currentPositionMs >= 0L) {
                        currentPositionMs = (currentPositionMs - 10_000L).coerceAtLeast(0L)
                    }
                    sendMediaCommand(CMD_REWIND)
                    refreshSessionAndNotification()
                }

                override fun onSkipToNext() {
                    onFastForward()
                }

                override fun onSkipToPrevious() {
                    onRewind()
                }

                override fun onSeekTo(pos: Long) {
                    val safePos = pos.coerceAtLeast(0L)
                    currentPositionMs = safePos
                    sendMediaCommand(CMD_SEEK, seekPosMs = safePos)
                    refreshSessionAndNotification()
                }

                override fun onStop() {
                    handleStopAll()
                }
            })
            isActive = true
        }
    }

    private fun recordUserControl(playing: Boolean) {
        lastUserControlAtMs = SystemClock.elapsedRealtime()
        lastUserControlPlaying = playing
    }

    private fun applyUserPlay() {
        recordUserControl(playing = true)
        pausedByTransientFocusLoss = false
        currentIsPlaying = true
        requestAudioFocus()
        acquireWakeLocks()
        sendMediaCommand(CMD_PLAY)
        refreshSessionAndNotification()
    }

    private fun applyUserPause(abandonFocus: Boolean = true) {
        recordUserControl(playing = false)
        currentIsPlaying = false
        if (abandonFocus) {
            pausedByTransientFocusLoss = false
            abandonAudioFocus()
        }
        releaseWakeLocks()
        sendMediaCommand(CMD_PAUSE)
        refreshSessionAndNotification()
    }

    private fun handleStopAll() {
        recordUserControl(playing = false)
        pausedByTransientFocusLoss = false
        currentIsPlaying = false
        val handledDirectly = (application as? AABrowseApplication)
            ?.notifyBackgroundPlayStoppedFromNotification() == true
        if (!handledDirectly) {
            sendBroadcast(Intent(ACTION_BG_PLAY_STOPPED).setPackage(packageName))
        }
        abandonAudioFocus()
        releaseWakeLocks()
        runCatching {
            mediaSession?.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .build()
            )
            mediaSession?.isActive = false
        }
        stopForegroundCompat()
        stopSelf()
    }

    private fun sendMediaCommand(command: String, seekPosMs: Long = -1L) {
        val handledDirectly = (application as? AABrowseApplication)
            ?.dispatchBackgroundMediaCommand(command, seekPosMs = seekPosMs) == true
        if (!handledDirectly) {
            val intent = Intent(ACTION_BG_MEDIA_COMMAND).apply {
                setPackage(packageName)
                putExtra(EXTRA_COMMAND, command)
                if (seekPosMs >= 0L) {
                    putExtra(EXTRA_SEEK_POS_MS, seekPosMs)
                }
            }
            sendBroadcast(intent)
        }
    }

    private fun refreshSessionAndNotification() {
        updateMediaSessionState()
        val notification = buildNotification(
            title = currentTitle,
            host = currentHost,
            isPlaying = currentIsPlaying
        )
        startForegroundCompat(notification)
    }

    private fun updateMediaSessionState() {
        val session = mediaSession ?: return
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SEEK_TO

        val stateCode = if (currentIsPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }

        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    stateCode,
                    currentPositionMs,
                    if (currentIsPlaying) 1.0f else 0f
                )
                .build()
        )
        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentHost)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "AA browse")
        if (currentDurationMs > 0L) {
            metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, currentDurationMs)
        }
        session.setMetadata(metaBuilder.build())
        session.isActive = true
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isForegroundStarted = true
    }

    private fun stopForegroundCompat() {
        isForegroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Background Media Player",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "System audio & lock-screen controls for AA browse background playback"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun serviceActionPendingIntent(requestCode: Int, actionName: String): PendingIntent {
        val intent = Intent(this, BackgroundMediaService::class.java).apply {
            action = actionName
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    private fun buildNotification(title: String, host: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rewindPending = serviceActionPendingIntent(102, ACTION_REWIND)
        val playPausePending = serviceActionPendingIntent(103, ACTION_PLAY_PAUSE)
        val forwardPending = serviceActionPendingIntent(104, ACTION_FORWARD)
        val stopPending = serviceActionPendingIntent(101, ACTION_STOP)

        val rewindAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_rewind),
            "Rewind 10s",
            rewindPending
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) R.drawable.ic_bg_media_pause else R.drawable.ic_bg_media_play
            ),
            if (isPlaying) "Pause" else "Play",
            playPausePending
        ).build()

        val forwardAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_forward),
            "Forward 10s",
            forwardPending
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_stop),
            "Stop",
            stopPending
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val statusSuffix = if (isPlaying) "Playing" else "Paused"
        builder.setSmallIcon(R.drawable.ic_bg_play_notification)
            .setContentTitle(title)
            .setContentText("$host • $statusSuffix")
            .setSubText("AA browse")
            .setContentIntent(openPending)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(rewindAction)
            .addAction(playPauseAction)
            .addAction(forwardAction)
            .addAction(stopAction)

        if (!isPlaying) {
            builder.setDeleteIntent(stopPending)
        }

        runCatching {
            val largeBitmap = BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
            if (largeBitmap != null) {
                builder.setLargeIcon(largeBitmap)
            }
        }

        mediaSession?.let { session ->
            builder.style = Notification.MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(0, 1, 2)
        }

        return builder.build()
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val granted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build().also { audioFocusRequest = it }
                am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(false)
        hasAudioFocus = granted
    }

    private fun abandonAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusChangeListener)
            }
        }
        hasAudioFocus = false
    }

    private fun acquireWakeLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AABrowse:BgMediaWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "AABrowse:BgMediaWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseWakeLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
    }

    companion object {
        const val CHANNEL_ID = "aa_bg_media_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START_OR_UPDATE = "com.example.browser.ACTION_BG_PLAY_START"
        const val ACTION_UPDATE_PROGRESS = "com.example.browser.ACTION_BG_PLAY_PROGRESS"
        const val ACTION_PLAY_PAUSE = "com.example.browser.ACTION_BG_PLAY_PAUSE"
        const val ACTION_REWIND = "com.example.browser.ACTION_BG_PLAY_REWIND"
        const val ACTION_FORWARD = "com.example.browser.ACTION_BG_PLAY_FORWARD"
        const val ACTION_STOP = "com.example.browser.ACTION_BG_PLAY_STOP"
        const val ACTION_BG_PLAY_STOPPED = "com.example.browser.ACTION_BG_PLAY_STOPPED"
        const val ACTION_BG_MEDIA_COMMAND = "com.example.browser.ACTION_BG_MEDIA_COMMAND"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_IS_PLAYING = "extra_is_playing"
        const val EXTRA_COMMAND = "extra_command"
        const val EXTRA_SEEK_POS_MS = "extra_seek_pos_ms"
        const val EXTRA_POSITION_MS = "extra_position_ms"
        const val EXTRA_DURATION_MS = "extra_duration_ms"

        const val CMD_PLAY = "play"
        const val CMD_PAUSE = "pause"
        const val CMD_TOGGLE = "toggle"
        const val CMD_REWIND = "rewind"
        const val CMD_FORWARD = "forward"
        const val CMD_SEEK = "seek"
        const val CMD_DUCK_START = "duck_start"
        const val CMD_DUCK_END = "duck_end"

        fun startOrUpdate(
            context: Context,
            title: String,
            host: String,
            isPlaying: Boolean = true
        ) {
            val intent = Intent(context, BackgroundMediaService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_HOST, host)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun updateProgress(
            context: Context,
            isPlaying: Boolean,
            positionMs: Long,
            durationMs: Long
        ) {
            val intent = Intent(context, BackgroundMediaService::class.java).apply {
                action = ACTION_UPDATE_PROGRESS
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_DURATION_MS, durationMs)
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, BackgroundMediaService::class.java))
            }
        }
    }
}
