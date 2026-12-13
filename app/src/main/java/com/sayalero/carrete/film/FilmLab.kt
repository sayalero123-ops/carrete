package com.sayalero.carrete.film

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.sayalero.carrete.data.TipoCarrete
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.SplittableRandom
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * El "laboratorio": convierte la foto del sensor en una foto de cámara desechable.
 *
 * Una desechable tiene la exposición fija (f/10, 1/125 s, ISO 400) y el enfoque fijo
 * (de 1 m a infinito), así que muchas fotos salen mal según cómo se hagan:
 * oscuras con poca luz, quemadas con el flash muy cerca, desenfocadas de cerca,
 * movidas si tiembla el pulso, con halo si apuntas a una luz... Y además el carrete
 * tiene sus manías: polvo, pelos, arañazos, fugas de luz, la primera foto velada.
 */
object FilmLab {
    private const val LADO_LARGO = 2400

    /** EV100 que expone bien la cámara: f/10 y 1/125 s con película ISO 400. */
    private const val EV_CAMARA = 11.6
    private const val OBTURACION_S = 1.0 / 125

    /** Avisos de la cámara: tan oscuro que sin flash saldrá muy oscura. */
    fun pocaLuz(ev100: Double?) = ev100 != null && ev100 - EV_CAMARA < -2.5

    /** Más cerca de lo que enfoca la lente de foco fijo. */
    fun demasiadoCerca(distanciaM: Double?) = distanciaM != null && distanciaM < 0.6

    /**
     * Revela una foto en [destino]. Si le ha tocado algún defecto del carrete (dedo, pelo,
     * polvo, fuga de luz...), guarda también en [destinoLimpia] la misma foto sin ellos
     * y devuelve true. Lo que depende de cómo se hizo (luz, flash, pulso, distancia)
     * sale igual en las dos.
     */
    fun procesar(original: Bitmap, rotacion: Int, toma: Toma, destino: File, destinoLimpia: File): Boolean {
        val carrete = Personalidad.de(toma.carreteId, toma.tipo)
        val bmp = girarYRecortar(original, rotacion)
        val w = bmp.width
        val h = bmp.height
        val lado = max(w, h)
        var px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)

        // 1. Demasiado cerca: la lente de foco fijo no llega.
        val foco = radioDesenfoque(toma.distanciaM, lado)
        if (foco >= 1) px = desenfocar(px, w, h, foco)

        // 2. Pulso: el móvil se movía al disparar.
        val f = lado * 0.85 // focal en píxeles (unos 30 mm)
        val mx = (toma.temblorX * OBTURACION_S * f).toFloat()
        val my = (toma.temblorY * OBTURACION_S * f).toFloat()
        if (max(abs(mx), abs(my)) >= 3f) px = mover(px, w, h, mx, my)

        // 3. Lente de plástico: nunca es del todo nítida.
        px = desenfocar(px, w, h, 1, pasadas = 1)

        val base = px.copyOf()
        runCatching {
            val n = Bitmap.createBitmap(neutra(base, w, h, toma, carrete), w, h, Bitmap.Config.ARGB_8888)
            val destinoNeutra = neutraDe(destino)
            destinoNeutra.outputStream().use { n.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            n.recycle()
        }

        // 4. Exposición, color, fugas, grano.
        var rnd = SplittableRandom(toma.hechaEn)
        var defecto = colorear(px, w, h, toma, carrete, rnd, limpia = false)

        // 5. Halo rojizo alrededor de las luces fuertes (y reflejos si es una luz grande).
        var luz = halo(px, w, h, carrete.bn)
        bmp.setPixels(px, 0, w, 0, 0, w, h)

        // 6. Defectos físicos del negativo y del carrete.
        defecto = defectos(bmp, toma, luz, rnd) || defecto
        guardarEsquina(bmp, destino)
        ponerFecha(bmp, toma.hechaEn)
        guardarJpeg(bmp, destino)
        if (!defecto) {
            bmp.recycle()
            return false
        }

        // Copia limpia: mismo azar (mismo grano), pero sin los defectos del carrete.
        px = base
        rnd = SplittableRandom(toma.hechaEn)
        colorear(px, w, h, toma, carrete, rnd, limpia = true)
        luz = halo(px, w, h, carrete.bn)
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        guardarEsquina(bmp, destinoLimpia)
        ponerFecha(bmp, toma.hechaEn)
        guardarJpeg(bmp, destinoLimpia)
        bmp.recycle()
        return true
    }

    /**
     * Junto a cada foto se guarda la esquina de abajo a la derecha tal y como estaba antes
     * de imprimir la fecha: así al retocarla se puede quitar la fecha o volver a ponerla
     * en su sitio después de recortar.
     */
    fun esquinaFecha(foto: File) = File(foto.parentFile, foto.nameWithoutExtension + "_esq.png")

    /** La versión sin efecto de película (solo fotos desde la 1.4). */
    fun neutraDe(foto: File) = File(foto.parentFile, foto.nameWithoutExtension + "_neutra.jpg")

    /** Zona (de la esquina al borde) que ocupa la fecha en una foto de w×h. */
    fun zonaFecha(w: Int, h: Int): android.graphics.Rect {
        val corto = min(w, h)
        val ancho = (corto * 0.48f).toInt().coerceAtMost(w)
        val alto = (corto * 0.15f).toInt().coerceAtMost(h)
        return android.graphics.Rect(w - ancho, h - alto, w, h)
    }

    private fun guardarEsquina(bmp: Bitmap, destino: File) {
        val z = zonaFecha(bmp.width, bmp.height)
        val esq = Bitmap.createBitmap(bmp, z.left, z.top, z.width(), z.height())
        runCatching { esquinaFecha(destino).outputStream().use { esq.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        esq.recycle()
    }

    private fun guardarJpeg(bmp: Bitmap, destino: File) {
        destino.parentFile?.mkdirs()
        val tmp = File(destino.parentFile, destino.name + ".tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        tmp.renameTo(destino)
    }

    // ---------------- Personalidad de cada carrete ----------------

    /**
     * Cada carrete es un poco distinto: tono de color, si tiene fugas de luz, grano.
     * Y cada tipo de película tiene lo suyo (B/N, más sensible, caducada).
     */
    private class Personalidad(
        val r: Float, val g: Float, val b: Float,
        val sombraR: Float, val sombraG: Float, val sombraB: Float,
        val probFuga: Int, val grano: Float,
        val bn: Boolean = false,
        /** Pasos de exposición que gana (+) o pierde (-) la película respecto a ISO 400. */
        val pasosExtra: Double = 0.0,
        val saturacion: Float = 1f,
        /** Negros levantados (película vieja). */
        val desvanecido: Float = 0f,
    ) {
        fun con(
            grano: Float = this.grano, bn: Boolean = this.bn, pasosExtra: Double = this.pasosExtra,
            saturacion: Float = this.saturacion, desvanecido: Float = this.desvanecido,
        ) = Personalidad(r, g, b, sombraR, sombraG, sombraB, probFuga, grano, bn, pasosExtra, saturacion, desvanecido)

        companion object {
            fun de(id: Long, tipo: TipoCarrete): Personalidad {
                val base = de(id)
                val rnd = SplittableRandom(id * 17 + 3)
                return when (tipo) {
                    TipoCarrete.COLOR_400 -> base
                    TipoCarrete.BN_400 -> base.con(grano = base.grano * 1.35f, bn = true)
                    TipoCarrete.COLOR_800 -> base.con(grano = base.grano * 1.5f, pasosExtra = 1.0, saturacion = 0.95f)
                    TipoCarrete.CADUCADO -> {
                        // Dominante fuerte, distinta en cada carrete caducado.
                        val p = when (rnd.nextInt(3)) {
                            0 -> Personalidad(0.92f, 1.04f, 1.02f, -6f, 8f, 6f, base.probFuga + 10, base.grano) // cian-verde
                            1 -> Personalidad(1.06f, 0.92f, 1.03f, 8f, -4f, 6f, base.probFuga + 10, base.grano) // magenta
                            else -> Personalidad(1.06f, 1.02f, 0.86f, 8f, 4f, -6f, base.probFuga + 10, base.grano) // amarillo
                        }
                        p.con(grano = base.grano * 1.4f, pasosExtra = -0.5, saturacion = 0.85f, desvanecido = 22f)
                    }
                    // Dorado de tarde de verano: cálido, con color y negros algo lavados.
                    TipoCarrete.VERANO -> Personalidad(1.045f, 1.01f, 0.92f, 5f, 2f, -4f, base.probFuga, base.grano)
                        .con(saturacion = 1.12f, desvanecido = 8f)
                    // Invierno: frío y suave.
                    TipoCarrete.FRIO -> Personalidad(0.965f, 1.0f, 1.055f, -2f, 1f, 5f, base.probFuga, base.grano)
                        .con(saturacion = 0.9f, desvanecido = 5f)
                    // Cine: sombras verdeazuladas, luces cálidas, algo más sensible.
                    TipoCarrete.CINE -> Personalidad(1.035f, 0.995f, 0.95f, -7f, 3f, 9f, base.probFuga, base.grano * 1.15f)
                        .con(pasosExtra = 0.3, saturacion = 0.97f)
                }
            }

            private fun de(id: Long): Personalidad {
                val rnd = SplittableRandom(id * 31 + 7)
                val tono = rnd.nextInt(100)
                val fugas = if (rnd.nextInt(100) < 15) 20 else 5
                val grano = 0.9f + rnd.nextFloat() * 0.25f
                return when {
                    tono < 60 -> Personalidad(1f, 1f, 1f, 0f, 0f, 0f, fugas, grano) // normal
                    tono < 75 -> Personalidad(0.98f, 1.015f, 0.99f, -2f, 3f, 1f, fugas, grano * 1.1f) // caducado, verdoso
                    tono < 87 -> Personalidad(1.015f, 0.98f, 1.01f, 2f, -1.5f, 2f, fugas, grano) // magenta
                    else -> Personalidad(1.02f, 1.005f, 0.965f, 2.5f, 1f, -2f, fugas, grano) // cálido
                }
            }
        }
    }

    // ---------------- Geometría ----------------

    private fun girarYRecortar(src: Bitmap, rot: Int): Bitmap {
        val (w, h) = src.width to src.height
        val ratio = 1.5f
        var cw: Int
        var ch: Int
        if (w >= h) {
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

    // ---------------- Enfoque y movimiento ----------------

    /** Enfoque fijo a partir de ~1 m: más cerca, más borroso (sin pasarse). */
    private fun radioDesenfoque(distanciaM: Double?, lado: Int): Int {
        val d = distanciaM ?: return 0
        if (d >= 1.0) return 0
        val r = (1.0 / d.coerceAtLeast(0.1) - 1.0) * 0.0022 * lado
        return min(r, 0.007 * lado).roundToInt()
    }

    /** Desenfoque casi gaussiano: tres pasadas de caja horizontal + vertical. */
    private fun desenfocar(src: IntArray, w: Int, h: Int, radio: Int, pasadas: Int = 3): IntArray {
        val a = src
        val b = IntArray(w * h)
        repeat(pasadas) {
            cajaH(a, b, w, h, radio)
            cajaV(b, a, w, h, radio)
        }
        return a
    }

    private fun cajaH(s: IntArray, d: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val o = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val c = s[o + i.coerceIn(0, w - 1)]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (x in 0 until w) {
                d[o + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val sale = s[o + (x - r).coerceIn(0, w - 1)]
                val entra = s[o + (x + r + 1).coerceIn(0, w - 1)]
                sr += ((entra shr 16) and 255) - ((sale shr 16) and 255)
                sg += ((entra shr 8) and 255) - ((sale shr 8) and 255)
                sb += (entra and 255) - (sale and 255)
            }
        }
    }

    private fun cajaV(s: IntArray, d: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val c = s[i.coerceIn(0, h - 1) * w + x]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (y in 0 until h) {
                d[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val sale = s[(y - r).coerceIn(0, h - 1) * w + x]
                val entra = s[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sr += ((entra shr 16) and 255) - ((sale shr 16) and 255)
                sg += ((entra shr 8) and 255) - ((sale shr 8) and 255)
                sb += (entra and 255) - (sale and 255)
            }
        }
    }

    /** Foto movida: media de copias desplazadas a lo largo del movimiento. */
    private fun mover(s: IntArray, w: Int, h: Int, dx: Float, dy: Float): IntArray {
        val n = max(abs(dx), abs(dy)).roundToInt().coerceIn(2, 24) + 1
        val ox = IntArray(n) { ((it / (n - 1f) - 0.5f) * dx).roundToInt() }
        val oy = IntArray(n) { ((it / (n - 1f) - 0.5f) * dy).roundToInt() }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sr = 0; var sg = 0; var sb = 0
                for (k in 0 until n) {
                    val c = s[(y + oy[k]).coerceIn(0, h - 1) * w + (x + ox[k]).coerceIn(0, w - 1)]
                    sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
                }
                out[y * w + x] = (0xFF shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
            }
        }
        return out
    }

    // ---------------- Exposición y color ----------------

    /**
     * Pasos de exposición de la luz ambiente respecto a lo que la cámara necesita.
     * El negativo aguanta bien la sobreexposición y mal la subexposición.
     * Está suavizado para que no salga negro del todo.
     */
    private fun pasosAmbiente(ev: Double?): Double {
        val d = (ev ?: return 0.0) - EV_CAMARA
        return when {
            d < -2.5 -> ((d + 2.5) * 0.6).coerceAtLeast(-2.0)
            d > 3 -> ((d - 3) * 0.35).coerceAtMost(1.2)
            else -> 0.0
        }
    }

    /** El flash de una desechable va bien entre ~0,7 y 3 m. */
    private fun pasosFlash(distanciaM: Double?): Double {
        val d = distanciaM ?: 1.8
        return when {
            d < 0.5 -> ((0.5 - d) / 0.3).coerceAtMost(1.2) // quemada
            d <= 3.5 -> 0.0
            else -> -((d - 3.5) * 0.6).coerceAtMost(2.5) // no llega
        }
    }

    private fun curva(lift: Float, gain: Float, gamma: Float, contraste: Float) = IntArray(256) { i ->
        var x = i / 255f
        val s = x * x * (3 - 2 * x)
        x += (s - x) * contraste
        (lift + (gain - lift) * x.pow(gamma)).toInt().coerceIn(0, 255)
    }

    // Un punto cálido, sin pasarse (antes el azul caía tanto que todo salía naranja).
    private val curvaR = curva(8f, 253f, 0.97f, 0.28f)
    private val curvaG = curva(8f, 250f, 0.985f, 0.28f)
    private val curvaB = curva(11f, 246f, 1.0f, 0.25f)

    /** Hombro de la película: las altas luces se comprimen en vez de cortarse de golpe. */
    private fun hombro(x: Float): Float =
        if (x < 0.78f) x else 0.78f + 0.22f * (1f - exp(-(x - 0.78f) / 0.22f))

    /** Luz ambiente y aporte del flash (multiplicadores de exposición). */
    private fun luces(toma: Toma, p: Personalidad): Pair<Float, Float> {
        val ambiente = 2.0.pow(pasosAmbiente(toma.ev100?.let { it + p.pasosExtra })).toFloat()
        val flash = if (toma.flash) 2.0.pow(pasosFlash(toma.distanciaM)).toFloat() else 0f
        // El flash solo suma donde falta luz: a pleno sol apenas se nota.
        return ambiente to flash * (1f - min(1f, ambiente))
    }

    /**
     * La misma foto sin el efecto de película: con la exposición que le tocó (oscura,
     * quemada por el flash...) pero sin color, curvas, viñeta, grano ni defectos. Sirve
     * para graduar el efecto al retocar.
     */
    private fun neutra(src: IntArray, w: Int, h: Int, toma: Toma, p: Personalidad): IntArray {
        val (ambiente, aporteFlash) = luces(toma, p)
        val cx = w / 2f
        val cy = h / 2f
        val radio = sqrt(cx * cx + cy * cy)
        val out = IntArray(src.size)
        for (y in 0 until h) {
            val dy = (y - cy) / radio
            for (x in 0 until w) {
                val i = y * w + x
                val dx = (x - cx) / radio
                var luz = ambiente
                if (aporteFlash > 0f) luz += aporteFlash * exp(-(dx * dx + dy * dy) * 1.8f)
                val m = luz.pow(0.4545f)
                val c = src[i]
                var r = (hombro(((c shr 16) and 255) / 255f * m) * 255f).toInt().coerceIn(0, 255)
                var g = (hombro(((c shr 8) and 255) / 255f * m) * 255f).toInt().coerceIn(0, 255)
                var b = (hombro((c and 255) / 255f * m) * 255f).toInt().coerceIn(0, 255)
                if (p.bn) { val l = (0.3f * r + 0.59f * g + 0.11f * b).toInt(); r = l; g = l; b = l }
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /** Devuelve true si a la foto le ha tocado un defecto del carrete (velo o fuga de luz). */
    private fun colorear(
        px: IntArray, w: Int, h: Int, toma: Toma, p: Personalidad, rnd: SplittableRandom, limpia: Boolean,
    ): Boolean {
        val (ambiente, aporteFlash) = luces(toma, p)
        val subexpuesta = max(0f, -(ln(max(ambiente + aporteFlash * 0.6f, 0.01f)) / ln(2f)))

        val cx = w / 2f
        val cy = h / 2f
        val radio = sqrt(cx * cx + cy * cy)
        val fuerzaViñeta = if (toma.flash) 0.22f else 0.28f
        val grano = 7f * p.grano * (1f + 0.4f * subexpuesta)
        val saturacion = (1.05f - 0.08f * subexpuesta).coerceAtLeast(0.85f) * p.saturacion
        val barro = (0.05f * subexpuesta).coerceAtMost(0.12f)

        // Primera foto del carrete: suele salir velada al cargar la película.
        val velada = toma.indice == 0 && rnd.nextInt(100) < 40
        val velo = if (velada) 0.08f + rnd.nextFloat() * 0.17f else 0f

        // Fuga de luz desde un borde.
        val fuga = velada || rnd.nextInt(100) < p.probFuga
        val fugaBorde = rnd.nextInt(4)
        val fugaPos = 0.2f + rnd.nextFloat() * 0.6f
        val fugaAncho = (if (fugaBorde < 2) w else h) * (0.15f + rnd.nextFloat() * (if (velada) 0.5f else 0.25f))
        val fugaFuerza = if (velada) 0.5f + rnd.nextFloat() * 0.3f else 0.35f + rnd.nextFloat() * 0.35f
        val fugaRojo = rnd.nextFloat() // 0 = naranja, 1 = rojo intenso
        val defecto = velada || fuga
        // En la copia limpia no hay ni velo ni fuga (el azar se gasta igual, para que el grano coincida).
        val aplicarVelo = !limpia && velo > 0f
        val aplicarFuga = !limpia && fuga

        for (y in 0 until h) {
            val dy = (y - cy) / radio
            for (x in 0 until w) {
                val i = y * w + x
                val dx = (x - cx) / radio
                val d2 = dx * dx + dy * dy

                // Exposición: luz ambiente + flash que cae hacia los bordes.
                var luz = ambiente
                if (aporteFlash > 0f) luz += aporteFlash * exp(-d2 * 1.8f)
                val m = luz.pow(0.4545f)

                val c = px[i]
                var r = curvaR[(hombro(((c shr 16) and 255) / 255f * m * p.r) * 255f).toInt().coerceIn(0, 255)].toFloat()
                var g = curvaG[(hombro(((c shr 8) and 255) / 255f * m * p.g) * 255f).toInt().coerceIn(0, 255)].toFloat()
                var bl = curvaB[(hombro((c and 255) / 255f * m * p.b) * 255f).toInt().coerceIn(0, 255)].toFloat()

                // Saturación.
                val l = 0.3f * r + 0.59f * g + 0.11f * bl
                r = l + (r - l) * saturacion
                g = l + (g - l) * saturacion
                bl = l + (bl - l) * saturacion

                // Sombras con el tono del carrete y, si falta luz, negros turbios.
                val sombra = 1f - l / 255f
                r += p.sombraR * sombra
                g += p.sombraG * sombra
                bl += p.sombraB * sombra
                if (barro > 0f) {
                    r += (46f - r) * barro * sombra
                    g += (52f - g) * barro * sombra
                    bl += (50f - bl) * barro * sombra
                }

                // Viñeta.
                val v = (1f - fuerzaViñeta * d2 * d2 * 1.6f).coerceAtLeast(0.15f)
                r *= v; g *= v; bl *= v

                // Velo (película expuesta a la luz): todo más lavado y anaranjado.
                if (aplicarVelo) {
                    r += (255f - r) * velo
                    g += (170f - g) * velo * 0.8f
                    bl += (90f - bl) * velo * 0.6f
                }

                // Fuga de luz.
                if (aplicarFuga) {
                    val dist = when (fugaBorde) {
                        0 -> x.toFloat()
                        1 -> (w - x).toFloat()
                        2 -> y.toFloat()
                        else -> (h - y).toFloat()
                    }
                    val k = (1f - dist / fugaAncho).coerceAtLeast(0f)
                    if (k > 0f) {
                        val lado = if (fugaBorde < 2) y / h.toFloat() else x / w.toFloat()
                        val forma = (1f - min(1f, ((lado - fugaPos) * 2.2f).let { it * it })).coerceAtLeast(0f)
                        val a = k * k * forma * fugaFuerza
                        r = 255f - (255f - r) * (1f - a)
                        g = 255f - (255f - g) * (1f - a * (0.55f - 0.35f * fugaRojo))
                        bl = 255f - (255f - bl) * (1f - a * 0.08f)
                    }
                }

                // Película vieja: negros grisáceos.
                if (p.desvanecido > 0f) {
                    r += (p.desvanecido + 10f - r) * 0.12f * sombra
                    g += (p.desvanecido + 10f - g) * 0.12f * sombra
                    bl += (p.desvanecido + 10f - bl) * 0.12f * sombra
                }

                // Blanco y negro: luminancia con algo más de contraste.
                if (p.bn) {
                    var y0 = (0.3f * r + 0.59f * g + 0.11f * bl) / 255f
                    y0 = y0 + (y0 * y0 * (3 - 2 * y0) - y0) * 0.35f
                    r = y0 * 255f; g = r; bl = r
                }

                // Grano: más fuerte en sombras y en fotos oscuras.
                val n = ((rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat()) - 1.5f) * grano
                val peso = 1.2f - l / 255f * 0.6f
                r += n * peso
                g += n * peso
                bl += n * peso * (if (p.bn) 1f else 1.1f)

                px[i] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    bl.toInt().coerceIn(0, 255)
            }
        }
        return defecto
    }

    // ---------------- Halo y reflejos ----------------

    /** Dónde está la luz fuerte de la foto (para dibujar reflejos), o null si no hay. */
    private class Luz(val x: Float, val y: Float, val fraccion: Float)

    /** Halación: la luz muy fuerte se "derrama" en rojo-naranja alrededor. */
    private fun halo(px: IntArray, w: Int, h: Int, bn: Boolean): Luz? {
        val paso = 6
        val mw = w / paso
        val mh = h / paso
        val mascara = IntArray(mw * mh)
        var brillantes = 0
        var sx = 0f
        var sy = 0f
        for (y in 0 until mh) for (x in 0 until mw) {
            val c = px[(y * paso) * w + x * paso]
            val l = 0.3f * ((c shr 16) and 255) + 0.59f * ((c shr 8) and 255) + 0.11f * (c and 255)
            val v = ((l - 212f) / 40f).coerceIn(0f, 1f)
            if (v > 0.5f) { brillantes++; sx += x; sy += y }
            val q = (v * 255).toInt()
            mascara[y * mw + x] = (q shl 16) or (q shl 8) or q
        }
        if (brillantes == 0) return null
        val borrosa = desenfocar(mascara, mw, mh, 4)
        val fuerza = 0.35f
        for (y in 0 until h) {
            val fy = (y.toFloat() / paso).coerceAtMost(mh - 1.001f)
            val y0 = fy.toInt()
            val ty = fy - y0
            for (x in 0 until w) {
                val fx = (x.toFloat() / paso).coerceAtMost(mw - 1.001f)
                val x0 = fx.toInt()
                val tx = fx - x0
                val a = borrosa[y0 * mw + x0] and 255
                val b = borrosa[y0 * mw + x0 + 1] and 255
                val c = borrosa[(y0 + 1) * mw + x0] and 255
                val d = borrosa[(y0 + 1) * mw + x0 + 1] and 255
                val m = ((a + (b - a) * tx) * (1 - ty) + (c + (d - c) * tx) * ty) / 255f * fuerza
                if (m < 0.004f) continue
                val i = y * w + x
                val p = px[i]
                // En blanco y negro el halo es solo luz; en color, rojizo.
                val r = (((p shr 16) and 255) + m * (if (bn) 60f else 120f)).toInt().coerceAtMost(255)
                val g = (((p shr 8) and 255) + m * (if (bn) 60f else 42f)).toInt().coerceAtMost(255)
                val bl = ((p and 255) + m * (if (bn) 60f else 14f)).toInt().coerceAtMost(255)
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
        }
        return Luz(sx / brillantes * paso, sy / brillantes * paso, brillantes / (mw * mh).toFloat())
    }

    // ---------------- Defectos físicos ----------------

    /** Dibuja los defectos que le toquen a la foto. Devuelve true si ha dibujado alguno. */
    private fun defectos(b: Bitmap, toma: Toma, luz: Luz?, rnd: SplittableRandom): Boolean {
        var alguno = false
        val c = Canvas(b)
        val w = b.width.toFloat()
        val h = b.height.toFloat()
        val lado = max(w, h)

        // Reflejos del objetivo al apuntar a una luz grande.
        if (luz != null && luz.fraccion > 0.02f && rnd.nextInt(100) < 25) {
            alguno = true
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for ((t, color) in listOf(0.45f to 0x2EFFB060, 0.85f to 0x2280FFC0, 1.35f to 0x26FF8040)) {
                val gx = luz.x + (w / 2 - luz.x) * 2 * t
                val gy = luz.y + (h / 2 - luz.y) * 2 * t
                val r = lado * (0.02f + rnd.nextFloat() * 0.05f)
                paint.shader = RadialGradient(gx, gy, r, intArrayOf(color, color, 0), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(gx, gy, r, paint)
            }
        }

        // Dedo en una esquina (pasa poco).
        if (rnd.nextInt(1000) < 8) {
            alguno = true
            val esquinaX = if (rnd.nextBoolean()) 0f else w
            val esquinaY = if (rnd.nextBoolean()) 0f else h
            val r = min(w, h) * (0.35f + rnd.nextFloat() * 0.2f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    esquinaX, esquinaY, r,
                    intArrayOf(0xF2201008.toInt(), 0xD0502414.toInt(), 0x00000000),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                )
            }
            c.drawCircle(esquinaX, esquinaY, r, paint)
        }

        // Polvo en el negativo: sale como puntitos blancos.
        if (rnd.nextInt(100) < 12) {
            alguno = true
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF4F0E6.toInt()
                maskFilter = BlurMaskFilter(1.2f, BlurMaskFilter.Blur.NORMAL)
            }
            repeat(2 + rnd.nextInt(6)) {
                paint.alpha = 120 + rnd.nextInt(110)
                c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 1.2f + rnd.nextFloat() * 2.6f, paint)
            }
        }

        // Algún pelo.
        if (rnd.nextInt(100) < 2) {
            alguno = true
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF2EEE4.toInt()
                alpha = 150
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                maskFilter = BlurMaskFilter(0.8f, BlurMaskFilter.Blur.NORMAL)
            }
            val x0 = rnd.nextFloat() * w
            val y0 = rnd.nextFloat() * h
            val largo = lado * (0.04f + rnd.nextFloat() * 0.08f)
            val path = Path().apply {
                moveTo(x0, y0)
                cubicTo(
                    x0 + (rnd.nextFloat() - 0.5f) * largo, y0 + (rnd.nextFloat() - 0.5f) * largo,
                    x0 + (rnd.nextFloat() - 0.5f) * largo, y0 + (rnd.nextFloat() - 0.5f) * largo,
                    x0 + (rnd.nextFloat() - 0.5f) * largo * 1.5f, y0 + (rnd.nextFloat() - 0.5f) * largo * 1.5f,
                )
            }
            c.drawPath(path, paint)
        }

        // Arañazo a lo largo de la película.
        if (rnd.nextInt(100) < 2) {
            alguno = true
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                alpha = 55 + rnd.nextInt(40)
                strokeWidth = 1.2f
            }
            if (h >= w) {
                val x = rnd.nextFloat() * w
                c.drawLine(x, 0f, x + (rnd.nextFloat() - 0.5f) * 6f, h, paint)
            } else {
                val y = rnd.nextFloat() * h
                c.drawLine(0f, y, w, y + (rnd.nextFloat() - 0.5f) * 6f, paint)
            }
        }

        // Última foto del carrete: a veces se queda a medias (el final sin exponer sale negro).
        if (toma.indice == toma.total - 1 && rnd.nextInt(100) < 25) {
            alguno = true
            val parte = 0.15f + rnd.nextFloat() * 0.3f
            val borde = lado * 0.02f
            val paint = Paint()
            // La película corre a lo largo del lado largo de la foto.
            if (h >= w) {
                val arriba = rnd.nextBoolean()
                val corte = if (arriba) h * parte else h * (1 - parte)
                val (desde, hasta) = if (arriba) corte + borde to corte - borde else corte - borde to corte + borde
                paint.shader = LinearGradient(0f, desde, 0f, hasta, 0x00000000, 0xFF050303.toInt(), Shader.TileMode.CLAMP)
                if (arriba) c.drawRect(0f, 0f, w, corte + borde, paint) else c.drawRect(0f, corte - borde, w, h, paint)
            } else {
                val izq = rnd.nextBoolean()
                val corte = if (izq) w * parte else w * (1 - parte)
                val (desde, hasta) = if (izq) corte + borde to corte - borde else corte - borde to corte + borde
                paint.shader = LinearGradient(desde, 0f, hasta, 0f, 0x00000000, 0xFF050303.toInt(), Shader.TileMode.CLAMP)
                if (izq) c.drawRect(0f, 0f, corte + borde, h, paint) else c.drawRect(corte - borde, 0f, w, h, paint)
            }
        }
        return alguno
    }

    // ---------------- Fecha naranja de siete segmentos ----------------

    private val SEGMENTOS = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
        '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
    )

    fun ponerFecha(b: Bitmap, hechaEn: Long) {
        val texto = DateTimeFormatter.ofPattern("''yy MM dd")
            .format(Instant.ofEpochMilli(hechaEn).atZone(ZoneId.systemDefault()))
        val canvas = Canvas(b)
        val alto = min(b.width, b.height) * 0.045f
        val ancho = alto * 0.52f
        val grosor = alto * 0.13f
        val hueco = ancho * 0.42f
        val espacio = ancho * 0.75f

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
                        canvas.drawRoundRect(RectF(x, 0f, x + grosor, alto * 0.3f), grosor / 2, grosor / 2, paint)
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
