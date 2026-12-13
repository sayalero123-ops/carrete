package com.sayalero.carrete.film

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.sayalero.carrete.data.Edicion
import java.io.File
import java.util.SplittableRandom
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Aplica un retoque ([Edicion]) a una foto revelada. Se usa igual para la vista previa
 * (en pequeño) y para el archivo final (a tamaño completo).
 */
object Retoque {

    /** La foto revelada con su esquina sin fecha (si es de las que la guardan). */
    class Fuente(val foto: Bitmap, val esquina: Bitmap?, val hechaEn: Long, val neutra: Bitmap? = null) {
        /** Fotos de antes de la 1.3: la fecha va pegada y no se puede quitar. */
        val fechaMovible get() = esquina != null
    }

    fun cargar(archivo: File, hechaEn: Long, ladoMax: Int = 0, neutra: File? = null): Fuente? {
        if (!archivo.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo.path, o)
        var muestra = 1
        if (ladoMax > 0) while (max(o.outWidth, o.outHeight) / (muestra * 2) >= ladoMax) muestra *= 2
        val foto = BitmapFactory.decodeFile(
            archivo.path,
            BitmapFactory.Options().apply { inSampleSize = muestra; inMutable = true },
        ) ?: return null
        val esqArchivo = FilmLab.esquinaFecha(archivo)
        val esquina = if (esqArchivo.exists()) BitmapFactory.decodeFile(esqArchivo.path) else null
        val sinEfecto = neutra?.takeIf { it.exists() }?.let { n ->
            BitmapFactory.decodeFile(n.path, BitmapFactory.Options().apply { inSampleSize = muestra })
                ?.let { if (it.width == foto.width && it.height == foto.height) it else Bitmap.createScaledBitmap(it, foto.width, foto.height, true) }
        }
        return Fuente(foto, esquina, hechaEn, sinEfecto)
    }

    /**
     * Devuelve la foto retocada. Con [recortar] = false no recorta (para la pantalla de
     * recorte, que enseña la foto entera); las decoraciones solo se pintan si [decorar].
     */
    fun aplicar(f: Fuente, e: Edicion, recortar: Boolean = true, decorar: Boolean = true): Bitmap {
        // 1. Quitar la fecha impresa (se vuelve a poner al final, ya recortada).
        var b = f.foto.copy(Bitmap.Config.ARGB_8888, true)
        if (f.esquina != null) {
            val z = FilmLab.zonaFecha(f.foto.width, f.foto.height)
            Canvas(b).drawBitmap(f.esquina, null, z, Paint(Paint.FILTER_BITMAP_FLAG))
        }

        // 2. Cuánto efecto de película.
        if (abs(e.efecto) > 0.005f) {
            val w = b.width; val h = b.height
            val px = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            if (f.neutra != null) {
                val np = IntArray(w * h)
                f.neutra.getPixels(np, 0, w, 0, 0, w, h)
                mezclar(px, np, 1f + e.efecto)
            } else {
                graduarAprox(px, 1f + e.efecto)
            }
            b.setPixels(px, 0, w, 0, 0, w, h)
        }

        // 3. Girar.
        if (e.giro % 4 != 0) {
            val girada = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * (e.giro % 4)) }, true)
            b.recycle()
            b = girada
        }

        // 4. Recortar.
        if (recortar && e.recorte != listOf(0f, 0f, 1f, 1f)) {
            val (l, t, r, bo) = e.recorte
            val x = (l * b.width).roundToInt().coerceIn(0, b.width - 2)
            val y = (t * b.height).roundToInt().coerceIn(0, b.height - 2)
            val w = ((r - l) * b.width).roundToInt().coerceIn(2, b.width - x)
            val h = ((bo - t) * b.height).roundToInt().coerceIn(2, b.height - y)
            val recortada = Bitmap.createBitmap(b, x, y, w, h)
            if (recortada !== b) b.recycle()
            b = recortada.copy(Bitmap.Config.ARGB_8888, true).also { if (it !== recortada) recortada.recycle() }
        }

        // 4. Luz, color y grano.
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        ajustar(px, e)
        if (e.grano < -0.01f) suavizar(px, w, h, -e.grano)
        if (e.grano > 0.01f) granear(px, w, h, e.grano, f.hechaEn)
        b.setPixels(px, 0, w, 0, 0, w, h)

        // 5. Fecha y decoraciones.
        if (f.esquina != null && e.fecha) FilmLab.ponerFecha(b, f.hechaEn)
        if (decorar && e.decos.isNotEmpty()) {
            val c = Canvas(b)
            e.decos.forEach { Decoraciones.dibujar(c, it, w.toFloat(), h.toFloat()) }
        }
        return b
    }

    fun guardar(b: Bitmap, destino: File) {
        val tmp = File(destino.parentFile, destino.name + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        tmp.renameTo(destino)
    }

    /** t = 0: sin efecto; 1: como salió; 2: el doble (se extrapola). */
    private fun mezclar(px: IntArray, neutra: IntArray, t: Float) {
        val k = (t * 256).roundToInt()
        for (i in px.indices) {
            val p = px[i]; val q = neutra[i]
            fun m(sh: Int): Int {
                val a = (q shr sh) and 0xFF
                return (a + (((((p shr sh) and 0xFF) - a) * k) shr 8)).coerceIn(0, 255)
            }
            px[i] = (p and 0xFF000000.toInt()) or (m(16) shl 16) or (m(8) shl 8) or m(0)
        }
    }

    /**
     * Fotos de antes de la 1.4 (sin versión neutra): se gradúa lo que más se nota del
     * efecto, la dominante de color (por el gris medio de la foto) y la saturación.
     */
    private fun graduarAprox(px: IntArray, t: Float) {
        var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
        var i = 0
        while (i < px.size) {
            val p = px[i]
            sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF; n++
            i += 7
        }
        if (n == 0) return
        val mr = sr / n.toFloat() + 1f; val mg = sg / n.toFloat() + 1f; val mb = sb / n.toFloat() + 1f
        val y = (mr + mg + mb) / 3f
        val k = 1f - t
        val gr = (y / mr).coerceIn(0.82f, 1.2f).pow(k)
        val gg = (y / mg).coerceIn(0.82f, 1.2f).pow(k)
        val gb = (y / mb).coerceIn(0.82f, 1.2f).pow(k)
        val sat = 1f + (t - 1f) * 0.3f
        for (j in px.indices) {
            val p = px[j]
            var r = ((p shr 16) and 0xFF) * gr
            var g = ((p shr 8) and 0xFF) * gg
            var b = (p and 0xFF) * gb
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            r = l + (r - l) * sat; g = l + (g - l) * sat; b = l + (b - l) * sat
            px[j] = (p and 0xFF000000.toInt()) or (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)
        }
    }

    private fun ajustar(px: IntArray, e: Edicion) {
        if (e.brillo == 0f && e.contraste == 0f && e.calidez == 0f && e.saturacion == 0f && !e.bn) return
        // Curva común: brillo como exposición (sin quemar de golpe) y contraste en S.
        val exp = 2.0.pow(e.brillo * 1.2).toFloat()
        val k = e.contraste * 0.9f
        val tabla = IntArray(256) { i ->
            var v = i / 255f
            v = 1f - (1f - v).pow(exp) // aclara/oscurece suave, respeta blancos y negros
            if (k > 0f) {
                // S suave alrededor del gris medio (sin quemar ni empastar los extremos).
                v += (v * v * (3f - 2f * v) - v) * k
            } else if (k < 0f) {
                v = 0.5f + (v - 0.5f) * (1f + k * 0.6f)
            }
            (v.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        val calR = (e.calidez * 22f).roundToInt()
        val calG = (e.calidez * 5f).roundToInt()
        val calB = (-e.calidez * 24f).roundToInt()
        val sat = if (e.bn) 0f else 1f + e.saturacion * (if (e.saturacion > 0) 0.8f else 1f)
        for (i in px.indices) {
            val p = px[i]
            var r = tabla[(p shr 16) and 0xFF] + calR
            var g = tabla[(p shr 8) and 0xFF] + calG
            var b = tabla[p and 0xFF] + calB
            if (sat != 1f) {
                val y = 0.299f * r + 0.587f * g + 0.114f * b
                r = (y + (r - y) * sat).roundToInt()
                g = (y + (g - y) * sat).roundToInt()
                b = (y + (b - y) * sat).roundToInt()
            }
            px[i] = (p and 0xFF000000.toInt()) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
        }
    }

    /** Menos grano: mezcla con una versión suavizada. */
    private fun suavizar(px: IntArray, w: Int, h: Int, cuanto: Float) {
        val radio = max(1, (min(w, h) / 900f).roundToInt())
        val tmp = IntArray(px.size)
        val suave = IntArray(px.size)
        caja(px, tmp, w, h, radio, horizontal = true)
        caja(tmp, suave, w, h, radio, horizontal = false)
        val a = (cuanto * 0.85f * 256).roundToInt()
        for (i in px.indices) {
            val p = px[i]; val q = suave[i]
            fun m(sh: Int) = ((((p shr sh) and 0xFF) * (256 - a) + ((q shr sh) and 0xFF) * a) shr 8)
            px[i] = (p and 0xFF000000.toInt()) or (m(16) shl 16) or (m(8) shl 8) or m(0)
        }
    }

    private fun caja(s: IntArray, d: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val n = 2 * r + 1
        val largo = if (horizontal) w else h
        val lineas = if (horizontal) h else w
        for (l in 0 until lineas) {
            fun idx(k: Int) = if (horizontal) l * w + k.coerceIn(0, largo - 1) else k.coerceIn(0, largo - 1) * w + l
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) { val p = s[idx(k)]; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF }
            for (k in 0 until largo) {
                d[idx(k)] = (s[idx(k)] and 0xFF000000.toInt()) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                val sale = s[idx(k - r)]; val entra = s[idx(k + r + 1)]
                sr += ((entra shr 16) and 0xFF) - ((sale shr 16) and 0xFF)
                sg += ((entra shr 8) and 0xFF) - ((sale shr 8) and 0xFF)
                sb += (entra and 0xFF) - (sale and 0xFF)
            }
        }
    }

    /** Más grano: ruido de luminancia, más visible en los medios tonos. */
    private fun granear(px: IntArray, w: Int, h: Int, cuanto: Float, semilla: Long) {
        val rnd = SplittableRandom(semilla xor 0x5EED)
        val amp = 22f * cuanto
        // En la vista previa (foto pequeña) el grano se ve más gordo; se compensa un poco.
        val escala = (min(w, h) / 1600f).coerceIn(0.5f, 1f)
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val y = (r + g + b) / 765f
            val peso = 0.45f + 2.2f * y * (1f - y)
            val n = ((rnd.nextFloat() + rnd.nextFloat() - 1f) * amp * peso * escala).roundToInt()
            px[i] = (p and 0xFF000000.toInt()) or ((r + n).coerceIn(0, 255) shl 16) or
                ((g + n).coerceIn(0, 255) shl 8) or (b + n).coerceIn(0, 255)
        }
    }

}
