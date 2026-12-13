package com.sayalero.carrete.film

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.sayalero.carrete.data.Deco
import com.sayalero.carrete.data.TipoDeco
import java.util.SplittableRandom
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Decoraciones como las que se pintan sobre las copias de papel: rotulador, cinta
 * adhesiva de colores, brillitos. Cada una tiene su pequeño temblor de mano (siempre el
 * mismo para la misma decoración) para que no parezcan de ordenador.
 */
object Decoraciones {

    /** Colores de rotulador que se pueden elegir. */
    val COLORES = listOf(
        0xFFFFFFFF.toInt(), // blanco
        0xFF1C1C1C.toInt(), // negro
        0xFFE8342E.toInt(), // rojo
        0xFFFF7EB6.toInt(), // rosa
        0xFFFFD23F.toInt(), // amarillo
        0xFF3FA7F0.toInt(), // azul
        0xFF6CCB5F.toInt(), // verde
    )

    private val letra: Typeface by lazy { Typeface.create("cursive", Typeface.BOLD) }

    /** Medio ancho y medio alto (sin girar) de la decoración en una foto de w×h. */
    fun medida(d: Deco, w: Float, h: Float): Pair<Float, Float> {
        val s = d.tam * min(w, h)
        return when (d.tipo) {
            TipoDeco.TEXTO -> {
                val p = pinturaTexto(d, s)
                (p.measureText(d.texto.ifEmpty { " " }) / 2 + s * 0.05f) to s * 0.32f
            }
            TipoDeco.CINTA -> s * 0.62f to s * 0.2f
            TipoDeco.CIRCULO -> s * 0.58f to s * 0.44f
            else -> s * 0.5f to s * 0.5f
        }
    }

    fun dibujar(c: Canvas, d: Deco, w: Float, h: Float) {
        val s = d.tam * min(w, h)
        c.save()
        c.translate(d.x * w, d.y * h)
        c.rotate(d.giro)
        val rnd = SplittableRandom(d.id)
        when (d.tipo) {
            TipoDeco.CINTA -> cinta(c, d, s, rnd)
            TipoDeco.TEXTO -> c.drawText(d.texto, 0f, s * 0.15f, pinturaTexto(d, s))
            TipoDeco.BRILLOS -> brillos(c, d, s, rnd)
            else -> {
                val camino = when (d.tipo) {
                    TipoDeco.CORAZON -> corazon(s, rnd)
                    TipoDeco.ESTRELLA -> estrella(s, rnd)
                    TipoDeco.FLECHA -> flecha(s, rnd)
                    TipoDeco.CARITA -> carita(s, rnd)
                    TipoDeco.CIRCULO -> circulo(s, rnd)
                    else -> nube(s, rnd)
                }
                val p = rotulador(d.color, s)
                c.drawPath(camino, p)
                // Segunda pasada un pelín movida: el trazo de rotulador nunca es uno solo.
                if (d.tipo == TipoDeco.CORAZON || d.tipo == TipoDeco.ESTRELLA) {
                    c.save()
                    c.translate(s * 0.018f, -s * 0.012f)
                    c.rotate(2.5f)
                    p.alpha = 150
                    p.strokeWidth *= 0.7f
                    p.clearShadowLayer()
                    c.drawPath(camino, p)
                    c.restore()
                }
            }
        }
        c.restore()
    }

    private fun sombraPara(color: Int) =
        if (Color.luminance(color) > 0.5f) Color.argb(110, 0, 0, 0) else Color.argb(90, 255, 255, 255)

    private fun rotulador(color: Int, s: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = s * 0.065f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        setShadowLayer(s * 0.025f, 0f, s * 0.012f, sombraPara(color))
    }

    private fun pinturaTexto(d: Deco, s: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = d.color
        typeface = letra
        textSize = s * 0.42f
        textAlign = Paint.Align.CENTER
        setShadowLayer(s * 0.03f, 0f, s * 0.015f, sombraPara(d.color))
    }

    /** Un poco de pulso. */
    private fun SplittableRandom.j(v: Float, s: Float, cuanto: Float = 0.025f) = v + (nextFloat() - 0.5f) * 2 * cuanto * s

    private fun corazon(s: Float, r: SplittableRandom) = Path().apply {
        moveTo(r.j(0f, s), r.j(0.36f * s, s))
        cubicTo(r.j(-0.62f * s, s), r.j(-0.02f * s, s), r.j(-0.42f * s, s), r.j(-0.52f * s, s), r.j(0f, s), r.j(-0.2f * s, s))
        cubicTo(r.j(0.42f * s, s), r.j(-0.52f * s, s), r.j(0.62f * s, s), r.j(-0.02f * s, s), r.j(0.02f * s, s), r.j(0.38f * s, s))
    }

    private fun estrella(s: Float, r: SplittableRandom) = Path().apply {
        for (i in 0..10) {
            val radio = if (i % 2 == 0) 0.5f * s else 0.21f * s
            val a = -PI / 2 + i * PI / 5
            val x = r.j((cos(a) * radio).toFloat(), s, 0.02f)
            val y = r.j((sin(a) * radio).toFloat(), s, 0.02f)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }

    private fun flecha(s: Float, r: SplittableRandom) = Path().apply {
        val fx = 0.42f * s; val fy = -0.2f * s
        moveTo(-0.46f * s, 0.3f * s)
        quadTo(r.j(-0.15f * s, s), r.j(-0.4f * s, s), fx, fy)
        // Punta: dos rayas desde el final.
        moveTo(r.j(0.16f * s, s), r.j(-0.3f * s, s)); lineTo(fx, fy); lineTo(r.j(0.3f * s, s), r.j(0.04f * s, s))
    }

    private fun carita(s: Float, r: SplittableRandom) = Path().apply {
        addOval(RectF(r.j(-0.42f * s, s), r.j(-0.42f * s, s), r.j(0.42f * s, s), r.j(0.42f * s, s)), Path.Direction.CW)
        moveTo(-0.15f * s, -0.15f * s); lineTo(-0.15f * s, r.j(-0.04f * s, s, 0.01f))
        moveTo(0.15f * s, -0.15f * s); lineTo(0.15f * s, r.j(-0.04f * s, s, 0.01f))
        moveTo(-0.22f * s, 0.08f * s)
        quadTo(r.j(0f, s), 0.34f * s, 0.22f * s, r.j(0.06f * s, s, 0.01f))
    }

    /** Un círculo hecho deprisa, de los de rodear a alguien: da algo más de una vuelta. */
    private fun circulo(s: Float, r: SplittableRandom) = Path().apply {
        val pasos = 60
        val vueltas = 1.12f + r.nextFloat() * 0.1f
        val inicio = r.nextFloat() * 2 * PI.toFloat()
        for (i in 0..pasos) {
            val t = i / pasos.toFloat()
            val a = inicio + t * vueltas * 2 * PI.toFloat()
            val crece = 1f + (t - 0.5f) * 0.08f
            val x = cos(a) * 0.55f * s * crece
            val y = sin(a) * 0.4f * s * crece
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }

    private fun nube(s: Float, r: SplittableRandom): Path {
        val forma = Path()
        listOf(-0.26f to 0.06f, -0.08f to -0.1f, 0.14f to -0.06f, 0.3f to 0.08f, 0.04f to 0.12f).forEachIndexed { i, (x, y) ->
            val radio = if (i == 1) 0.22f else 0.17f
            forma.op(Path().apply { addCircle(r.j(x * s, s, 0.01f), r.j(y * s, s, 0.01f), radio * s, Path.Direction.CW) }, Path.Op.UNION)
        }
        return forma
    }

    private fun brillos(c: Canvas, d: Deco, s: Float, r: SplittableRandom) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = d.color
            setShadowLayer(s * 0.03f, 0f, s * 0.01f, sombraPara(d.color))
        }
        listOf(Triple(-0.1f, -0.05f, 0.34f), Triple(0.27f, -0.3f, 0.16f), Triple(0.24f, 0.28f, 0.11f)).forEach { (x, y, t) ->
            val cx = r.j(x * s, s, 0.02f); val cy = r.j(y * s, s, 0.02f); val R = t * s
            c.drawPath(Path().apply {
                moveTo(cx, cy - R)
                quadTo(cx, cy, cx + R * 0.8f, cy)
                quadTo(cx, cy, cx, cy + R)
                quadTo(cx, cy, cx - R * 0.8f, cy)
                quadTo(cx, cy, cx, cy - R)
            }, p)
        }
    }

    /** Cinta adhesiva de papel (washi): translúcida, con rayas y los bordes rasgados. */
    private fun cinta(c: Canvas, d: Deco, s: Float, r: SplittableRandom) {
        val ancho = s * 1.2f
        val alto = s * 0.36f
        val forma = Path().apply {
            val dientes = 5
            moveTo(-ancho / 2, -alto / 2)
            lineTo(ancho / 2, -alto / 2)
            for (i in 1..dientes) {
                val y = -alto / 2 + alto * i / dientes
                lineTo(ancho / 2 + (if (i % 2 == 1) -1 else 0) * alto * 0.12f + r.j(0f, s, 0.01f), y)
            }
            lineTo(-ancho / 2, alto / 2)
            for (i in dientes - 1 downTo 0) {
                val y = -alto / 2 + alto * i / dientes
                lineTo(-ancho / 2 + (if (i % 2 == 1) 1 else 0) * alto * 0.12f + r.j(0f, s, 0.01f), y)
            }
            close()
        }
        val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = d.color
            alpha = 190
            setShadowLayer(s * 0.02f, 0f, s * 0.01f, Color.argb(60, 0, 0, 0))
        }
        c.drawPath(forma, fondo)
        c.save()
        c.clipPath(forma)
        val raya = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (Color.luminance(d.color) > 0.6f) Color.argb(60, 0, 0, 0) else Color.argb(80, 255, 255, 255)
            strokeWidth = alto * 0.14f
        }
        var x = -ancho
        while (x < ancho) {
            c.drawLine(x, alto, x + alto, -alto, raya)
            x += alto * 0.45f
        }
        c.restore()
    }
}
