package com.sayalero.carrete.lab

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.sayalero.carrete.Config
import android.net.Uri
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.os.Build
import com.sayalero.carrete.data.Edicion
import com.sayalero.carrete.film.Retoque
import java.io.File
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
    /** Retoques y restauraciones, de uno en uno (comparten archivos). */
    private val retoques = Mutex()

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
     * Si estaba retocada, el retoque se vuelve a aplicar sobre la otra.
     */
    suspend fun restaurar(ctx: Context, ref: RefFoto, limpia: Boolean) = retoques.withLock {
        restaurarYa(ctx, ref, limpia)
    }

    private suspend fun restaurarYa(ctx: Context, ref: RefFoto, limpia: Boolean) = withContext(Dispatchers.IO) {
        val (c, f) = Store.foto(ref) ?: return@withContext
        if (c.estado != Estado.REVELADO || f.limpia == null) return@withContext
        Store.cambiarFoto(ref) { it.copy(restaurada = limpia) }
        if (f.edicion != null) retocarYa(ctx, ref, f.edicion) else aGaleria(ctx, ref)
    }

    /** Guarda un retoque (o lo quita, con null) y actualiza la copia de la galería. */
    suspend fun retocar(ctx: Context, ref: RefFoto, e: Edicion?) = retoques.withLock { retocarYa(ctx, ref, e) }

    private suspend fun retocarYa(ctx: Context, ref: RefFoto, e: Edicion?) = withContext(Dispatchers.IO) {
        val (c, f) = Store.foto(ref) ?: return@withContext
        if (c.estado != Estado.REVELADO) return@withContext
        val anterior = f.editada
        if (e == null || e.vacia) {
            Store.cambiarFoto(ref) { it.copy(edicion = null, editada = null) }
        } else {
            val fuente = Retoque.cargar(Store.revelada(c, f), f.hechaEn, neutra = Store.neutra(c, f)) ?: return@withContext
            val b = Retoque.aplicar(fuente, e)
            val nombre = File(f.archivo).nameWithoutExtension + "_ed" + System.currentTimeMillis() + ".jpg"
            Retoque.guardar(b, File(Store.dir(c), nombre))
            b.recycle()
            Store.cambiarFoto(ref) { it.copy(edicion = e, editada = nombre) }
        }
        if (anterior != null) File(Store.dir(c), anterior).delete()
        aGaleria(ctx, ref)
    }

    /** Sobrescribe la copia de la galería con lo que se ve ahora en la app. */
    private fun aGaleria(ctx: Context, ref: RefFoto) {
        val (c, f) = Store.foto(ref) ?: return
        val uri = f.uri?.let { Uri.parse(it) } ?: return
        runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                Store.visible(c, f).inputStream().use { it.copyTo(out) }
            }
        }
    }

    /**
     * Borra una foto revelada de la app y de la galería. Si la copia de la galería no es
     * de la app (por ejemplo, tras reinstalarla), Android tiene que pedir permiso: entonces
     * no borra nada y devuelve lo que hay que lanzar para preguntarlo; con el permiso dado,
     * se llama a [borrarConPermiso].
     */
    suspend fun borrar(ctx: Context, ref: RefFoto): IntentSender? = withContext(Dispatchers.IO) {
        val (_, f) = Store.foto(ref) ?: return@withContext null
        val uri = f.uri?.let { Uri.parse(it) }
        if (uri != null) {
            try {
                ctx.contentResolver.delete(uri, null, null)
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return@withContext MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri)).intentSender
                }
                if (e is RecoverableSecurityException) return@withContext e.userAction.actionIntent.intentSender
            }
        }
        Store.quitarFoto(ref)
        null
    }

    suspend fun borrarConPermiso(ctx: Context, ref: RefFoto) = withContext(Dispatchers.IO) {
        val (_, f) = Store.foto(ref) ?: return@withContext
        // En Android 11+ la galería ya la ha borrado al aceptar; en el 10 hay que repetirlo.
        f.uri?.let { u -> runCatching { ctx.contentResolver.delete(Uri.parse(u), null, null) } }
        Store.quitarFoto(ref)
    }
}
