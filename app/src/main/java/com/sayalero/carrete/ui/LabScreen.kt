package com.sayalero.carrete.ui

import android.content.pm.ApplicationInfo
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.work.ExistingWorkPolicy
import com.sayalero.carrete.Config
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.work.Lab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Cuarto oscuro: fondo casi negro con luz roja de seguridad.
private val Oscuro = Color(0xFF140A0A)
private val Tarjeta = Color(0xFF241313)
private val LuzRoja = Color(0xFFE0483A)

@Composable
private fun Barra(titulo: String, volver: () -> Unit) {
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
        Text(titulo, color = Crema, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun Seccion(t: String) = Text(
    t.uppercase(),
    color = LuzRoja,
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 2.sp,
    modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LabScreen(volver: () -> Unit, abrir: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val carretes by Store.carretes.collectAsState()
    val depuracion = remember { ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            ahora = System.currentTimeMillis()
            Lab.revelarAtrasados(ctx.applicationContext)
            delay(30_000)
        }
    }

    val enCamara = carretes.filter { it.estado == Estado.EN_CAMARA }
    val revelando = carretes.filter { it.estado == Estado.REVELANDO }.sortedBy { it.listoEn }
    val revelados = carretes.filter { it.estado == Estado.REVELADO }.sortedByDescending { it.listoEn }

    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra("Laboratorio", volver)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            item { Seccion("En la cámara") }
            items(enCamara, key = { it.id }) { c ->
                Caja {
                    Text("Carrete nº ${c.numero}", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
                Caja(
                    Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = {
                            if (!depuracion) return@combinedClickable
                            // Solo en builds de prueba: revelar ya.
                            Store.adelantar(c.id)
                            Store.get(c.id)?.let { Lab.programar(ctx, it, ExistingWorkPolicy.REPLACE) }
                            scope.launch { Lab.revelarAtrasados(ctx.applicationContext) }
                            Toast.makeText(ctx, "Revelando ya (modo prueba)", Toast.LENGTH_SHORT).show()
                        },
                    )
                ) {
                    Text("Carrete nº ${c.numero} · ${c.fotos.size} fotos", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
                    Text("Carrete nº ${c.numero} · ${c.fotos.size} fotos", color = Crema, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Revelado el ${fechaHora(c.listoEn)}", color = Crema.copy(alpha = 0.7f), fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        c.fotos.take(4).forEach { f ->
                            Miniatura(Store.archivo(c, f), 300, Modifier.weight(1f).aspectRatio(2f / 3f))
                        }
                        repeat(4 - c.fotos.take(4).size) { Spacer(Modifier.weight(1f)) }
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
}

private fun quedan(ms: Long): String {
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

@Composable
fun AlbumScreen(id: Long, volver: () -> Unit, abrirFoto: (Int) -> Unit) {
    val carretes by Store.carretes.collectAsState()
    val c: Carrete = carretes.firstOrNull { it.id == id } ?: return
    Column(Modifier.fillMaxSize().background(Oscuro).statusBarsPadding().navigationBarsPadding()) {
        Barra("Carrete nº ${c.numero}", volver)
        LazyVerticalGrid(
            GridCells.Fixed(3),
            contentPadding = PaddingValues(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(c.fotos) { i, f ->
                Miniatura(
                    Store.archivo(c, f), 360,
                    Modifier.aspectRatio(2f / 3f).clickable { abrirFoto(i) },
                )
            }
        }
    }
}

@Composable
fun VisorScreen(id: Long, indice: Int, volver: () -> Unit) {
    val c = Store.get(id) ?: return
    val pager = rememberPagerState(initialPage = indice) { c.fotos.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            Miniatura(
                Store.archivo(c, c.fotos[i]), 1400,
                Modifier.fillMaxSize().padding(8.dp),
                escala = ContentScale.Fit,
            )
        }
        Row(
            Modifier.statusBarsPadding().fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹", color = Crema, fontSize = 34.sp,
                modifier = Modifier.clickable(onClick = volver).padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("${pager.currentPage + 1} / ${c.fotos.size}", color = Crema.copy(alpha = 0.8f))
        }
    }
}
