package com.sayalero.carrete.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import com.sayalero.carrete.Config
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import com.sayalero.carrete.data.Revelado
import com.sayalero.carrete.lab.Avisos
import com.sayalero.carrete.lab.Copia
import kotlinx.coroutines.launch

// Cuarto oscuro: fondo casi negro con luz roja de seguridad.
val Oscuro = Color(0xFF140A0A)
val Tarjeta = Color(0xFF241313)
val LuzRoja = Color(0xFFE0483A)

enum class PestanaLab(val texto: String) { CARRETES("Carretes"), TODAS("Todas"), FAVORITAS("★ Favoritas") }

@Composable
fun Barra(titulo: String, volver: () -> Unit, acciones: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "‹",
            color = Crema,
            fontSize = 34.sp,
            modifier = Modifier.clickable(onClick = volver).padding(horizontal = 12.dp),
        )
        Box(Modifier.weight(1f)) { Text(titulo, color = Crema, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1) }
        acciones()
    }
}

@Composable
fun Chip(texto: String, activo: Boolean = false, onClick: () -> Unit) = Text(
    texto,
    color = if (activo) Oscuro else Crema,
    fontSize = 14.sp,
    fontWeight = FontWeight.Bold,
    modifier = Modifier
        .clip(RoundedCornerShape(50))
        .background(if (activo) LuzRoja else Tarjeta)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp),
)

@Composable
private fun Seccion(t: String) = Text(
    t.uppercase(),
    color = LuzRoja,
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 2.sp,
    modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp),
)

@Composable
fun LabScreen(
    pestana: PestanaLab,
    cambiarPestana: (PestanaLab) -> Unit,
    recientesPrimero: Boolean,
    cambiarOrden: (Boolean) -> Unit,
    volver: () -> Unit,
    abrirCarrete: (Long) -> Unit,
    abrirFoto: (List<RefFoto>, Int) -> Unit,
    abrirPagina: (List<RefFoto>, String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val carretes by Store.carretes.collectAsState()
    var elegidas by remember(pestana) { mutableStateOf<List<RefFoto>>(emptyList()) }
    BackHandler(enabled = elegidas.isNotEmpty()) { elegidas = emptyList() }
    var menu by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var recuperarDe by remember { mutableStateOf<android.net.Uri?>(null) }
    val guardarCopia = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            mensaje = "Haciendo la copia…"
            scope.launch {
                mensaje = runCatching { Copia.guardar(ctx, uri) }
                    .fold({ "Copia guardada ($it fotos). Guárdala fuera del móvil por si acaso." }, { "No se pudo hacer la copia: ${it.message}" })
            }
        }
    }
    val abrirCopia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> recuperarDe = uri }
    // Si hay carretes en el laboratorio, pide permiso para avisar cuando estén (Android 13+).
    val pedirAvisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val prefs = Store.preferencias()
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Avisos.permitido(ctx) && !prefs.getBoolean("avisos_pedidos", false) &&
            Store.carretes.value.any { it.estado == Estado.REVELANDO }
        ) {
            prefs.edit().putBoolean("avisos_pedidos", true).apply()
            pedirAvisos.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            ahora = System.currentTimeMillis()
            Lab.comprobar(ctx.applicationContext) // compara la hora actual con la de revelado
            delay(30_000)
        }
    }

    recuperarDe?.let { uri ->
        AlertDialog(
            onDismissRequest = { recuperarDe = null },
            title = { Text("¿Recuperar esta copia?") },
            text = { Text("Todo lo que hay ahora en Carrete se sustituirá por lo de la copia (carretes, notas, retoques y el carrete de la cámara). Si la copia es de otro móvil, las fotos se guardarán también en su galería.") },
            confirmButton = {
                TextButton(onClick = {
                    recuperarDe = null
                    mensaje = "Recuperando la copia…"
                    scope.launch {
                        mensaje = runCatching { Copia.recuperar(ctx, uri) }
                            .fold({ "Copia recuperada: $it carretes." }, { "No se pudo recuperar: ${it.message}" })
                    }
                }) { Text("Recuperar") }
            },
            dismissButton = { TextButton(onClick = { recuperarDe = null }) { Text("Cancelar") } },
        )
    }

    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra("Laboratorio", volver) {
            Box {
                Text("⋮", color = Crema, fontSize = 24.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.clickable { menu = true }.padding(horizontal = 16.dp, vertical = 6.dp))
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Hacer copia de seguridad") }, onClick = {
                        menu = false
                        guardarCopia.launch("carrete-copia-${java.time.LocalDate.now()}.zip")
                    })
                    DropdownMenuItem({ Text("Recuperar una copia") }, onClick = {
                        menu = false
                        abrirCopia.launch(arrayOf("application/zip", "application/octet-stream"))
                    })
                }
            }
        }
        mensaje?.let {
            Text(it, color = Amarillo, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clickable { mensaje = null }.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PestanaLab.entries.forEach { Chip(it.texto, it == pestana) { cambiarPestana(it) } }
        }
        when (pestana) {
            PestanaLab.CARRETES -> ListaCarretes(carretes, ahora, abrirCarrete)
            else -> {
                val reveladas = carretes.filter { it.estado == Estado.REVELADO }
                    .flatMap { c -> c.fotos.map { c to it } }
                    .filter { pestana != PestanaLab.FAVORITAS || it.second.favorita }
                    .let { l -> if (recientesPrimero) l.sortedByDescending { it.second.hechaEn } else l.sortedBy { it.second.hechaEn } }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${reveladas.size} fotos", color = Crema.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Chip("Recientes", recientesPrimero) { cambiarOrden(true) }
                    Chip("Antiguas", !recientesPrimero) { cambiarOrden(false) }
                }
                if (reveladas.isEmpty()) {
                    Text(
                        if (pestana == PestanaLab.FAVORITAS) "Aún no tienes favoritas. Márcalas con la ★ al ver una foto."
                        else "Todavía no hay fotos reveladas.",
                        color = Crema.copy(alpha = 0.5f), fontSize = 14.sp, modifier = Modifier.padding(20.dp),
                    )
                }
                val refs = reveladas.map { (c, f) -> RefFoto(c.id, f.archivo) }
                if (elegidas.isNotEmpty()) {
                    BarraSeleccion(elegidas, salir = { elegidas = emptyList() }) {
                        abrirPagina(it, if (pestana == PestanaLab.FAVORITAS) "Favoritas" else "Recuerdos")
                    }
                }
                CuadriculaFotos(
                    reveladas.map { (c, f) -> Triple(Store.visible(c, f), f.favorita, f.restaurada) },
                    elegidas = elegidas.mapNotNull { e -> refs.indexOf(e).takeIf { it >= 0 } }.toSet(),
                    elegir = { i -> refs[i].let { elegidas = if (it in elegidas) elegidas - it else elegidas + it } },
                ) {
                    abrirFoto(refs, it)
                }
            }
        }
    }
}

@Composable
private fun ListaCarretes(carretes: List<Carrete>, ahora: Long, abrir: (Long) -> Unit) {
    val enCamara = carretes.filter { it.estado == Estado.EN_CAMARA }
    val revelando = carretes.filter { it.estado == Estado.REVELANDO }.sortedBy { it.listoEn }
    val revelados = carretes.filter { it.estado == Estado.REVELADO }.sortedByDescending { it.listoEn }

    val recuerdo = remember(carretes) { recuerdoDeHoy(carretes) }
    val cubeta by Lab.enCubeta.collectAsState()
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        recuerdo?.let { rc ->
            item {
                Spacer(Modifier.height(10.dp))
                Caja(Modifier.clickable { abrir(rc.carrete.id) }) {
                    Text("📅 ${rc.texto}", color = Amarillo, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${rc.carrete.titulo} · ${rc.carrete.fotos.size} fotos", color = Crema, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rc.carrete.fotos.take(4).forEach { f ->
                            Miniatura(Store.visible(rc.carrete, f), 300, Modifier.weight(1f).aspectRatio(2f / 3f))
                        }
                        repeat(4 - rc.carrete.fotos.take(4).size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        item { Seccion("En la cámara") }
        items(enCamara, key = { it.id }) { c ->
            Caja {
                Text("${c.titulo} · ${c.tipo.nombre}", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "${c.fotos.size} de ${Config.FOTOS_POR_CARRETE} fotos hechas. " +
                        "No verás ninguna hasta que lo termines y se revele.",
                    color = Crema.copy(alpha = 0.7f), fontSize = 14.sp,
                )
            }
        }

        if (revelando.isNotEmpty()) item { Seccion("Revelando") }
        items(revelando, key = { it.id }) { c ->
            val total = (c.listoEn - c.enviadoEn).coerceAtLeast(1)
            val progreso = ((ahora - c.enviadoEn).toFloat() / total).coerceIn(0f, 1f)
            var cambiar by remember { mutableStateOf(false) }
            Caja {
                Text("${c.titulo} · ${c.fotos.size} fotos", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                val enCubeta = cubeta?.takeIf { it.first == c.id }
                Text(
                    if (enCubeta != null) "En la cubeta: foto ${enCubeta.second + 1} de ${c.fotos.size}…"
                    else "Listo el ${fechaHora(c.listoEn)} (${quedan(c.listoEn - ahora)})",
                    color = Crema.copy(alpha = 0.7f), fontSize = 14.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Revelado ${c.revelado.nombre.lowercase()}", color = Crema.copy(alpha = 0.55f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Box {
                        Text("Cambiar", color = Amarillo, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { cambiar = true }.padding(8.dp))
                        DropdownMenu(cambiar, { cambiar = false }) {
                            Revelado.entries.forEach { rv ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("${rv.nombre} · ${horasTexto(rv.horas)}",
                                                fontWeight = if (rv == c.revelado) FontWeight.Bold else FontWeight.Normal)
                                            Text(rv.descripcion, fontSize = 12.sp)
                                        }
                                    },
                                    onClick = { cambiar = false; Store.cambiarRevelado(c.id, rv) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progreso },
                    modifier = Modifier.fillMaxWidth(),
                    color = LuzRoja,
                    trackColor = Color(0xFF3A1E1E),
                )
            }
        }

        item { Seccion("Revelados") }
        if (revelados.isEmpty()) item {
            Text(
                "Todavía no hay fotos reveladas. Termina un carrete y espera ${Config.HORAS_REVELADO} horas.",
                color = Crema.copy(alpha = 0.5f), fontSize = 14.sp, modifier = Modifier.padding(4.dp),
            )
        }
        items(revelados, key = { it.id }) { c ->
            Caja(Modifier.clickable { abrir(c.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.titulo, color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (!c.visto) Text("NUEVO", color = Oscuro, fontSize = 11.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.background(Amarillo, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                Text("${c.tipo.nombre} · ${c.fotos.size} fotos · revelado el ${fechaHora(c.listoEn)}", color = Crema.copy(alpha = 0.7f), fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                if (c.visto) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        c.fotos.take(4).forEach { f ->
                            Miniatura(Store.visible(c, f), 300, Modifier.weight(1f).aspectRatio(2f / 3f))
                        }
                        repeat(4 - c.fotos.take(4).size) { Spacer(Modifier.weight(1f)) }
                    }
                } else {
                    Text("Toca para abrir el sobre ✉", color = Amarillo, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Text(
                "Las fotos reveladas también se guardan en la galería, en Pictures/${Config.CARPETA_GALERIA}.",
                color = Crema.copy(alpha = 0.4f), fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 20.dp, horizontal = 4.dp),
            )
        }
    }
}

/**
 * Cuadrícula de fotos (archivo, favorita, restaurada). Manteniendo pulsada una se empieza
 * a elegir varias ([elegidas] con sus posiciones); mientras se elige, tocar marca o desmarca.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CuadriculaFotos(
    fotos: List<Triple<File, Boolean, Boolean>>,
    elegidas: Set<Int> = emptySet(),
    elegir: ((Int) -> Unit)? = null,
    abrir: (Int) -> Unit,
) {
    LazyVerticalGrid(
        GridCells.Fixed(3),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(fotos) { i, (archivo, fav, _) ->
            Box {
                val eligiendo = elegidas.isNotEmpty()
                Miniatura(
                    archivo, 360,
                    Modifier.aspectRatio(2f / 3f).combinedClickable(
                        onClick = { if (eligiendo && elegir != null) elegir(i) else abrir(i) },
                        onLongClick = elegir?.let { { it(i) } },
                    ),
                )
                if (fav) Text("★", color = Amarillo, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
                if (eligiendo) {
                    val si = i in elegidas
                    if (si) Box(Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).border(3.dp, Amarillo, RoundedCornerShape(4.dp)))
                    Box(
                        Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
                            .background(if (si) Amarillo else Color.Black.copy(alpha = 0.4f))
                            .border(2.dp, if (si) Amarillo else Crema, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (si) Text("✓", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Black) }
                }
            }
        }
    }
}

fun quedan(ms: Long): String {
    if (ms <= 0) return "a punto"
    val min = ms / 60_000
    val h = min / 60
    return if (h > 0) "quedan $h h ${min % 60} min" else "quedan ${min.coerceAtLeast(1)} min"
}

@Composable
private fun Caja(modifier: Modifier = Modifier, contenido: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Tarjeta)
            .then(modifier)
            .padding(16.dp)
    ) { contenido() }
}

@Composable
fun Miniatura(archivo: File, anchoPx: Int, modifier: Modifier, escala: ContentScale = ContentScale.Crop) {
    val bmp by produceState<ImageBitmap?>(null, archivo, anchoPx) {
        value = withContext(Dispatchers.IO) { decodificar(archivo, anchoPx) }
    }
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF0A0505))) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = escala) }
    }
}

private fun decodificar(f: File, anchoPx: Int): ImageBitmap? {
    if (!f.exists()) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    var muestra = 1
    while (minOf(o.outWidth, o.outHeight) / (muestra * 2) >= anchoPx) muestra *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = muestra })
        ?.asImageBitmap()
}
