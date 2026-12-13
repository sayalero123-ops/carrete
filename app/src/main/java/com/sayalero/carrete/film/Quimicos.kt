package com.sayalero.carrete.film

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.sayalero.carrete.data.Revelado
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lo que le hace el laboratorio a las fotos según la prisa: el exprés deja más grano,
 * negros lavados, un tono algo verdoso y a veces un churrete de secado; con mimo salen
 * más finas y con mejor color. El revelado normal no toca nada.
 *
 * Todo el azar depende de la posición en la foto (no del orden), para que la esquina
 * guardada sin fecha reciba exactamente lo mismo que esa zona de la foto.
 */
object Quimicos {

    /** Trata la foto (JPEG) y su esquina sin fecha, si la tiene. */
    fun tratar(foto: File, r: Revelado, semilla: Long) {
        if (r == Revelado.NORMAL || !foto.exists()) return
        val b = BitmapFactory.decodeFile(foto.path, BitmapFactory.Options().apply { inMutable = true }) ?: return
        val w = b.width
        val h = b.height
        aplicar(b, 0, 0, w, h, r, semilla)
        val tmp = File(foto.parentFile, foto.name + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        tmp.renameTo(foto)
        b.recycle()

        val esq = FilmLab.esquinaFecha(foto)
        if (esq.exists()) {
            val e = BitmapFactory.decodeFile(esq.path, BitmapFactory.Options().apply { inMutable = true }) ?: return
            val z = FilmLab.zonaFecha(w, h)
            aplicar(e, z.left, z.top, w, h, r, semilla)
            esq.outputStream().use { e.compress(Bitmap.CompressFormat.PNG, 100, it) }
            e.recycle()
        }
    }

    private fun aplicar(b: Bitmap, ox: Int, oy: Int, fw: Int, fh: Int, r: Revelado, semilla: Long) {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        if (r == Revelado.MIMO) suavizar(px, w, h, 0.45f)

        // Churrete de secado (solo en exprés, en la mitad de las fotos).
        val hayChurrete = r == Revelado.EXPRES && azar(semilla, 1) < 0.5f
        val churreteX = fw * (0.15f + 0.7f * azar(semilla, 2))
        val churreteAncho = fw * (0.03f + 0.05f * azar(semilla, 3))
        val fase = azar(semilla, 4) * 2 * PI.toFloat()

        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val p = px[i]
            var rr = ((p shr 16) and 0xFF).toFloat()
            var g = ((p shr 8) and 0xFF).toFloat()
            var bl = (p and 0xFF).toFloat()
            val gx = x + ox
            val gy = y + oy
            if (r == Revelado.EXPRES) {
                // Químicos cansados: negros lavados, menos contraste, algo verdoso.
                rr = 14f + rr * 0.92f - 3f
                g = 14f + g * 0.92f + 4f
                bl = 14f + bl * 0.92f + 2f
                val l = (rr + g + bl) / 765f
                val n = ruido(gx, gy, semilla) * 11f * (0.6f + 1.6f * l * (1f - l))
                rr += n; g += n; bl += n * 1.1f
                if (hayChurrete) {
                    val d = (gx - churreteX) / churreteAncho
                    val a = exp(-d * d) * (0.55f + 0.45f * sin(gy / fh.toFloat() * 2 * PI.toFloat() * 1.3f + fase))
                    rr *= 1f - 0.07f * a; g *= 1f - 0.02f * a; bl *= 1f - 0.13f * a
                }
            } else {
                // Con mimo: algo más de color y de contraste.
                val l = 0.299f * rr + 0.587f * g + 0.114f * bl
                rr = l + (rr - l) * 1.07f; g = l + (g - l) * 1.07f; bl = l + (bl - l) * 1.07f
                rr = curvaS(rr); g = curvaS(g); bl = curvaS(bl)
            }
            px[i] = (p and 0xFF000000.toInt()) or (rr.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or bl.roundToInt().coerceIn(0, 255)
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun curvaS(v: Float): Float {
        val x = (v / 255f).coerceIn(0f, 1f)
        return (x + (x * x * (3 - 2 * x) - x) * 0.07f) * 255f
    }

    /** Menos grano: mezcla con la media de los vecinos. */
    private fun suavizar(px: IntArray, w: Int, h: Int, cuanto: Float) {
        val src = px.copyOf()
        val a = (cuanto * 256).roundToInt()
        for (y in 0 until h) for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (dy in -1..1) for (dx in -1..1) {
                val q = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                sr += (q shr 16) and 0xFF; sg += (q shr 8) and 0xFF; sb += q and 0xFF
            }
            val p = src[y * w + x]
            fun m(v: Int, s: Int) = (v * (256 - a) + (s / 9) * a) shr 8
            px[y * w + x] = (p and 0xFF000000.toInt()) or (m((p shr 16) and 0xFF, sr) shl 16) or
                (m((p shr 8) and 0xFF, sg) shl 8) or m(p and 0xFF, sb)
        }
    }

    private fun mezcla(a: Long): Long {
        var z = a + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** 0..1 que depende solo de la semilla y de [k]. */
    private fun azar(semilla: Long, k: Int) = ((mezcla(semilla * 31 + k) ushr 40).toFloat() / (1 shl 24))

    /** -1..1 (triangular) que depende solo de la posición. */
    private fun ruido(x: Int, y: Int, semilla: Long): Float {
        val z = mezcla(semilla xor (x.toLong() shl 32) xor y.toLong())
        val a = ((z ushr 40) and 0xFFFFFF).toFloat() / 0xFFFFFF
        val b = ((z ushr 8) and 0xFFFFFF).toFloat() / 0xFFFFFF
        return a + b - 1f
    }
}
