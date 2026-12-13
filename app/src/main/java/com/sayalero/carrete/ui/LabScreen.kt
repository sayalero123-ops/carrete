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
) {
    val ctx = LocalContext.current
    val carretes by Store.carretes.collectAsState()

    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            ahora = System.currentTimeMillis()
            Lab.comprobar(ctx.applicationContext) // compara la hora actual con la de revelado
            delay(30_000)
        }
    }

    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra("Laboratorio", volver)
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
                CuadriculaFotos(reveladas.map { (c, f) -> Triple(Store.visible(c, f), f.favorita, f.restaurada) }) {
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

    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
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
            Caja {
                Text("${c.titulo} · ${c.fotos.size} fotos", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Listo el ${fechaHora(c.listoEn)} (${quedan(c.listoEn - ahora)})", color = Crema.copy(alpha = 0.7f), fontSize = 14.sp)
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

/** Cuadrícula de fotos (archivo, favorita, restaurada). */
@Composable
fun CuadriculaFotos(fotos: List<Triple<File, Boolean, Boolean>>, abrir: (Int) -> Unit) {
    LazyVerticalGrid(
        GridCells.Fixed(3),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(fotos) { i, (archivo, fav, _) ->
            Box {
                Miniatura(archivo, 360, Modifier.aspectRatio(2f / 3f).clickable { abrir(i) })
                if (fav) Text("★", color = Amarillo, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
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
