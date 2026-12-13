package com.sayalero.carrete.film

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.util.SplittableRandom
import kotlin.math.min

/**
 * Monta las fotos para enseñarlas fuera de la app: copia de papel para Instagram (4:5),
 * historia (9:16) y la hoja de contactos del laboratorio.
 */
object Imprenta {
    const val ANCHO = 1080
    const val ALTO_POST = 1350
    const val ALTO_HISTORIA = 1920

    fun cargar(f: File, ladoMax: Int): Bitmap? {
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var muestra = 1
        while (maxOf(o.outWidth, o.outHeight) / (muestra * 2) >= ladoMax) muestra *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = muestra })
    }

    /** Papel o cartón con un poco de textura. */
    private fun fondo(c: Canvas, w: Int, h: Int, claro: Int, oscuro: Int, semilla: Long) {
        val p = Paint()
        p.shader = RadialGradient(w * 0.5f, h * 0.42f, h * 0.8f, claro, oscuro, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        // Motas para que no parezca un degradado de ordenador.
        val rnd = SplittableRandom(semilla)
        val mota = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(w * h / 900) {
            mota.color = if (rnd.nextBoolean()) Color.argb(10, 255, 255, 255) else Color.argb(12, 0, 0, 0)
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 0.6f + rnd.nextFloat() * 1.6f, mota)
        }
    }

    /** Dibuja la foto como una copia de papel (borde blanco y sombra), centrada y algo torcida. */
    private fun copia(c: Canvas, foto: Bitmap, cx: Float, cy: Float, maxW: Float, maxH: Float, grados: Float) {
        val borde = min(maxW, maxH) * 0.035f
        val escala = min((maxW - 2 * borde) / foto.width, (maxH - 2 * borde) / foto.height)
        val fw = foto.width * escala
        val fh = foto.height * escala
        val papel = RectF(-fw / 2 - borde, -fh / 2 - borde, fw / 2 + borde, fh / 2 + borde)
        c.save()
        c.translate(cx, cy)
        c.rotate(grados)
        val sombra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 0, 0, 0)
            maskFilter = BlurMaskFilter(borde * 1.2f, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawRect(RectF(papel).apply { offset(borde * 0.25f, borde * 0.6f) }, sombra)
        c.drawRect(papel, Paint().apply { color = Color.rgb(250, 248, 242) })
        c.drawBitmap(foto, null, RectF(-fw / 2, -fh / 2, fw / 2, fh / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        // Brillo del papel fotográfico.
        c.drawRect(
            RectF(-fw / 2, -fh / 2, fw / 2, fh / 2),
            Paint().apply {
                shader = LinearGradient(-fw / 2, -fh / 2, fw / 2, fh / 2,
                    intArrayOf(Color.argb(22, 255, 255, 255), Color.TRANSPARENT, Color.argb(10, 255, 255, 255)),
                    null, Shader.TileMode.CLAMP)
            }
        )
        c.restore()
    }

    /** Post de Instagram 4:5: la foto como copia de papel sobre una mesa clara. */
    fun post(foto: Bitmap, semilla: Long): Bitmap {
        val b = Bitmap.createBitmap(ANCHO, ALTO_POST, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        fondo(c, ANCHO, ALTO_POST, Color.rgb(242, 237, 227), Color.rgb(214, 205, 190), semilla)
        val rnd = SplittableRandom(semilla)
        val grados = (rnd.nextFloat() - 0.5f) * 3f
        copia(c, foto, ANCHO / 2f, ALTO_POST / 2f, ANCHO * 0.86f, ALTO_POST * 0.86f, grados)
        return b
    }

    /** Historia 9:16: la foto sobre cartón, con el título escrito a mano debajo. */
    fun historia(foto: Bitmap, titulo: String, pie: String, semilla: Long): Bitmap {
        val b = Bitmap.createBitmap(ANCHO, ALTO_HISTORIA, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        fondo(c, ANCHO, ALTO_HISTORIA, Color.rgb(196, 160, 118), Color.rgb(140, 104, 68), semilla)
        val rnd = SplittableRandom(semilla)
        val grados = (rnd.nextFloat() - 0.5f) * 5f
        copia(c, foto, ANCHO / 2f, ALTO_HISTORIA * 0.43f, ANCHO * 0.84f, ALTO_HISTORIA * 0.66f, grados)
        val mano = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 246, 236)
            typeface = Typeface.create("cursive", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(3f, 1f, 2f, Color.argb(90, 0, 0, 0))
        }
        mano.textSize = 82f
        c.drawText(titulo, ANCHO / 2f, ALTO_HISTORIA * 0.84f, mano)
        mano.textSize = 52f
        c.drawText(pie, ANCHO / 2f, ALTO_HISTORIA * 0.84f + 80f, mano)
        return b
    }

    /**
     * Hoja de contactos como la del laboratorio: tiras de negativo con todas las fotos
     * en pequeño, numeradas, sobre fondo negro. Las verticales salen giradas, como en la tira.
     */
    fun hojaContactos(fotos: List<Bitmap>, titulo: String, pelicula: String): Bitmap {
        val b = Bitmap.createBitmap(ANCHO, ALTO_POST, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(16, 13, 12))

        val margen = 36f
        val porTira = 5
        val tiras = maxOf(1, (fotos.size + porTira - 1) / porTira)
        val arriba = 120f
        val anchoUtil = ANCHO - 2 * margen
        val celda = anchoUtil / porTira
        // Tamaño de tira fijo (como el negativo de verdad); solo se encoge si no caben.
        val disponible = ALTO_POST - arriba - margen
        var fotoW = celda - 8f
        var fotoH = fotoW / 1.5f
        var hueco = fotoH * 0.2f // franja de perforaciones
        var altoTira = fotoH + 2 * hueco + 6f + 10f
        if (altoTira * tiras > disponible) {
            val k = disponible / (altoTira * tiras)
            fotoW *= k; fotoH *= k; hueco *= k; altoTira *= k
        }
        // El bloque de tiras, centrado en el hueco que queda bajo el título.
        val inicio = arriba + (disponible - altoTira * tiras) / 2

        val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(240, 232, 214)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 40f
        }
        c.drawText(titulo.uppercase(), margen, 62f, texto)
        texto.textSize = 24f
        texto.color = Color.rgb(160, 150, 136)
        c.drawText("${pelicula.uppercase()} · ${fotos.size} EXP", margen, 96f, texto)

        val naranja = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 150, 60)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = hueco * 0.62f
        }
        val tira = Paint().apply { color = Color.rgb(44, 30, 22) }
        val agujero = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 13, 12) }
        val pintar = Paint(Paint.FILTER_BITMAP_FLAG)

        for (t in 0 until tiras) {
            val y0 = inicio + t * altoTira
            c.drawRect(margen - 10f, y0, ANCHO - margen + 10f, y0 + altoTira - 10f, tira)
            // Perforaciones arriba y abajo.
            var x = margen
            while (x < ANCHO - margen) {
                c.drawRoundRect(RectF(x, y0 + hueco * 0.25f, x + hueco * 0.55f, y0 + hueco * 0.75f), 3f, 3f, agujero)
                c.drawRoundRect(
                    RectF(x, y0 + altoTira - 10f - hueco * 0.75f, x + hueco * 0.55f, y0 + altoTira - 10f - hueco * 0.25f),
                    3f, 3f, agujero,
                )
                x += hueco * 1.1f
            }
            for (k in 0 until porTira) {
                val i = t * porTira + k
                if (i >= fotos.size) break
                var f = fotos[i]
                if (f.height > f.width) {
                    f = Bitmap.createBitmap(f, 0, 0, f.width, f.height, Matrix().apply { postRotate(-90f) }, true)
                }
                val cx = margen + celda * k + celda / 2
                val dst = RectF(cx - fotoW / 2, y0 + hueco + 3f, cx + fotoW / 2, y0 + hueco + 3f + fotoH)
                // Recorte centrado para llenar la celda.
                val ratio = dst.width() / dst.height()
                val src = if (f.width / f.height.toFloat() > ratio) {
                    val w = (f.height * ratio).toInt()
                    Rect((f.width - w) / 2, 0, (f.width + w) / 2, f.height)
                } else {
                    val h = (f.width / ratio).toInt()
                    Rect(0, (f.height - h) / 2, f.width, (f.height + h) / 2)
                }
                c.drawBitmap(f, src, dst, pintar)
                c.drawText(
                    "${i + 1}", cx - fotoW / 2, y0 + altoTira - 10f - hueco * 0.05f - 2f,
                    naranja.apply { textAlign = Paint.Align.LEFT },
                )
                c.drawText(
                    "${i + 1}A", cx + fotoW / 2, y0 + altoTira - 10f - hueco * 0.05f - 2f,
                    naranja.apply { textAlign = Paint.Align.RIGHT },
                )
            }
        }
        return b
    }
}
