package com.sayalero.carrete.film

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.SplittableRandom
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * El "laboratorio": convierte la foto del sensor en una foto de cámara desechable.
 * Recorte 3:2, poca nitidez, colores cálidos de carrete barato, viñeta, grano,
 * a veces una fuga de luz, y la fecha naranja de siete segmentos en la esquina.
 */
object FilmLab {
    private const val LADO_LARGO = 1800

    fun procesar(original: Bitmap, rotacion: Int, hechaEn: Long, flash: Boolean, destino: File) {
        val rnd = SplittableRandom(hechaEn)
        var bmp = girarYRecortar(original, rotacion)
        bmp = ablandar(bmp)
        colorear(bmp, flash, rnd)
        ponerFecha(bmp, hechaEn)
        destino.parentFile?.mkdirs()
        val tmp = File(destino.parentFile, destino.name + ".tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        tmp.renameTo(destino)
        bmp.recycle()
    }

    private fun girarYRecortar(src: Bitmap, rot: Int): Bitmap {
        // Tamaño del recorte 3:2 en coordenadas del bitmap sin girar.
        val (w, h) = src.width to src.height
        val ratio = 1.5f
        val largoEsAncho = w >= h
        var cw: Int
        var ch: Int
        if (largoEsAncho) {
            cw = w; ch = (w / ratio).toInt()
            if (ch > h) { ch = h; cw = (h * ratio).toInt() }
        } else {
            ch = h; cw = (h / ratio).toInt()
            if (cw > w) { cw = w; ch = (w * ratio).toInt() }
        }
        val escala = LADO_LARGO.toFloat() / max(cw, ch)
        val m = Matrix().apply {
            postScale(escala, escala)
            postRotate(rot.toFloat())
        }
        val out = Bitmap.createBitmap(src, (w - cw) / 2, (h - ch) / 2, cw, ch, m, true)
        if (out != src) src.recycle()
        return out.copy(Bitmap.Config.ARGB_8888, true).also { if (it != out) out.recycle() }
    }

    /** Las lentes de plástico no son nítidas: baja y sube de resolución. */
    private fun ablandar(b: Bitmap): Bitmap {
        val peq = Bitmap.createScaledBitmap(b, (b.width * 0.55f).toInt(), (b.height * 0.55f).toInt(), true)
        val out = Bitmap.createScaledBitmap(peq, b.width, b.height, true)
        peq.recycle(); b.recycle()
        return if (out.isMutable) out else out.copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun curva(lift: Float, gain: Float, gamma: Float, contraste: Float) = IntArray(256) { i ->
        var x = i / 255f
        // Curva en S suave (contraste de película).
        val s = x * x * (3 - 2 * x)
        x += (s - x) * contraste
        (lift + (gain - lift) * x.pow(gamma)).toInt().coerceIn(0, 255)
    }

    private val curvaR = curva(16f, 255f, 0.90f, 0.35f)
    private val curvaG = curva(12f, 246f, 0.97f, 0.35f)
    private val curvaB = curva(24f, 218f, 1.08f, 0.30f)

    private fun colorear(b: Bitmap, flash: Boolean, rnd: SplittableRandom) {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)

        val cx = w / 2f
        val cy = h / 2f
        val radio = sqrt(cx * cx + cy * cy)
        val fuerzaViñeta = if (flash) 0.70f else 0.45f
        val brillo = if (flash) 1.10f else 1.0f
        val grano = 13f

        // Fuga de luz: un 35 % de las fotos, desde un borde, naranja rojizo.
        val fuga = rnd.nextInt(100) < 35
        val fugaBorde = rnd.nextInt(4)
        val fugaPos = 0.2f + rnd.nextFloat() * 0.6f
        val fugaAncho = (if (fugaBorde < 2) w else h) * (0.18f + rnd.nextFloat() * 0.25f)
        val fugaFuerza = 0.55f + rnd.nextFloat() * 0.4f

        for (y in 0 until h) {
            val dy = (y - cy) / radio
            for (x in 0 until w) {
                val i = y * w + x
                val c = px[i]
                var r = curvaR[(c shr 16) and 0xFF].toFloat()
                var g = curvaG[(c shr 8) and 0xFF].toFloat()
                var bl = curvaB[c and 0xFF].toFloat()

                // Saturación un poco más alta.
                val l = 0.3f * r + 0.59f * g + 0.11f * bl
                r = l + (r - l) * 1.18f
                g = l + (g - l) * 1.12f
                bl = l + (bl - l) * 1.05f

                // Viñeta.
                val dx = (x - cx) / radio
                val d2 = dx * dx + dy * dy
                val v = (1f - fuerzaViñeta * d2 * d2 * 1.6f).coerceAtLeast(0.15f) * brillo
                r *= v; g *= v; bl *= v

                // Fuga de luz (mezcla en modo "trama").
                if (fuga) {
                    val dist = when (fugaBorde) {
                        0 -> x.toFloat()
                        1 -> (w - x).toFloat()
                        2 -> y.toFloat()
                        else -> (h - y).toFloat()
                    }
                    val lado = when (fugaBorde) {
                        0, 1 -> y / h.toFloat()
                        else -> x / w.toFloat()
                    }
                    val k = (1f - dist / fugaAncho).coerceAtLeast(0f)
                    if (k > 0f) {
                        val forma = 1f - min(1f, ((lado - fugaPos) * 2.2f).let { it * it })
                        val a = k * k * forma.coerceAtLeast(0f) * fugaFuerza
                        r = 255f - (255f - r) * (1f - a * 1.0f)
                        g = 255f - (255f - g) * (1f - a * 0.45f)
                        bl = 255f - (255f - bl) * (1f - a * 0.10f)
                    }
                }

                // Grano (casi monocromo, más visible en sombras y medios tonos).
                val n = ((rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat()) - 1.5f) * grano
                val pesoSombras = 1.2f - l / 255f * 0.6f
                r += n * pesoSombras
                g += n * pesoSombras
                bl += n * pesoSombras * 1.1f

                px[i] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    bl.toInt().coerceIn(0, 255)
            }
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    // ---------- Fecha naranja de siete segmentos ----------

    private val SEGMENTOS = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
        '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
    )

    private fun ponerFecha(b: Bitmap, hechaEn: Long) {
        val texto = DateTimeFormatter.ofPattern("''yy MM dd")
            .format(Instant.ofEpochMilli(hechaEn).atZone(ZoneId.systemDefault()))
        val canvas = Canvas(b)
        val alto = min(b.width, b.height) * 0.045f
        val ancho = alto * 0.52f
        val grosor = alto * 0.13f
        val hueco = ancho * 0.42f
        val espacio = ancho * 0.75f

        // Medir el ancho total para alinear abajo a la derecha.
        var total = 0f
        for (ch in texto) total += when (ch) {
            ' ' -> espacio
            '\'' -> grosor * 2.5f
            else -> ancho + hueco
        }
        val margen = min(b.width, b.height) * 0.06f
        val x0 = b.width - margen - total
        val y0 = b.height - margen - alto

        val brillo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5A00.toInt(); alpha = 170
            maskFilter = BlurMaskFilter(grosor * 1.6f, BlurMaskFilter.Blur.NORMAL)
        }
        val nucleo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF9A3C.toInt(); alpha = 235 }

        for (paint in listOf(brillo, nucleo)) {
            canvas.save()
            canvas.translate(x0, y0)
            canvas.skew(-0.10f, 0f)
            var x = 0f
            for (ch in texto) {
                when (ch) {
                    ' ' -> x += espacio
                    '\'' -> {
                        canvas.drawRoundRect(
                            RectF(x, 0f, x + grosor, alto * 0.3f), grosor / 2, grosor / 2, paint
                        )
                        x += grosor * 2.5f
                    }
                    else -> {
                        digito(canvas, paint, x, ancho, alto, grosor, SEGMENTOS[ch] ?: "")
                        x += ancho + hueco
                    }
                }
            }
            canvas.restore()
        }
    }

    private fun digito(c: Canvas, p: Paint, x: Float, w: Float, h: Float, t: Float, segs: String) {
        val m = t * 0.6f
        val r = t / 2
        for (s in segs) {
            val rect = when (s) {
                'a' -> RectF(m, 0f, w - m, t)
                'b' -> RectF(w - t, m, w, h / 2 - t * 0.15f)
                'c' -> RectF(w - t, h / 2 + t * 0.15f, w, h - m)
                'd' -> RectF(m, h - t, w - m, h)
                'e' -> RectF(0f, h / 2 + t * 0.15f, t, h - m)
                'f' -> RectF(0f, m, t, h / 2 - t * 0.15f)
                else -> RectF(m, h / 2 - t / 2, w - m, h / 2 + t / 2)
            }
            rect.offset(x, 0f)
            c.drawRoundRect(rect, r, r, p)
        }
    }
}
