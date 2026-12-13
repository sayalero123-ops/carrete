package com.sayalero.carrete.work

import android.Manifest
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sayalero.carrete.Config
import com.sayalero.carrete.R
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** El laboratorio: programa el revelado de cada carrete y lo revela cuando toca. */
object Lab {
    const val CANAL = "revelado"
    const val EXTRA_ABRIR_LAB = "abrir_lab"

    fun programar(ctx: Context, c: Carrete, politica: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val espera = (c.listoEn - System.currentTimeMillis()).coerceAtLeast(0)
        val req = OneTimeWorkRequestBuilder<RevelarWorker>()
            .setInitialDelay(espera, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to c.id))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("revelar-${c.id}", politica, req)
    }

    fun reprogramarPendientes(ctx: Context) {
        Store.carretes.value.filter { it.estado == Estado.REVELANDO }.forEach { programar(ctx, it) }
    }

    /** Copia las fotos a la galería, marca el carrete como revelado y avisa. */
    suspend fun revelar(ctx: Context, id: Long) = mutex.withLock { revelarSinBloqueo(ctx, id) }

    /** Revela ya los carretes cuya hora ha pasado (al abrir la app, por si WorkManager se retrasa). */
    suspend fun revelarAtrasados(ctx: Context) {
        val ahora = System.currentTimeMillis()
        Store.carretes.value.filter { it.estado == Estado.REVELANDO && it.listoEn <= ahora }
            .forEach { revelar(ctx, it.id) }
    }

    private val mutex = Mutex()

    private suspend fun revelarSinBloqueo(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
        val c = Store.get(id) ?: return@withContext
        if (c.estado != Estado.REVELANDO) return@withContext
        val resolver = ctx.contentResolver
        c.fotos.forEachIndexed { i, f ->
            val origen = Store.archivo(c, f)
            if (!origen.exists()) return@forEachIndexed
            val valores = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "carrete${c.numero}_${"%02d".format(i + 1)}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, f.hechaEn)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/${Config.CARPETA_GALERIA}/Carrete ${c.numero}"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores)
                ?: return@forEachIndexed
            resolver.openOutputStream(uri)?.use { out -> origen.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }
        Store.marcarRevelado(id)
        avisar(ctx, c)
    }

    private fun avisar(ctx: Context, c: Carrete) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val abrir = PendingIntent.getActivity(
            ctx, c.id.toInt(),
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_ABRIR_LAB, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("¡Tus fotos están reveladas!")
            .setContentText("El carrete nº ${c.numero} ya está listo: ${c.fotos.size} fotos.")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(c.id.toInt(), n)
    }
}

class RevelarWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        val id = inputData.getLong("id", -1)
        val c = Store.get(id) ?: return Result.success()
        if (c.estado != Estado.REVELANDO) return Result.success()
        if (System.currentTimeMillis() < c.listoEn - 60_000) {
            // Aún no toca (p. ej. se cambió la hora): vuelve a esperar.
            Lab.programar(applicationContext, c, ExistingWorkPolicy.APPEND_OR_REPLACE)
            return Result.success()
        }
        return runCatching { Lab.revelar(applicationContext, id) }
            .fold({ Result.success() }, { Result.retry() })
    }
}
