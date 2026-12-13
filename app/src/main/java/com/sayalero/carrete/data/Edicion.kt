package com.sayalero.carrete.data

import org.json.JSONArray
import org.json.JSONObject

/** Decoraciones de rotulador y pegatinas que se le pueden poner a una copia. */
enum class TipoDeco(val nombre: String) {
    CORAZON("Corazón"),
    ESTRELLA("Estrella"),
    BRILLOS("Brillos"),
    CINTA("Cinta"),
    FLECHA("Flecha"),
    CARITA("Carita"),
    CIRCULO("Círculo"),
    NUBE("Nube"),
    TEXTO("Texto"),
}

/**
 * Una decoración sobre la foto. Posición en fracciones de la foto (0..1),
 * tamaño en fracción del lado corto y giro en grados.
 */
data class Deco(
    val id: Long,
    val tipo: TipoDeco,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val tam: Float = 0.22f,
    val giro: Float = 0f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val texto: String = "",
)

/**
 * Retoque de una foto revelada. Nunca toca los archivos del revelado: se aplica sobre
 * ellos y el resultado se guarda aparte, así que siempre se puede volver atrás.
 */
data class Edicion(
    /** Exageración del efecto de película: -1 (nada) .. 0 (como salió) .. 1 (el doble). */
    val efecto: Float = 0f,
    /** -1..1 */
    val brillo: Float = 0f,
    val contraste: Float = 0f,
    /** -1 (frío) .. 1 (cálido) */
    val calidez: Float = 0f,
    val saturacion: Float = 0f,
    val bn: Boolean = false,
    /** Cuartos de vuelta en el sentido del reloj (0..3). */
    val giro: Int = 0,
    /** Recorte en fracciones de la foto ya girada: izquierda, arriba, derecha, abajo. */
    val recorte: List<Float> = listOf(0f, 0f, 1f, 1f),
    val fecha: Boolean = true,
    /** -1 (menos grano) .. 1 (más) */
    val grano: Float = 0f,
    val decos: List<Deco> = emptyList(),
) {
    val vacia get() = this == Edicion()

    fun toJson(): JSONObject = JSONObject()
        .put("efecto", efecto.toDouble())
        .put("brillo", brillo.toDouble()).put("contraste", contraste.toDouble())
        .put("calidez", calidez.toDouble()).put("saturacion", saturacion.toDouble())
        .put("bn", bn).put("giro", giro)
        .put("recorte", JSONArray(recorte.map { it.toDouble() }))
        .put("fecha", fecha).put("grano", grano.toDouble())
        .put("decos", JSONArray(decos.map {
            JSONObject().put("id", it.id).put("tipo", it.tipo.name).put("x", it.x.toDouble())
                .put("y", it.y.toDouble()).put("tam", it.tam.toDouble()).put("giro", it.giro.toDouble())
                .put("color", it.color).put("texto", it.texto)
        }))

    companion object {
        fun de(o: JSONObject?): Edicion? {
            if (o == null) return null
            return runCatching {
                val r = o.optJSONArray("recorte")
                val d = o.optJSONArray("decos") ?: JSONArray()
                Edicion(
                    efecto = o.optDouble("efecto", 0.0).toFloat(),
                    brillo = o.optDouble("brillo", 0.0).toFloat(),
                    contraste = o.optDouble("contraste", 0.0).toFloat(),
                    calidez = o.optDouble("calidez", 0.0).toFloat(),
                    saturacion = o.optDouble("saturacion", 0.0).toFloat(),
                    bn = o.optBoolean("bn"),
                    giro = o.optInt("giro"),
                    recorte = if (r != null && r.length() == 4) (0 until 4).map { r.getDouble(it).toFloat() }
                    else listOf(0f, 0f, 1f, 1f),
                    fecha = o.optBoolean("fecha", true),
                    grano = o.optDouble("grano", 0.0).toFloat(),
                    decos = (0 until d.length()).mapNotNull { i ->
                        val e = d.getJSONObject(i)
                        val tipo = runCatching { TipoDeco.valueOf(e.getString("tipo")) }.getOrNull() ?: return@mapNotNull null
                        Deco(
                            id = e.optLong("id"), tipo = tipo,
                            x = e.optDouble("x", 0.5).toFloat(), y = e.optDouble("y", 0.5).toFloat(),
                            tam = e.optDouble("tam", 0.22).toFloat(), giro = e.optDouble("giro", 0.0).toFloat(),
                            color = e.optInt("color", -1), texto = e.optString("texto"),
                        )
                    },
                )
            }.getOrNull()
        }
    }
}
