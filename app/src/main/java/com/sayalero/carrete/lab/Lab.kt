package com.sayalero.carrete.lab

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.sayalero.carrete.Config
import android.net.Uri
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * El laboratorio. No hay nada en segundo plano: cada carrete guarda la hora a la que
 * estará revelado (listoEn) y, cada vez que abres la app, se compara con la hora actual.
 * Si ya ha pasado, se revela en ese momento.
 */
object Lab {
    private val mutex = Mutex()

    /** Revela los carretes cuya hora de revelado ya ha pasado. Devuelve cuántos. */
    suspend fun comprobar(ctx: Context): Int = mutex.withLock {
        val ahora = System.currentTimeMillis()
        val listos = Store.carretes.value.filter { it.estado == Estado.REVELANDO && ahora >= it.listoEn }
        listos.forEach { revelar(ctx, it.id) }
        listos.size
    }

    /** Menú secreto: pone la hora de revelado a "ya" y comprueba. */
    suspend fun revelarTodoYa(ctx: Context): Int {
        Store.carretes.value.filter { it.estado == Estado.REVELANDO }.forEach { Store.adelantar(it.id) }
        return comprobar(ctx)
    }

    /** Copia las fotos a la galería y marca el carrete como revelado. */
    private suspend fun revelar(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
        val c = Store.get(id) ?: return@withContext
        if (c.estado != Estado.REVELANDO) return@withContext
        val resolver = ctx.contentResolver
        val uris = mutableMapOf<String, String>()
        c.fotos.forEachIndexed { i, f ->
            val origen = Store.visible(c, f)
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
            uris[f.archivo] = uri.toString()
        }
        Store.marcarRevelado(id, uris)
    }

    /**
     * Cambia una foto revelada entre la original y la copia limpia (sin defectos del
     * carrete), en la app y en la galería. Solo para fotos reveladas que tienen copia limpia.
     */
    suspend fun restaurar(ctx: Context, ref: RefFoto, limpia: Boolean) = withContext(Dispatchers.IO) {
        val (c, f) = Store.foto(ref) ?: return@withContext
        if (c.estado != Estado.REVELADO || f.limpia == null) return@withContext
        Store.cambiarFoto(ref) { it.copy(restaurada = limpia) }
        val (c2, f2) = Store.foto(ref) ?: return@withContext
        val uri = f2.uri?.let { Uri.parse(it) } ?: return@withContext
        runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                Store.visible(c2, f2).inputStream().use { it.copyTo(out) }
            }
        }
    }
}
