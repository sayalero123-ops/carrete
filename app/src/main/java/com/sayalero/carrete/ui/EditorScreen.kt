package com.sayalero.carrete.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayalero.carrete.data.Deco
import com.sayalero.carrete.data.Edicion
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.data.TipoDeco
import com.sayalero.carrete.film.Decoraciones
import com.sayalero.carrete.film.Retoque
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private enum class Herramienta(val titulo: String) {
    EFECTO("Efecto"), LUZ("Luz"), COLOR("Color"), RECORTE("Recorte"), DETALLES("Fecha y grano"), DECORAR("Decorar"),
}

private val SIN_RECORTE = listOf(0f, 0f, 1f, 1f)

@Composable
fun EditorScreen(ref: RefFoto, volver: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val par = remember { Store.foto(ref) }
    if (par == null) {
        LaunchedEffect(Unit) { volver() }
        return
    }
    val (c, f) = par
    var e by remember { mutableStateOf(f.edicion ?: Edicion()) }
    var herramienta by remember { mutableStateOf(Herramienta.EFECTO) }
    var guardando by remember { mutableStateOf(false) }
    var seleccion by remember { mutableStateOf<Long?>(null) }
    var pidiendoTexto by remember { mutableStateOf(false) }
    var color by remember { mutableIntStateOf(Decoraciones.COLORES[0]) }
    var proporcion by remember { mutableStateOf<Float?>(null) }

    BackHandler(enabled = guardando) { }

    // La foto revelada en pequeño, para la vista previa.
    val fuente by produceState<Retoque.Fuente?>(null) {
        value = withContext(Dispatchers.IO) { Retoque.cargar(Store.revelada(c, f), f.hechaEn, 1100, Store.neutra(c, f)) }
    }
    val recortando = herramienta == Herramienta.RECORTE
    var previa by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(fuente) {
        val fu = fuente ?: return@LaunchedEffect
        snapshotFlow { e.copy(decos = emptyList()) to (herramienta == Herramienta.RECORTE) }
            .distinctUntilChanged()
            .collectLatest { (ed, rec) ->
                delay(16)
                val b = withContext(Dispatchers.Default) { Retoque.aplicar(fu, ed, recortar = !rec, decorar = false) }
                previa = b.asImageBitmap()
            }
    }

    fun cambiarDeco(id: Long, cambio: (Deco) -> Deco) {
        e = e.copy(decos = e.decos.map { if (it.id == id) cambio(it) else it })
    }

    fun anadir(tipo: TipoDeco, texto: String = "") {
        val id = System.currentTimeMillis()
        val r = java.util.Random(id)
        val tam = when (tipo) {
            TipoDeco.TEXTO -> 0.34f
            TipoDeco.CINTA -> 0.32f
            TipoDeco.CIRCULO -> 0.42f
            TipoDeco.BRILLOS -> 0.2f
            else -> 0.22f
        }
        val giro = if (tipo == TipoDeco.CINTA) -35f + r.nextFloat() * 20f else (r.nextFloat() - 0.5f) * 24f
        e = e.copy(
            decos = e.decos + Deco(
                id = id, tipo = tipo,
                x = 0.5f + (r.nextFloat() - 0.5f) * 0.2f, y = 0.45f + (r.nextFloat() - 0.5f) * 0.2f,
                tam = tam, giro = giro, color = color, texto = texto,
            )
        )
        seleccion = id
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        // Barra de arriba.
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", color = Crema, fontSize = 34.sp,
                modifier = Modifier.clickable(enabled = !guardando, onClick = volver).padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Text("Retocar", color = Crema, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "Deshacer todo", color = Crema.copy(alpha = if (e.vacia) 0.35f else 0.8f), fontSize = 14.sp,
                modifier = Modifier.clickable(enabled = !guardando && !e.vacia) {
                    e = Edicion(); seleccion = null; proporcion = null
                }.padding(horizontal = 10.dp, vertical = 10.dp),
            )
            Text(
                "Guardar", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 14.dp).clip(RoundedCornerShape(50)).background(Amarillo)
                    .clickable(enabled = !guardando) {
                        guardando = true
                        scope.launch {
                            Lab.retocar(ctx, ref, e)
                            volver()
                        }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // La foto.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            val img = previa
            if (img != null) {
                val dens = LocalDensity.current
                val maxW = with(dens) { maxWidth.toPx() }
                val maxH = with(dens) { maxHeight.toPx() }
                val k = min(maxW / img.width, maxH / img.height)
                val anchoDp = with(dens) { (img.width * k).toDp() }
                val altoDp = with(dens) { (img.height * k).toDp() }
                Box(Modifier.size(anchoDp, altoDp)) {
                    Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (recortando) {
                        Recortador(
                            rect = e.recorte,
                            proporcion = proporcion,
                            cambiar = { e = e.copy(recorte = it) },
                        )
                    } else {
                        CapaDecos(
                            decos = e.decos,
                            activa = herramienta == Herramienta.DECORAR,
                            seleccion = seleccion,
                            seleccionar = { seleccion = it },
                            mover = { id, cambio -> cambiarDeco(id, cambio) },
                        )
                    }
                }
            } else {
                Text("Sacando la copia…", color = Crema.copy(alpha = 0.6f))
            }
            if (guardando) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Text("Guardando…", color = Amarillo, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Controles de la herramienta elegida.
        Column(
            Modifier.fillMaxWidth().heightIn(min = 150.dp).background(Oscuro).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            when (herramienta) {
                Herramienta.EFECTO -> {
                    Text("Exageración del efecto", color = Crema, fontSize = 15.sp)
                    Text(
                        if (fuente?.neutra != null) "Cuánto se nota la película: color, contraste, viñeta y grano."
                        else "En las fotos de antes de esta versión solo cambia la dominante de color y la viveza.",
                        color = Crema.copy(alpha = 0.55f), fontSize = 12.sp,
                    )
                    Deslizador("", e.efecto, "nada", "el doble") { e = e.copy(efecto = it) }
                }
                Herramienta.LUZ -> {
                    Deslizador("Brillo", e.brillo) { e = e.copy(brillo = it) }
                    Deslizador("Contraste", e.contraste) { e = e.copy(contraste = it) }
                }
                Herramienta.COLOR -> {
                    Deslizador("Calidez", e.calidez, "frío", "cálido") { e = e.copy(calidez = it) }
                    Deslizador("Color", e.saturacion, "apagado", "vivo", activo = !e.bn) { e = e.copy(saturacion = it) }
                    Row(Modifier.padding(top = 4.dp)) {
                        Chip("Blanco y negro", activo = e.bn) { e = e.copy(bn = !e.bn) }
                    }
                }
                Herramienta.RECORTE -> {
                    val aspectoEntera = fuente?.let { fu ->
                        val girada = e.giro % 2 == 1
                        if (girada) fu.foto.height / fu.foto.width.toFloat() else fu.foto.width / fu.foto.height.toFloat()
                    } ?: (2f / 3f)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        fun elegir(p: Float?) {
                            proporcion = p
                            e = e.copy(recorte = if (p == null) SIN_RECORTE else recorteMaximo(p, aspectoEntera))
                        }
                        Chip("Libre", activo = proporcion == null) { elegir(null) }
                        Chip("Original", activo = proporcion == aspectoEntera) { elegir(aspectoEntera) }
                        Chip("Cuadrada", activo = proporcion == 1f) { elegir(1f) }
                        Chip("4:5", activo = proporcion == 0.8f) { elegir(0.8f) }
                        Chip("5:4", activo = proporcion == 1.25f) { elegir(1.25f) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("↺ Girar") {
                            val (l, t, r, b) = e.recorte
                            e = e.copy(giro = (e.giro + 3) % 4, recorte = listOf(t, 1 - r, b, 1 - l))
                            proporcion = proporcion?.let { 1f / it }
                        }
                        Chip("↻ Girar") {
                            val (l, t, r, b) = e.recorte
                            e = e.copy(giro = (e.giro + 1) % 4, recorte = listOf(1 - b, l, 1 - t, r))
                            proporcion = proporcion?.let { 1f / it }
                        }
                        Chip("Quitar recorte") { e = e.copy(recorte = SIN_RECORTE); proporcion = null }
                    }
                }
                Herramienta.DETALLES -> {
                    val movible = fuente?.fechaMovible == true
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Fecha naranja", color = Crema, fontSize = 15.sp)
                            Text(
                                if (movible) "Si recortas, se vuelve a imprimir en la esquina."
                                else "En las fotos de antes de esta versión la fecha va impresa y no se puede quitar.",
                                color = Crema.copy(alpha = 0.55f), fontSize = 12.sp,
                            )
                        }
                        Switch(
                            checked = e.fecha || !movible,
                            enabled = movible,
                            onCheckedChange = { e = e.copy(fecha = it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Amarillo, checkedThumbColor = Color.Black),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Deslizador("Grano", e.grano, "menos", "más") { e = e.copy(grano = it) }
                }
                Herramienta.DECORAR -> {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TipoDeco.entries.forEach { tipo ->
                            BotonDeco(tipo, color) {
                                if (tipo == TipoDeco.TEXTO) pidiendoTexto = true else anadir(tipo)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Decoraciones.COLORES.forEach { col ->
                                Box(
                                    Modifier.size(30.dp).clip(CircleShape).background(Color(col))
                                        .border(if (col == color) 3.dp else 1.dp, if (col == color) Amarillo else Color.Gray, CircleShape)
                                        .clickable {
                                            color = col
                                            seleccion?.let { id -> cambiarDeco(id) { it.copy(color = col) } }
                                        }
                                )
                            }
                        }
                        if (seleccion != null) {
                            Text(
                                "🗑 Quitar", color = LuzRoja, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    e = e.copy(decos = e.decos.filter { it.id != seleccion }); seleccion = null
                                }.padding(8.dp),
                            )
                        }
                    }
                    Text(
                        if (seleccion != null) "Arrastra para moverla · pellizca para cambiar el tamaño y girarla"
                        else if (e.decos.isEmpty()) "Toca una para ponerla en la foto"
                        else "Toca una decoración de la foto para moverla",
                        color = Crema.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        // Pestañas de herramientas.
        Row(
            Modifier.fillMaxWidth().background(Oscuro).horizontalScroll(rememberScrollState()).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Herramienta.entries.forEach { h ->
                Text(
                    h.titulo,
                    color = if (h == herramienta) Color.Black else Crema,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (h == herramienta) Amarillo else Tarjeta)
                        .clickable { herramienta = h; if (h != Herramienta.DECORAR) seleccion = null }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }

    if (pidiendoTexto) {
        var texto by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pidiendoTexto = false },
            title = { Text("Escribe en la foto") },
            text = {
                TextField(texto, { texto = it.take(30) }, singleLine = true, placeholder = { Text("verano '26") })
            },
            confirmButton = {
                TextButton(onClick = {
                    pidiendoTexto = false
                    if (texto.isNotBlank()) anadir(TipoDeco.TEXTO, texto.trim())
                }) { Text("Poner") }
            },
            dismissButton = { TextButton(onClick = { pidiendoTexto = false }) { Text("Cancelar") } },
        )
    }
}

/** El recorte más grande con esa proporción (ancho/alto) dentro de una foto de aspecto [aspecto]. */
private fun recorteMaximo(p: Float, aspecto: Float): List<Float> =
    if (p > aspecto) {
        val h = aspecto / p
        listOf(0f, (1 - h) / 2, 1f, (1 + h) / 2)
    } else {
        val w = p / aspecto
        listOf((1 - w) / 2, 0f, (1 + w) / 2, 1f)
    }

@Composable
private fun Deslizador(
    titulo: String, valor: Float, izq: String = "", der: String = "", activo: Boolean = true, cambiar: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (titulo.isNotEmpty()) Text(
            titulo, color = Crema.copy(alpha = if (activo) 1f else 0.4f), fontSize = 14.sp,
            // Tocar el nombre lo deja como estaba.
            modifier = Modifier.width(84.dp).clickable(enabled = activo) { cambiar(0f) },
        )
        Column(Modifier.weight(1f)) {
            Slider(
                value = valor, onValueChange = { cambiar(if (abs(it) < 0.04f) 0f else it) },
                valueRange = -1f..1f, enabled = activo,
                colors = SliderDefaults.colors(thumbColor = Amarillo, activeTrackColor = Amarillo, inactiveTrackColor = Tarjeta),
            )
            if (izq.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Text(izq, color = Crema.copy(alpha = 0.4f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(der, color = Crema.copy(alpha = 0.4f), fontSize = 11.sp)
            }
        }
        Text(
            if (valor == 0f) "0" else "%+d".format((valor * 100).toInt()),
            color = Crema.copy(alpha = 0.6f), fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(40.dp).padding(start = 6.dp),
        )
    }
}

@Composable
private fun BotonDeco(tipo: TipoDeco, color: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF5A4A40)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (tipo == TipoDeco.TEXTO) {
            Text("Aa", color = Color(color), fontSize = 22.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val muestra = Deco(id = tipo.ordinal.toLong() + 7, tipo = tipo, tam = if (tipo == TipoDeco.CINTA) 0.6f else 0.68f,
                    giro = if (tipo == TipoDeco.CINTA) -25f else 0f, color = color)
                drawIntoCanvas { Decoraciones.dibujar(it.nativeCanvas, muestra, size.width, size.height) }
            }
        }
    }
}

/** Las decoraciones sobre la vista previa; en la pestaña Decorar se pueden tocar, mover, escalar y girar. */
@Composable
private fun CapaDecos(
    decos: List<Deco>,
    activa: Boolean,
    seleccion: Long?,
    seleccionar: (Long?) -> Unit,
    mover: (Long, (Deco) -> Deco) -> Unit,
) {
    val holgura = with(LocalDensity.current) { 14.dp.toPx() }
    val minimo = with(LocalDensity.current) { 26.dp.toPx() }
    // Lista siempre al día dentro del gesto.
    val actuales by androidx.compose.runtime.rememberUpdatedState(decos)
    Canvas(
        Modifier.fillMaxSize().clipToBounds().pointerInput(activa) {
            if (!activa) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val tocada = actuales.lastOrNull { d ->
                    val (mw, mh) = Decoraciones.medida(d, w, h)
                    val dx = down.position.x - d.x * w
                    val dy = down.position.y - d.y * h
                    val a = Math.toRadians(-d.giro.toDouble())
                    val lx = (dx * cos(a) - dy * sin(a)).toFloat()
                    val ly = (dx * sin(a) + dy * cos(a)).toFloat()
                    abs(lx) <= max(mw, minimo) + holgura && abs(ly) <= max(mh, minimo) + holgura
                }
                seleccionar(tocada?.id)
                if (tocada == null) return@awaitEachGesture
                down.consume()
                while (true) {
                    val ev = awaitPointerEvent()
                    if (ev.changes.none { it.pressed }) break
                    val pan = ev.calculatePan()
                    val zoom = ev.calculateZoom()
                    val giro = ev.calculateRotation()
                    mover(tocada.id) {
                        it.copy(
                            x = (it.x + pan.x / w).coerceIn(0f, 1f),
                            y = (it.y + pan.y / h).coerceIn(0f, 1f),
                            tam = (it.tam * zoom).coerceIn(0.06f, 1.2f),
                            giro = it.giro + giro,
                        )
                    }
                    ev.changes.forEach { it.consume() }
                }
            }
        }
    ) {
        drawIntoCanvas { cv -> decos.forEach { Decoraciones.dibujar(cv.nativeCanvas, it, size.width, size.height) } }
        val sel = decos.firstOrNull { it.id == seleccion } ?: return@Canvas
        if (!activa) return@Canvas
        val (mw, mh) = Decoraciones.medida(sel, size.width, size.height)
        val centro = Offset(sel.x * size.width, sel.y * size.height)
        rotate(sel.giro, centro) {
            drawRect(
                Color.White.copy(alpha = 0.85f),
                topLeft = centro - Offset(mw + holgura / 2, mh + holgura / 2),
                size = Size(2 * mw + holgura, 2 * mh + holgura),
                style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
            )
        }
    }
}

/** Marco de recorte con esquinas que se arrastran; dentro, se mueve entero. */
@Composable
private fun Recortador(rect: List<Float>, proporcion: Float?, cambiar: (List<Float>) -> Unit) {
    val actual by androidx.compose.runtime.rememberUpdatedState(rect)
    val alcance = with(LocalDensity.current) { 36.dp.toPx() }
    Canvas(
        Modifier.fillMaxSize().pointerInput(proporcion) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val W = size.width.toFloat()
                val H = size.height.toFloat()
                val (l, t, r, b) = actual
                val esquinas = listOf(Offset(l * W, t * H), Offset(r * W, t * H), Offset(r * W, b * H), Offset(l * W, b * H))
                val cerca = esquinas.indices.minByOrNull { (esquinas[it] - down.position).getDistance() }!!
                val agarrada = if ((esquinas[cerca] - down.position).getDistance() <= alcance) cerca else -1
                val dentro = down.position.x in l * W..r * W && down.position.y in t * H..b * H
                if (agarrada < 0 && !dentro) return@awaitEachGesture
                down.consume()
                val ancla = if (agarrada >= 0) esquinas[(agarrada + 2) % 4] else Offset.Zero
                val minimo = min(W, H) * 0.15f
                var mueve = Offset.Zero
                while (true) {
                    val ev = awaitPointerEvent()
                    val cambio = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!cambio.pressed) break
                    if (agarrada >= 0) {
                        val fx = cambio.position.x.coerceIn(0f, W)
                        val fy = cambio.position.y.coerceIn(0f, H)
                        var w = max(abs(fx - ancla.x), minimo)
                        var h = max(abs(fy - ancla.y), minimo)
                        if (proporcion != null) {
                            if (w / h > proporcion) w = h * proporcion else h = w / proporcion
                        }
                        val sx = if (fx >= ancla.x) 1 else -1
                        val sy = if (fy >= ancla.y) 1 else -1
                        // Que no se salga: si se sale, se encoge manteniendo la proporción.
                        val cabeW = if (sx > 0) W - ancla.x else ancla.x
                        val cabeH = if (sy > 0) H - ancla.y else ancla.y
                        val k = min(1f, min(cabeW / w, cabeH / h))
                        w *= k; h *= k
                        val x2 = ancla.x + sx * w
                        val y2 = ancla.y + sy * h
                        cambiar(listOf(min(ancla.x, x2) / W, min(ancla.y, y2) / H, max(ancla.x, x2) / W, max(ancla.y, y2) / H))
                    } else {
                        mueve += cambio.position - cambio.previousPosition
                        val dx = mueve.x.coerceIn(-l * W, (1 - r) * W)
                        val dy = mueve.y.coerceIn(-t * H, (1 - b) * H)
                        cambiar(listOf(l + dx / W, t + dy / H, r + dx / W, b + dy / H))
                    }
                    cambio.consume()
                }
            }
        }
    ) {
        val (l, t, r, b) = rect
        val x0 = l * size.width; val y0 = t * size.height; val x1 = r * size.width; val y1 = b * size.height
        val sombra = Color.Black.copy(alpha = 0.55f)
        drawRect(sombra, Offset.Zero, Size(size.width, y0))
        drawRect(sombra, Offset(0f, y1), Size(size.width, size.height - y1))
        drawRect(sombra, Offset(0f, y0), Size(x0, y1 - y0))
        drawRect(sombra, Offset(x1, y0), Size(size.width - x1, y1 - y0))
        drawRect(Color.White, Offset(x0, y0), Size(x1 - x0, y1 - y0), style = Stroke(1.5.dp.toPx()))
        // Tercios.
        for (i in 1..2) {
            val x = x0 + (x1 - x0) * i / 3
            val y = y0 + (y1 - y0) * i / 3
            drawLine(Color.White.copy(alpha = 0.4f), Offset(x, y0), Offset(x, y1), 1f)
            drawLine(Color.White.copy(alpha = 0.4f), Offset(x0, y), Offset(x1, y), 1f)
        }
        // Esquinas gruesas.
        val largo = 22.dp.toPx()
        val grosor = 4.dp.toPx()
        listOf(Offset(x0, y0) to Offset(1f, 1f), Offset(x1, y0) to Offset(-1f, 1f),
            Offset(x1, y1) to Offset(-1f, -1f), Offset(x0, y1) to Offset(1f, -1f)).forEach { (p, d) ->
            withTransform({ }) {
                drawLine(Amarillo, p, p + Offset(d.x * largo, 0f), grosor)
                drawLine(Amarillo, p, p + Offset(0f, d.y * largo), grosor)
            }
        }
    }
}
