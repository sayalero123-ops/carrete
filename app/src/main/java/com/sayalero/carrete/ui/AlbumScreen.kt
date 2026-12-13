package com.sayalero.carrete.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.lab.Exportar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AlbumScreen(
    id: Long,
    volver: () -> Unit,
    abrirFoto: (List<RefFoto>, Int) -> Unit,
    diapositivas: () -> Unit,
    abrirPagina: (List<RefFoto>, String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val carretes by Store.carretes.collectAsState()
    val c: Carrete? = carretes.firstOrNull { it.id == id }
    if (c == null) {
        // Se han borrado todas sus fotos.
        LaunchedEffect(Unit) { volver() }
        return
    }
    var renombrando by remember { mutableStateOf(false) }
    var elegidas by remember { mutableStateOf<List<RefFoto>>(emptyList()) }
    var eligiendo by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = eligiendo || elegidas.isNotEmpty()) { elegidas = emptyList(); eligiendo = false }
    var trabajando by remember { mutableStateOf<String?>(null) }

    // Sobre del laboratorio la primera vez que se abre un carrete revelado
    // (no en el espía del menú secreto, que es un carrete sin revelar).
    if (!c.visto && c.estado == com.sayalero.carrete.data.Estado.REVELADO) {
        Sobre(c) { Store.marcarVisto(c.id) }
        return
    }

    fun exportar(que: String, accion: suspend () -> Unit) {
        if (trabajando != null) return
        trabajando = que
        scope.launch {
            runCatching { accion() }
            trabajando = null
        }
    }

    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra(c.titulo, volver) {
            Text("✎", color = Crema, fontSize = 22.sp, modifier = Modifier.clickable { renombrando = true }.padding(12.dp))
        }
        Text(
            "${c.tipo.nombre} · ${c.fotos.size} fotos" + if (c.nombre.isNotBlank()) " · nº ${c.numero}" else "",
            color = Crema.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("▶ Diapositivas", onClick = diapositivas)
            Chip("▦ Hoja de contactos") { exportar("Montando la hoja de contactos…") { Exportar.hojaContactos(ctx, c) } }
            Chip("⧉ Carrusel Instagram") { exportar("Preparando el carrusel…") { Exportar.carrusel(ctx, c) } }
            Chip("✂ Página de recortes") {
                if (c.fotos.size <= MAX_PAGINA) abrirPagina(c.fotos.map { RefFoto(c.id, it.archivo) }, c.titulo)
                else eligiendo = true
            }
        }
        trabajando?.let { Text(it, color = Amarillo, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp)) }
        val refs = c.fotos.map { RefFoto(c.id, it.archivo) }
        if (eligiendo && elegidas.isEmpty()) {
            Text(
                "Elige hasta $MAX_PAGINA fotos para la página (tócalas) y pulsa ✂.",
                color = Amarillo, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        if (elegidas.isNotEmpty()) {
            BarraSeleccion(elegidas, salir = { elegidas = emptyList(); eligiendo = false }) { abrirPagina(it, c.titulo) }
        }
        CuadriculaFotos(
            c.fotos.map { Triple(Store.visible(c, it), it.favorita, it.restaurada) },
            elegidas = elegidas.mapNotNull { e -> refs.indexOf(e).takeIf { it >= 0 } }.toSet(),
            elegir = { i -> refs[i].let { elegidas = if (it in elegidas) elegidas - it else elegidas + it } },
        ) { i ->
            if (eligiendo) elegidas = elegidas + refs[i] else abrirFoto(refs, i)
        }
    }

    if (renombrando) {
        var texto by remember { mutableStateOf(c.nombre) }
        AlertDialog(
            onDismissRequest = { renombrando = false },
            title = { Text("Nombre del carrete") },
            text = {
                OutlinedTextField(
                    texto, { texto = it.take(40) },
                    singleLine = true,
                    placeholder = { Text("Carrete nº ${c.numero}") },
                )
            },
            confirmButton = {
                TextButton(onClick = { Store.renombrar(c.id, texto); renombrando = false }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renombrando = false }) { Text("Cancelar") } },
        )
    }
}

/** El sobre de papel del laboratorio: se abre la solapa y salen las copias. */
@Composable
private fun Sobre(c: Carrete, abierto: () -> Unit) {
    val solapa = remember { Animatable(0f) }
    val copias = remember { Animatable(0f) }
    var abriendo by remember { mutableStateOf(false) }
    val papel = Color(0xFFE9DDC2)
    val papelOscuro = Color(0xFFD5C4A1)

    LaunchedEffect(abriendo) {
        if (!abriendo) return@LaunchedEffect
        solapa.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        copias.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        delay(350)
        abierto()
    }

    Box(
        Modifier.fillMaxSize().background(Oscuro).clickable(enabled = !abriendo) { abriendo = true },
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(0.8f).aspectRatio(0.72f)) {
            val alto = maxHeight
            val arriba = alto * 0.22f // donde empieza el cuerpo del sobre (bisagra de la solapa)
            // Las copias, dentro del sobre, que suben al abrirlo.
            val primera = c.fotos.firstOrNull()
            if (primera != null) {
                Box(
                    Modifier
                        .fillMaxWidth(0.84f)
                        .aspectRatio(2f / 3f)
                        .align(Alignment.BottomCenter)
                        .offset(y = -alto * 0.08f - alto * 0.55f * copias.value)
                        .graphicsLayer {
                            rotationZ = -4f * copias.value
                            // Dentro del sobre no se ve hasta que se abre la solapa.
                            alpha = if (solapa.value < 0.95f) 0f else 1f
                        }
                        .background(Color(0xFFF7F5EE))
                        .padding(5.dp)
                ) {
                    Miniatura(Store.visible(c, primera), 500, Modifier.fillMaxSize())
                }
            }
            // Cuerpo del sobre.
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(alto - arriba)
                    .align(Alignment.BottomCenter)
                    .shadow(12.dp, RoundedCornerShape(6.dp))
                    .background(papel, RoundedCornerShape(6.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text("LABORATORIO", color = Rojo, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 3.sp)
                Spacer(Modifier.height(6.dp))
                Text(c.titulo, color = Negro, fontSize = 18.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold)
                Text("${c.tipo.nombre} · ${c.fotos.size} copias", color = Negro.copy(alpha = 0.7f), fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Negro.copy(alpha = 0.3f)))
                Spacer(Modifier.height(4.dp))
                Text("Revelado: ${fechaHora(c.listoEn)}", color = Negro.copy(alpha = 0.6f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
            // Solapa: cerrada tapa el frente (pico hacia abajo); al abrir gira hacia arriba.
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(alto * 0.36f)
                    .offset(y = arriba)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationX = 178f * solapa.value
                        cameraDistance = 14f * density
                    }
            ) {
                val p = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2, size.height)
                    lineTo(size.width, 0f)
                    close()
                }
                drawPath(p, if (solapa.value > 0.5f) papelOscuro else papel)
                drawPath(p, Color.Black.copy(alpha = 0.12f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            }
        }
        if (!abriendo) {
            Text(
                "Toca para abrir el sobre",
                color = Crema.copy(alpha = 0.7f),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(40.dp),
            )
        }
    }
}

/** Pase de diapositivas a pantalla completa. Toca para pausar. */
@Composable
fun DiapositivasScreen(id: Long, volver: () -> Unit) {
    val c = Store.get(id) ?: return
    var i by remember { mutableIntStateOf(0) }
    var pausa by remember { mutableStateOf(false) }
    val vista = LocalView.current
    DisposableEffect(Unit) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }
    LaunchedEffect(pausa, i) {
        if (pausa || c.fotos.isEmpty()) return@LaunchedEffect
        delay(3500)
        i = (i + 1) % c.fotos.size
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { pausa = !pausa }) {
        Crossfade(i, animationSpec = tween(900), label = "diapositiva") { k ->
            c.fotos.getOrNull(k)?.let { f ->
                Miniatura(Store.visible(c, f), 1400, Modifier.fillMaxSize().padding(10.dp), escala = ContentScale.Fit)
            }
        }
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("‹", color = Crema, fontSize = 34.sp, modifier = Modifier.clickable(onClick = volver).padding(horizontal = 12.dp))
            Text(c.titulo, color = Crema.copy(alpha = 0.8f), fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text("${i + 1}/${c.fotos.size}", color = Crema.copy(alpha = 0.6f), fontSize = 14.sp)
            Spacer(Modifier.width(12.dp))
        }
        if (pausa) {
            Box(
                Modifier.align(Alignment.Center).size(70.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .border(2.dp, Crema.copy(alpha = 0.6f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) { Text("❚❚", color = Crema, fontSize = 22.sp) }
        }
    }
}
