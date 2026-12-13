package com.sayalero.carrete.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Código Konami: ↑ ↑ ↓ ↓ ← → ← → */
private const val CODIGO = "UUDDLRLR"

/**
 * Detecta deslizamientos sin quitárselos a nadie (mira los toques antes que los botones)
 * y llama a [alAcertar] cuando se hace el código entero. Si pasan más de 2 s entre
 * dos deslizamientos, se empieza de cero.
 */
fun Modifier.codigoSecreto(alAcertar: () -> Unit) = pointerInput(Unit) {
    val umbral = 50.dp.toPx()
    val hechos = StringBuilder()
    var ultimo = 0L
    awaitEachGesture {
        val inicio = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var fin = inicio.position
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == inicio.id } ?: break
            fin = c.position
            if (!c.pressed) break
        }
        val d = fin - inicio.position
        if (maxOf(abs(d.x), abs(d.y)) < umbral) return@awaitEachGesture
        val dir = if (abs(d.x) > abs(d.y)) (if (d.x > 0) 'R' else 'L') else (if (d.y > 0) 'D' else 'U')
        val ahora = SystemClock.uptimeMillis()
        if (ahora - ultimo > 2000) hechos.clear()
        ultimo = ahora
        hechos.append(dir)
        if (hechos.length > CODIGO.length) hechos.deleteCharAt(0)
        if (hechos.toString() == CODIGO) {
            hechos.clear()
            alAcertar()
        }
    }
}

private val Verde = Color(0xFF39FF6A)
private val VerdeTenue = Color(0xFF1F8A3A)

/**
 * Menú de trucos con pinta de terminal de fósforo verde. Va encima de la cámara sin
 * bloquearla: un toque fuera lo cierra y además llega al botón que haya debajo.
 */
@Composable
fun MenuSecreto(cerrar: () -> Unit, espiar: (Long) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mensaje by remember { mutableStateOf("> ACCESO CONCEDIDO_") }

    run {
        Column(
            modifier
                .fillMaxWidth()
                .background(Color(0xFF050A05))
                // Lo que se toque dentro del panel no pasa a la cámara de debajo.
                .pointerInput(Unit) { detectTapGestures { } }
                .border(2.dp, Verde)
                .padding(20.dp)
        ) {
            Texto("★ LAB SECRETO ★", 20, negrita = true)
            Texto("↑ ↑ ↓ ↓ ← → ← →", 13, color = VerdeTenue)
            Spacer(Modifier.height(16.dp))

            Opcion("[1] REVELAR YA TODO EL LABORATORIO") {
                scope.launch {
                    val n = Lab.revelarTodoYa(ctx.applicationContext)
                    mensaje = if (n == 0) "> NO HAY CARRETES EN EL LABORATORIO"
                    else "> $n CARRETE${if (n > 1) "S" else ""} REVELADO${if (n > 1) "S" else ""}. MIRA EN FOTOS"
                }
            }
            Opcion("[2] TERMINAR CARRETE Y MANDARLO A REVELAR") {
                val c = Store.terminarCarrete()
                mensaje = if (c == null) "> EL CARRETE ESTÁ VACÍO"
                else "> CARRETE Nº ${c.numero} (${c.fotos.size} FOTOS) AL LABORATORIO"
            }
            Opcion("[3] +10 FOTOS HOY") {
                Store.sumarFotosHoy(10)
                mensaje = "> LÍMITE DE HOY: ${Store.limiteHoy()} FOTOS"
            }
            Opcion("[4] ESPIAR EL CARRETE SIN REVELAR") {
                val c = Store.enCamara()
                if (c.fotos.isEmpty()) mensaje = "> NO HAY NADA QUE ESPIAR"
                else { cerrar(); espiar(c.id) }
            }

            Spacer(Modifier.height(16.dp))
            Texto(mensaje, 13)
            Spacer(Modifier.height(16.dp))
            Opcion("[X] SALIR", cerrar)
        }
    }
}

@Composable
private fun Opcion(t: String, onClick: () -> Unit) = Text(
    t,
    color = Verde,
    fontFamily = FontFamily.Monospace,
    fontSize = 15.sp,
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
)

@Composable
private fun Texto(t: String, tam: Int, negrita: Boolean = false, color: Color = Verde) = Text(
    t,
    color = color,
    fontFamily = FontFamily.Monospace,
    fontSize = tam.sp,
    fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
)
