package com.sayalero.carrete.lab

import android.content.Context
import android.net.Uri
import com.sayalero.carrete.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Copia de seguridad en un .zip: los carretes (con notas, retoques, copias limpias,
 * favoritas y lugares) y los ajustes. Sirve para cambiar de móvil o reinstalar.
 */
object Copia {
    private const val VERSION = 1

    /** Identifica este móvil (cambia en otro móvil o tras restablecerlo de fábrica). */
    @android.annotation.SuppressLint("HardwareIds")
    private fun idMovil(ctx: Context): String =
        android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty()

    /** Escribe la copia en [destino] (un archivo elegido por el usuario). Devuelve cuántas fotos lleva. */
    suspend fun guardar(ctx: Context, destino: Uri): Int = withContext(Dispatchers.IO) {
        val base = ctx.filesDir
        val carpeta = Store.dirCarretes
        var fotos = 0
        ctx.contentResolver.openOutputStream(destino, "w")?.use { out ->
            ZipOutputStream(out.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("carretes.json"))
                Store.rutaJson().inputStream().use { it.copyTo(zip) }
                zip.closeEntry()

                val prefs = JSONObject().put("version", VERSION).put("_movil", idMovil(ctx))
                Store.preferencias().all.forEach { (k, v) -> if (v != null) prefs.put(k, v) }
                zip.putNextEntry(ZipEntry("ajustes.json"))
                zip.write(prefs.toString().toByteArray())
                zip.closeEntry()

                carpeta.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                    zip.putNextEntry(ZipEntry(f.relativeTo(base).invariantSeparatorsPath))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    if (Regex("\\d+_\\d+\\.jpg").matches(f.name)) fotos++
                }
            }
        } ?: error("No se pudo escribir la copia")
        fotos
    }

    /**
     * Recupera una copia: sustituye todo lo que hay en la app. Antes de tocar nada
     * comprueba que la copia está entera y es de Carrete. Devuelve cuántos carretes trae.
     */
    suspend fun recuperar(ctx: Context, origen: Uri): Int = withContext(Dispatchers.IO) {
        val base = ctx.filesDir
        val temporal = File(base, "recuperando").apply { deleteRecursively(); mkdirs() }
        try {
            var hayJson = false
            ctx.contentResolver.openInputStream(origen)?.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val nombre = e.name
                        // Nada fuera de la carpeta (ni rutas raras dentro del zip).
                        if (nombre.contains("..") || nombre.startsWith("/") ||
                            !(nombre == "carretes.json" || nombre == "ajustes.json" || nombre.startsWith("carretes/"))
                        ) continue
                        val destino = File(temporal, nombre)
                        if (!destino.canonicalPath.startsWith(temporal.canonicalPath + File.separator)) continue
                        if (e.isDirectory) { destino.mkdirs(); continue }
                        destino.parentFile?.mkdirs()
                        destino.outputStream().use { zip.copyTo(it) }
                        if (nombre == "carretes.json") hayJson = true
                    }
                }
            } ?: error("No se pudo abrir el archivo")
            if (!hayJson) error("Esto no es una copia de Carrete")
            val carretes = JSONArray(File(temporal, "carretes.json").readText()) // que se pueda leer
            // Todo bien: ahora sí, se cambia lo de la app por lo de la copia.
            Store.dirCarretes.deleteRecursively()
            File(temporal, "carretes").let { if (it.exists()) it.renameTo(Store.dirCarretes) else Store.dirCarretes.mkdirs() }
            File(temporal, "carretes.json").copyTo(Store.rutaJson(), overwrite = true)
            var mismoMovil = false
            File(temporal, "ajustes.json").takeIf { it.exists() }?.let { a ->
                val o = JSONObject(a.readText())
                mismoMovil = o.optString("_movil") == idMovil(ctx)
                val ed = Store.preferencias().edit().clear()
                o.keys().forEach { k ->
                    if (k == "version" || k.startsWith("_")) return@forEach
                    when (val v = o.get(k)) {
                        is Boolean -> ed.putBoolean(k, v)
                        is Int -> ed.putInt(k, v)
                        is Long -> ed.putLong(k, v)
                        is String -> ed.putString(k, v)
                        is Double -> ed.putFloat(k, v.toFloat())
                    }
                }
                ed.apply()
            }
            Store.recargar()
            // En otro móvil, las fotos se vuelven a guardar en la galería. En el mismo (por
            // ejemplo, tras reinstalar) siguen ahí, aunque la app ya no pueda verlas:
            // volver a guardarlas las duplicaría.
            if (!mismoMovil) Lab.reenlazarGaleria(ctx)
            Avisos.programar(ctx)
            carretes.length()
        } finally {
            temporal.deleteRecursively()
        }
    }
}
