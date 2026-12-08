package com.simbuild.plyra

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat

/** What the notification shows, and the commands it can send back to the player screen. */
object CastBridge {
    data class State(val title: String, val device: String, val playing: Boolean, val positionMs: Long, val durationMs: Long)

    @Volatile var state: State? = null
    @Volatile var onCommand: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())

    /** Starts the notification on the first call and refreshes it afterwards. */
    fun update(context: Context, next: State) {
        val app = context.applicationContext
        val first = state == null
        state = next
        if (first) ContextCompat.startForegroundService(app, Intent(app, CastService::class.java))
        else CastService.refresh?.invoke()
    }

    fun end(context: Context) {
        if (state == null && onCommand == null) return
        state = null
        onCommand = null
        context.applicationContext.stopService(Intent(context.applicationContext, CastService::class.java))
    }

    internal fun send(command: String) {
        main.post { onCommand?.invoke(command) }
    }
}

/**
 * Keeps Plyra alive while it casts and shows the usual media notification: the cast icon, the title, the device
 * name, pause and stop. It is only running while a cast is active; casting itself is driven by the player screen.
 */
class CastService : Service() {
    private var session: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Casting", NotificationManager.IMPORTANCE_LOW))
        }
        session = MediaSession(this, "Plyra cast").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = CastBridge.send("play")
                override fun onPause() = CastBridge.send("pause")
                override fun onStop() = CastBridge.send("stop")
                override fun onSeekTo(pos: Long) = CastBridge.send("seek:$pos")
            })
            @Suppress("DEPRECATION")
            setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
            isActive = true
        }
        refresh = { render() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> CastBridge.send("toggle")
            ACTION_STOP -> CastBridge.send("stop")
        }
        render()
        if (CastBridge.state == null) stopSelf()
        return START_NOT_STICKY
    }

    private fun render() {
        val st = CastBridge.state
        session?.let { media ->
            if (st != null) {
                media.setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, st.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, "Casting to ${st.device}")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, st.durationMs)
                        .build()
                )
                media.setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                                PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO
                        )
                        .setState(
                            if (st.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                            st.positionMs, if (st.playing) 1f else 0f
                        )
                        .build()
                )
            }
        }
        val notification = build(st)
        // A foreground service must always call startForeground soon after it is started, even when it is about to stop.
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(ID, notification)
    }

    private fun build(st: CastBridge.State?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setAction(ACTION_SHOW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        builder.setSmallIcon(R.drawable.ic_cast)
            .setContentTitle(st?.title ?: "Plyra")
            .setContentText(if (st != null) "Casting to ${st.device}" else "")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        val playing = st?.playing == true
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                if (playing) "Pause" else "Play", action(ACTION_TOGGLE, 1)
            ).build()
        )
        builder.addAction(
            Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stop), "Stop casting", action(ACTION_STOP, 2)).build()
        )
        session?.let { builder.setStyle(Notification.MediaStyle().setMediaSession(it.sessionToken).setShowActionsInCompactView(0, 1)) }
        return builder.build()
    }

    private fun action(name: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, CastService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    override fun onDestroy() {
        refresh = null
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.simbuild.plyra.SHOW_CAST"
        private const val ACTION_TOGGLE = "com.simbuild.plyra.CAST_TOGGLE"
        private const val ACTION_STOP = "com.simbuild.plyra.CAST_STOP"
        private const val CHANNEL = "cast"
        private const val ID = 7
        @Volatile var refresh: (() -> Unit)? = null
    }
}
