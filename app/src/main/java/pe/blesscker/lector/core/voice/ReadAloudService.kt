package pe.blesscker.lector.core.voice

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
import android.media.AudioManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pe.blesscker.lector.MainActivity
import pe.blesscker.lector.R
import pe.blesscker.lector.appContainer

/**
 * Servicio en primer plano (tipo mediaPlayback) para que la lectura siga con la pantalla apagada
 * o con otra app abierta. Toda la lógica está en [ReadAloud]; aquí solo la notificación.
 */
class ReadAloudService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private var foreground = false

    private val noisy = object : BroadcastReceiver() {
        // Se desconectaron los audífonos: pausar para que no suene por el parlante.
        override fun onReceive(context: Context, intent: Intent) { appContainer.readAloud.pause() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ContextCompat.registerReceiver(
            this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val voice = appContainer.readAloud
        // Siempre entra en primer plano primero: Android lo exige poco después de startForegroundService.
        goForeground(build(voice.state.value))
        when (intent?.action) {
            ACTION_TOGGLE -> voice.toggle()
            ACTION_NEXT -> voice.next()
            ACTION_PREV -> voice.previous()
            ACTION_STOP -> voice.stop()
        }
        if (watch == null) {
            watch = scope.launch {
                voice.state
                    .map { Snapshot(it.active, it.playing, it.title, it.utterance?.page, it.finished, it.error) }
                    .distinctUntilChanged()
                    .collect { snap ->
                        if (!snap.active) {
                            shutdown()
                        } else {
                            getSystemService(NotificationManager::class.java)
                                .notify(NOTIFICATION_ID, build(voice.state.value))
                        }
                    }
            }
        }
        return START_NOT_STICKY
    }

    private data class Snapshot(
        val active: Boolean, val playing: Boolean, val title: String, val page: Int?, val finished: Boolean, val error: String?,
    )

    private fun goForeground(notification: Notification) {
        if (foreground) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
            return
        }
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        foreground = true
    }

    private fun shutdown() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisy) }
        scope.cancel()
        super.onDestroy()
    }

    /** Si el usuario quita la app de recientes, se deja de leer. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        appContainer.readAloud.stop()
        super.onTaskRemoved(rootIntent)
    }

    private fun build(s: ReadAloudState): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val status = when {
            s.error != null -> s.error
            s.loading -> "Preparando…"
            s.finished -> "Terminó de leer"
            s.utterance != null -> "Página ${s.utterance.page + 1}" + if (s.playing) "" else " · en pausa"
            else -> "Leyendo en voz alta"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_voice)
            .setContentTitle(s.title.ifBlank { "Leer en voz alta" })
            .setContentText(status)
            .setContentIntent(open)
            .setOngoing(s.playing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_stat_prev, "Anterior", action(ACTION_PREV, 1))
            .addAction(
                if (s.playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play,
                if (s.playing) "Pausar" else "Seguir",
                action(ACTION_TOGGLE, 2),
            )
            .addAction(R.drawable.ic_stat_next, "Siguiente", action(ACTION_NEXT, 3))
            .addAction(R.drawable.ic_stat_stop, "Detener", action(ACTION_STOP, 4))
            .build()
    }

    private fun action(name: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, ReadAloudService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Leer en voz alta", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Controles mientras se lee un documento en voz alta"
                    setShowBadge(false)
                },
            )
        }
    }

    companion object {
        private const val CHANNEL = "voz"
        private const val NOTIFICATION_ID = 7
        const val ACTION_TOGGLE = "pe.blesscker.lector.voz.TOGGLE"
        const val ACTION_NEXT = "pe.blesscker.lector.voz.NEXT"
        const val ACTION_PREV = "pe.blesscker.lector.voz.PREV"
        const val ACTION_STOP = "pe.blesscker.lector.voz.STOP"
    }
}
