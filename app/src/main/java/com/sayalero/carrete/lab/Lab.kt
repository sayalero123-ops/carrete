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
import com.sayalero.carrete.film.Quimicos
import com.sayalero.carrete.data.Revelado
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    /** Carrete que está pasando por los químicos ahora mismo y por qué foto va. */
    private val _enCubeta = MutableStateFlow<Pair<Long, Int>?>(null)
    val enCubeta: StateFlow<Pair<Long, Int>?> = _enCubeta

    /** Copia las fotos a la galería y marca el carrete como revelado. */
    private suspend fun revelar(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
        val c = Store.get(id) ?: return@withContext
        if (c.estado != Estado.REVELANDO) return@withContext
        // El exprés y el revelado con mimo se notan en las fotos (el normal no toca nada).
        if (c.revelado != Revelado.NORMAL) {
            c.fotos.forEachIndexed { i, f ->
                _enCubeta.value = c.id to i
                runCatching {
                    Quimicos.tratar(Store.archivo(c, f), c.revelado, f.hechaEn)
                    Store.limpia(c, f)?.let { Quimicos.tratar(it, c.revelado, f.hechaEn) }
                }
            }
            _enCubeta.value = null
        }
        val uris = mutableMapOf<String, String>()
        c.fotos.forEachIndexed { i, f ->
            nuevaEnGaleria(ctx, c, f, i)?.let { uris[f.archivo] = it.toString() }
        }
        Store.marcarRevelado(id, uris)
    }

    /** Mete la foto (tal y como se ve) en la galería, en la carpeta de su carrete. */
    private fun nuevaEnGaleria(ctx: Context, c: com.sayalero.carrete.data.Carrete, f: com.sayalero.carrete.data.Foto, i: Int): Uri? {
        val resolver = ctx.contentResolver
        run {
            val origen = Store.visible(c, f)
            if (!origen.exists()) return null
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
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores) ?: return null
            resolver.openOutputStream(uri)?.use { out -> origen.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        }
    }

    /**
     * Tras recuperar una copia de seguridad: las fotos cuya copia de la galería ya no
     * existe (otro móvil, la borraste...) se vuelven a meter en la galería.
     */
    suspend fun reenlazarGaleria(ctx: Context) = withContext(Dispatchers.IO) {
        Store.carretes.value.filter { it.estado == Estado.REVELADO }.forEach { c ->
            c.fotos.forEachIndexed { i, f ->
                val existe = f.uri?.let { u ->
                    runCatching {
                        ctx.contentResolver.query(Uri.parse(u), arrayOf(MediaStore.Images.Media._ID), null, null, null)
                            ?.use { it.count > 0 }
                    }.getOrNull()
                } ?: false
                if (!existe) {
                    val nueva = nuevaEnGaleria(ctx, c, f, i)
                    Store.cambiarFoto(RefFoto(c.id, f.archivo)) { it.copy(uri = nueva?.toString()) }
                }
            }
        }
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

    /**
     * Borra varias fotos. Las que Android deja borrar se van ya; si alguna necesita
     * permiso, devuelve lo que hay que lanzar y la lista de las que faltan.
     */
    suspend fun borrarVarias(ctx: Context, refs: List<RefFoto>): Pair<IntentSender, List<RefFoto>>? =
        withContext(Dispatchers.IO) {
            val faltan = mutableListOf<Pair<RefFoto, Uri>>()
            var recuperable: RecoverableSecurityException? = null
            for (ref in refs) {
                val (_, f) = Store.foto(ref) ?: continue
                val uri = f.uri?.let { Uri.parse(it) }
                if (uri != null) {
                    try {
                        ctx.contentResolver.delete(uri, null, null)
                    } catch (e: SecurityException) {
                        faltan += ref to uri
                        if (e is RecoverableSecurityException && recuperable == null) recuperable = e
                        continue
                    }
                }
                Store.quitarFoto(ref)
            }
            if (faltan.isEmpty()) return@withContext null
            val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                MediaStore.createDeleteRequest(ctx.contentResolver, faltan.map { it.second }).intentSender
            } else {
                // Android 10 solo deja pedirlo de una en una.
                recuperable?.userAction?.actionIntent?.intentSender ?: return@withContext null
            }
            sender to faltan.map { it.first }
        }

    suspend fun borrarConPermiso(ctx: Context, ref: RefFoto) = withContext(Dispatchers.IO) {
        val (_, f) = Store.foto(ref) ?: return@withContext
        // En Android 11+ la galería ya la ha borrado al aceptar; en el 10 hay que repetirlo.
        f.uri?.let { u -> runCatching { ctx.contentResolver.delete(Uri.parse(u), null, null) } }
        Store.quitarFoto(ref)
    }
}
