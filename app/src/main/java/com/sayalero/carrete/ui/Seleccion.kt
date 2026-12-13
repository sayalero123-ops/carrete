package com.sayalero.carrete.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.film.Imprenta
import com.sayalero.carrete.lab.Exportar
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.launch

const val MAX_PAGINA = 6

/**
 * Barra de acciones con varias fotos elegidas (mantén pulsada una para empezar a elegir):
 * compartir, montar una página de recortes o borrarlas.
 */
@Composable
fun BarraSeleccion(
    elegidas: List<RefFoto>,
    salir: () -> Unit,
    pagina: (List<RefFoto>) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmar by remember { mutableStateOf(false) }
    var faltan by remember { mutableStateOf<List<RefFoto>>(emptyList()) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val pendientes = faltan
        faltan = emptyList()
        if (res.resultCode == Activity.RESULT_OK) scope.launch {
            pendientes.forEach { Lab.borrarConPermiso(ctx, it) }
            salir()
        }
    }

    Row(
        Modifier.fillMaxWidth().background(Tarjeta).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("✕", color = Crema, fontSize = 20.sp, modifier = Modifier.clickable(onClick = salir).padding(10.dp))
        Text(
            "${elegidas.size} elegida${if (elegidas.size == 1) "" else "s"}",
            color = Crema, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
        )
        Accion("⤴", "Compartir", elegidas.isNotEmpty()) {
            Exportar.compartirVarias(ctx, elegidas.mapNotNull { Store.foto(it)?.second })
        }
        Accion("✂", "Página", elegidas.isNotEmpty()) { pagina(elegidas.take(MAX_PAGINA)) }
        Accion("🗑", "Borrar", elegidas.isNotEmpty()) { confirmar = true }
    }
    if (elegidas.size > MAX_PAGINA) {
        Text(
            "En una página caben $MAX_PAGINA: se usarán las $MAX_PAGINA primeras.",
            color = Crema.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }

    if (confirmar) {
        val n = elegidas.size
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text(if (n == 1) "¿Borrar esta foto?" else "¿Borrar estas $n fotos?") },
            text = { Text("Se borrarán de Carrete y de la galería del móvil. No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    val lista = elegidas
                    scope.launch {
                        val pendiente = Lab.borrarVarias(ctx, lista)
                        if (pendiente != null) {
                            faltan = pendiente.second
                            permiso.launch(IntentSenderRequest.Builder(pendiente.first).build())
                        } else {
                            salir()
                        }
                    }
                }) { Text("Borrar", color = LuzRoja) }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Accion(icono: String, texto: String, activa: Boolean, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = activa, onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val c = if (activa) Crema else Crema.copy(alpha = 0.35f)
    Text(icono, color = c, fontSize = 18.sp)
    Text(texto, color = c, fontSize = 10.sp)
}

/** Página de álbum de recortes con las fotos elegidas: se puede barajar y cambiar el fondo. */
@Composable
fun RecortesScreen(refs: List<RefFoto>, tituloInicial: String, volver: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var semilla by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var fondo by remember { mutableStateOf(Imprenta.Fondo.KRAFT) }
    var titulo by remember { mutableStateOf(tituloInicial) }
    var editando by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    val previa by produceState<ImageBitmap?>(null, semilla, fondo, titulo) {
        value = Exportar.pagina(refs, titulo, fondo, semilla, lado = 600).asImageBitmap()
    }

    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra("Página de recortes", volver)
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            previa?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                ?: Text("Recortando…", color = Crema.copy(alpha = 0.6f))
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Imprenta.Fondo.entries.forEach { f -> Chip(f.nombre, f == fondo) { fondo = f } }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip("🔀 Barajar") { semilla = System.currentTimeMillis() }
            Chip("✎ Título") { editando = true }
            Spacer(Modifier.weight(1f))
            Text(
                if (guardando) "Guardando…" else "Guardar y compartir",
                color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Amarillo)
                    .clickable(enabled = !guardando) {
                        guardando = true
                        scope.launch {
                            runCatching { Exportar.guardarPagina(ctx, refs, titulo, fondo, semilla) }
                            guardando = false
                        }
                    }.padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
        Text(
            "Debajo de cada foto va lo que escribiste en su dorso (o la fecha).",
            color = Crema.copy(alpha = 0.45f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }

    if (editando) {
        var texto by remember { mutableStateOf(titulo) }
        AlertDialog(
            onDismissRequest = { editando = false },
            title = { Text("Título de la página") },
            text = { OutlinedTextField(texto, { texto = it.take(30) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { titulo = texto.trim(); editando = false }) { Text("Vale") } },
            dismissButton = { TextButton(onClick = { editando = false }) { Text("Cancelar") } },
        )
    }
}
