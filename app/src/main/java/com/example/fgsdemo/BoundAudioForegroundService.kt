package com.example.fgsdemo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.random.Random

/**
 * Другий крок: той самий foreground-плеєр, але з **bound**-інтерфейсом для Activity
 * (API замість лише Intent) + додаткова логіка (рандомна перемотка).
 *
 * Базовий варіант без binding — [AudioForegroundService].
 */
class BoundAudioForegroundService : Service() {

    private var player: ExoPlayer? = null
    private var stickyStarted = false

    private val localBinder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): BoundAudioForegroundService = this@BoundAudioForegroundService
    }

    override fun onBind(intent: Intent?): IBinder = localBinder

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopPlaybackAndService()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    /** Викликати з Activity після [bindService]: старт потоку + foreground. */
    fun playStream(url: String) {
        val u = url.trim()
        if (u.isEmpty()) return
        ensureStickyStarted()
        startPlayback(u)
    }

    /** Зупинка з екрана (аналог кнопки в нотифікації). */
    fun stopPlaybackFromClient() {
        stopPlaybackAndService()
    }

    /** Працює, коли вже відома тривалість треку (після prepare / буферизації). */
    fun seekRandom() {
        val p = player ?: return
        val d = p.duration
        if (d == C.TIME_UNSET || d <= 0L) return
        p.seekTo(Random.nextLong(0L, d))
    }

    private fun ensureStickyStarted() {
        if (stickyStarted) return
        startService(Intent(this, BoundAudioForegroundService::class.java))
        stickyStarted = true
    }

    private fun startPlayback(url: String) {
        val p = player ?: ExoPlayer.Builder(this).build().also {
            it.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        stopPlaybackAndService()
                    }
                }
            })
            player = it
        }
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.play()

        val notification = buildNotification(url)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(streamUrl: String): Notification {
        val stopIntent = Intent(this, BoundAudioForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val preview = if (streamUrl.length > 72) streamUrl.take(72) + "…" else streamUrl

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title_bound))
            .setContentText(preview)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.action_stop),
                stopPending
            )
            .build()
    }

    private fun stopPlaybackAndService() {
        stickyStarted = false
        player?.run {
            stop()
            release()
        }
        player = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_bound),
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(ch)
    }

    companion object {
        const val ACTION_STOP = "bound_stop"

        private const val CHANNEL_ID = "playback_bound"
        private const val NOTIFICATION_ID = 43

        /** Якщо Activity не з’єднана (рідко), зупинка тим самим шляхом, що й з нотифікації. */
        fun requestStop(context: Context) {
            context.startService(
                Intent(context, BoundAudioForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
            )
        }
    }
}
