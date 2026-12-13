package com.sayalero.carrete.lab

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sayalero.carrete.R
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.ui.MainActivity

/**
 * Aviso de "ya puedes pasar a recogerlo". No hay nada funcionando en segundo plano:
 * se deja una alarma del sistema a la hora de revelado y Android despierta a la app
 * solo para enseñar la notificación.
 */
object Avisos {
    private const val CANAL = "revelado"

    /** Deja una alarma por cada carrete que se está revelando (reemplaza las anteriores). */
    fun programar(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        Store.carretes.value.filter { it.estado == Estado.REVELANDO }.forEach { c ->
            val pi = PendingIntent.getBroadcast(
                ctx, c.id.hashCode(),
                Intent(ctx, AvisoReceiver::class.java).putExtra("id", c.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Exacta si el móvil lo permite; si no, con un margen de 10 minutos.
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.listoEn, pi)
            } else {
                am.setWindow(AlarmManager.RTC_WAKEUP, c.listoEn, 10 * 60_000L, pi)
            }
        }
    }

    fun permitido(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun avisar(ctx: Context, id: Long) {
        val c = Store.get(id) ?: return
        val listo = (c.estado == Estado.REVELANDO && System.currentTimeMillis() >= c.listoEn - 60_000) ||
            (c.estado == Estado.REVELADO && !c.visto)
        if (!listo || !permitido(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CANAL, "Carretes revelados", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Aviso cuando un carrete está listo para recoger" }
        )
        val abrir = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("${c.titulo} ya está revelado")
            .setContentText("Pasa a recogerlo: te espera en su sobre.")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(c.id.hashCode(), n) }
    }
}

class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx.applicationContext)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Avisos.programar(ctx)
            else -> Avisos.avisar(ctx, intent.getLongExtra("id", -1))
        }
    }
}
