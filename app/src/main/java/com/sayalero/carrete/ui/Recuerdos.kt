package com.sayalero.carrete.ui

import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Store
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** "Hoy hace un año…": un carrete revelado que se empezó tal día como hoy. */
data class Recuerdo(val carrete: Carrete, val texto: String)

fun recuerdoDeHoy(carretes: List<Carrete>, hoy: LocalDate = LocalDate.now()): Recuerdo? {
    val zona = ZoneId.systemDefault()
    return carretes
        .filter { it.estado == Estado.REVELADO && it.fotos.isNotEmpty() }
        .mapNotNull { c ->
            val dia = Instant.ofEpochMilli(c.fotos.first().hechaEn).atZone(zona).toLocalDate()
            if (dia.dayOfMonth != hoy.dayOfMonth || !dia.isBefore(hoy)) return@mapNotNull null
            val meses = ChronoUnit.MONTHS.between(dia, hoy).toInt()
            if (meses < 1) return@mapNotNull null
            val texto = when {
                meses % 12 == 0 && meses / 12 == 1 -> "Hoy hace un año"
                meses % 12 == 0 -> "Hoy hace ${meses / 12} años"
                meses == 1 -> "Hoy hace un mes"
                else -> "Hoy hace $meses meses"
            }
            // Los aniversarios de año pesan más que los de mes; luego, el más antiguo.
            Triple(c, texto, (if (meses % 12 == 0) 10_000 else 0) + meses)
        }
        .maxByOrNull { it.third }
        ?.let { Recuerdo(it.first, it.second) }
}

/** El aviso de la cámara sale una vez al día (si lo cierras, hasta mañana). */
fun recuerdoCerradoHoy() = Store.preferencias().getString("recuerdo_cerrado", "") == LocalDate.now().toString()

fun cerrarRecuerdoHoy() = Store.preferencias().edit().putString("recuerdo_cerrado", LocalDate.now().toString()).apply()
