package com.sayalero.carrete

/** Reglas de la cámara. Cámbialas aquí si quieres otro carrete, otro límite u otra espera. */
object Config {
    /** Fotos que caben en un carrete. */
    const val FOTOS_POR_CARRETE = 27

    /** Fotos que se pueden hacer como máximo en un mismo día (se reinicia a medianoche). */
    const val LIMITE_DIARIO = 10

    /** Horas que tarda el laboratorio en revelar un carrete terminado. */
    const val HORAS_REVELADO = 24L

    /** Carpeta de la galería donde se guardan las fotos reveladas (dentro de Pictures/). */
    const val CARPETA_GALERIA = "Carrete"
}
