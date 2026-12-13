package com.sayalero.carrete.lab

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.sayalero.carrete.Config
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Foto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.film.Imprenta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Guarda en la galería lo que se monta para Instagram y abre el menú de compartir. */
object Exportar {
    enum class Formato { POST, HISTORIA }

    private fun fecha(ms: Long) = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-ES"))
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

    /** Una foto en formato post (4:5) o historia (9:16). */
    suspend fun foto(ctx: Context, c: Carrete, f: Foto, formato: Formato) {
        val uri = withContext(Dispatchers.Default) {
            val bmp = Imprenta.cargar(Store.visible(c, f), 1400) ?: return@withContext null
            val montada = when (formato) {
                Formato.POST -> Imprenta.post(bmp, f.hechaEn)
                Formato.HISTORIA -> Imprenta.historia(bmp, c.titulo, fecha(f.hechaEn), f.hechaEn)
            }
            guardar(ctx, montada, "${nombreArchivo(c)}_${formato.name.lowercase()}_${f.hechaEn}")
        } ?: return
        compartir(ctx, listOf(uri))
    }

    /** Todo el carrete como carrusel de posts 4:5. */
    suspend fun carrusel(ctx: Context, c: Carrete) {
        val uris = withContext(Dispatchers.Default) {
            c.fotos.mapNotNull { f ->
                val bmp = Imprenta.cargar(Store.visible(c, f), 1400) ?: return@mapNotNull null
                guardar(ctx, Imprenta.post(bmp, f.hechaEn), "${nombreArchivo(c)}_post_${f.hechaEn}")
            }
        }
        // Instagram admite hasta 20 fotos por carrusel; el resto se queda en la galería.
        if (uris.isNotEmpty()) compartir(ctx, uris.take(20))
    }

    /** Hoja de contactos del carrete. */
    suspend fun hojaContactos(ctx: Context, c: Carrete) {
        val uri = withContext(Dispatchers.Default) {
            val minis = c.fotos.mapNotNull { Imprenta.cargar(Store.visible(c, it), 400) }
            guardar(ctx, Imprenta.hojaContactos(minis, c.titulo, c.tipo.nombre), "${nombreArchivo(c)}_contactos")
        } ?: return
        compartir(ctx, listOf(uri))
    }

    /** Comparte la foto tal cual (la que está en la galería). */
    fun compartirFoto(ctx: Context, f: Foto) {
        val uri = f.uri?.let { Uri.parse(it) } ?: return
        compartir(ctx, listOf(uri))
    }

    private fun nombreArchivo(c: Carrete) =
        c.titulo.lowercase().replace(Regex("[^a-z0-9áéíóúñü]+"), "_").trim('_').ifEmpty { "carrete" }

    private fun guardar(ctx: Context, b: Bitmap, nombre: String): Uri? {
        val resolver = ctx.contentResolver
        val valores = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$nombre.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/${Config.CARPETA_GALERIA}/Instagram")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores) ?: return null
        resolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.JPEG, 94, it) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        b.recycle()
        return uri
    }

    private fun compartir(ctx: Context, uris: List<Uri>) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }.setType("image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(intent, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
