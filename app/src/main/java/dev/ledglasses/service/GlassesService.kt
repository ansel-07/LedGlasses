package dev.ledglasses.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.ledglasses.MainActivity
import dev.ledglasses.R
import dev.ledglasses.ble.LinkState
import dev.ledglasses.graph
import dev.ledglasses.player.NowShowing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano: mantiene vivo el proceso (y la conexión BLE) con la pantalla apagada
 * y muestra la notificación con los controles, visible también en la pantalla de bloqueo.
 */
class GlassesService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Solo lo que se ve en la notificación (sin el fotograma, para no redibujarla en cada uno). */
    private data class Info(val link: LinkState, val title: String, val position: Int, val total: Int, val auto: Boolean, val seconds: Int)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val g = graph
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, build(Info(g.linkState.value, "", -1, 0, false, 30)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (e: Exception) {
            // Sin permiso de Bluetooth Android no deja usar el tipo connectedDevice.
            Log.e(TAG, "No se pudo pasar a primer plano", e)
            stopSelf()
            return
        }
        g.resume()
        scope.launch {
            combine(g.linkState, g.player.now) { link, now -> info(link, now) }
                .distinctUntilChanged()
                .collect { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(it)) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val player = graph.player
        when (intent?.action) {
            ACTION_NEXT -> player.next()
            ACTION_PREVIOUS -> player.previous()
            ACTION_TOGGLE -> player.toggleAutoCycle()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun info(link: LinkState, now: NowShowing) =
        Info(link, now.title, now.position, now.total, now.autoCycle, now.cycleSeconds)

    private fun build(info: Info): Notification {
        val status = when (val l = info.link) {
            is LinkState.Connected -> l.name
            LinkState.Connecting -> "Conectando…"
            LinkState.Waiting -> "Esperando a las gafas…"
            LinkState.Idle -> "Sin gafas"
        }
        val position = if (info.position >= 0) "${info.position + 1}/${info.total} · " else ""
        val title = if (info.title.isBlank()) status else "$position${info.title}"
        val subtitle = if (info.auto) "$status · cambia cada ${formatSeconds(info.seconds)}" else "$status · ciclo en pausa"

        val views = RemoteViews(packageName, R.layout.notification_controls).apply {
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.subtitle, subtitle)
            setImageViewResource(R.id.toggle, if (info.auto) R.drawable.ic_pause else R.drawable.ic_play)
            setContentDescription(R.id.toggle, if (info.auto) "Pausar ciclo" else "Reanudar ciclo")
            setOnClickPendingIntent(R.id.previous, action(ACTION_PREVIOUS, 1))
            setOnClickPendingIntent(R.id.toggle, action(ACTION_TOGGLE, 2))
            setOnClickPendingIntent(R.id.next, action(ACTION_NEXT, 3))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_glasses)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // contenido completo en la pantalla de bloqueo
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun action(name: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, GlassesService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        // Importancia DEFAULT (no LOW): muchas capas (HyperOS incluida) ocultan las silenciosas en la
        // pantalla de bloqueo. El sonido se quita en el canal y en la propia notificación.
        val channel = NotificationChannel(CHANNEL_ID, "Controles de las gafas", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Notificación permanente con los botones de ciclado"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "GlassesService"
        private const val CHANNEL_ID = "controls"
        private const val NOTIFICATION_ID = 1
        const val ACTION_NEXT = "dev.ledglasses.NEXT"
        const val ACTION_PREVIOUS = "dev.ledglasses.PREVIOUS"
        const val ACTION_TOGGLE = "dev.ledglasses.TOGGLE"

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, GlassesService::class.java))

        fun stop(context: Context) {
            context.stopService(Intent(context, GlassesService::class.java))
        }

        fun formatSeconds(s: Int) = if (s < 60) "$s s" else if (s % 60 == 0) "${s / 60} min" else "${s / 60} min ${s % 60} s"
    }
}
