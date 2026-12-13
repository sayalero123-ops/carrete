package com.sayalero.carrete.film

import com.sayalero.carrete.data.TipoCarrete

/**
 * Cómo se hizo una foto. Con esto el laboratorio decide si sale bien o mal,
 * igual que una cámara desechable de verdad, que tiene exposición y enfoque fijos.
 */
data class Toma(
    val hechaEn: Long,
    val flash: Boolean,
    /** Luz de la escena en EV100 (medida por la cámara o el sensor de luz); null si no se sabe. */
    val ev100: Double?,
    /** Distancia al sujeto en metros (según el autofoco); null si no se sabe. */
    val distanciaM: Double?,
    /** Movimiento del móvil al disparar, en rad/s, ya en el sentido de la foto (horizontal, vertical). */
    val temblorX: Float,
    val temblorY: Float,
    /** Posición de la foto en el carrete (0 = la primera) y tamaño del carrete. */
    val indice: Int,
    val total: Int,
    /** Cada carrete tiene su "personalidad" (tono, fugas) a partir de su id. */
    val carreteId: Long,
    val tipo: TipoCarrete = TipoCarrete.COLOR_400,
)
