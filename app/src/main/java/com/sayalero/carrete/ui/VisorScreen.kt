package com.sayalero.carrete.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Foto
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.lab.Exportar
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.launch

private val PapelDorso = Color(0xFFF3EEE2)
private val Tinta = Color(0xFF1F2A5A)

@Composable
fun VisorScreen(refs: List<RefFoto>, indice: Int, volver: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val carretes by Store.carretes.collectAsState()
    val fotos = remember(carretes, refs) { refs.mapNotNull { Store.foto(it) } }
    if (fotos.isEmpty()) return
    val pager = rememberPagerState(initialPage = indice.coerceIn(0, fotos.size - 1)) { fotos.size }
    var girada by remember { mutableStateOf(false) }
    var menuCompartir by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }

    val (c, f) = fotos[pager.currentPage.coerceIn(0, fotos.size - 1)]
    val ref = RefFoto(c.id, f.archivo)
    val revelada = c.estado == Estado.REVELADO

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !girada) { i ->
            val (ci, fi) = fotos[i]
            FotoConDorso(ci, fi, girada = girada && i == pager.currentPage)
        }

        // Arriba: volver, número y título.
        Row(Modifier.statusBarsPadding().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", color = Crema, fontSize = 34.sp,
                modifier = Modifier.clickable(onClick = volver).padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(c.titulo, color = Crema.copy(alpha = 0.9f), fontSize = 15.sp, maxLines = 1)
                Text("${pager.currentPage + 1} / ${fotos.size}" + if (f.restaurada) " · copia limpia" else "",
                    color = Crema.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }

        // Abajo: acciones (solo en fotos reveladas).
        if (revelada) Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            aviso?.let {
                Text(it, color = Amarillo, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            Row(
                Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Boton(if (f.favorita) "★" else "☆", if (f.favorita) Amarillo else Crema) {
                    Store.cambiarFoto(ref) { it.copy(favorita = !it.favorita) }
                }
                Boton("↻ Dorso", Crema) { girada = !girada }
                Box {
                    Boton("⤴ Compartir", Crema) { menuCompartir = true }
                    DropdownMenu(menuCompartir, { menuCompartir = false }) {
                        DropdownMenuItem({ Text("Foto") }, onClick = {
                            menuCompartir = false; Exportar.compartirFoto(ctx, f)
                        })
                        DropdownMenuItem({ Text("Post de Instagram (4:5)") }, onClick = {
                            menuCompartir = false
                            aviso = "Preparando…"
                            scope.launch { Exportar.foto(ctx, c, f, Exportar.Formato.POST); aviso = null }
                        })
                        DropdownMenuItem({ Text("Historia (9:16)") }, onClick = {
                            menuCompartir = false
                            aviso = "Preparando…"
                            scope.launch { Exportar.foto(ctx, c, f, Exportar.Formato.HISTORIA); aviso = null }
                        })
                    }
                }
                // Solo aparece si la foto tiene copia limpia (le tocó algún defecto del carrete).
                if (f.limpia != null) {
                    Boton(if (f.restaurada) "↺ Original" else "✨ Restaurar", Amarillo) {
                        val limpia = !f.restaurada
                        scope.launch {
                            Lab.restaurar(ctx, ref, limpia)
                            aviso = if (limpia) "Foto restaurada sin defectos" else "Has vuelto a la original"
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Boton(texto: String, color: Color, onClick: () -> Unit) = Text(
    texto,
    color = color,
    fontSize = 15.sp,
    fontWeight = FontWeight.Bold,
    modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
)

/** La foto como copia de papel; al darle la vuelta se ve el dorso, donde se puede escribir. */
@Composable
private fun FotoConDorso(c: Carrete, f: Foto, girada: Boolean) {
    val angulo by animateFloatAsState(if (girada) 180f else 0f, tween(550), label = "giro")
    Box(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 90.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
                .graphicsLayer {
                    rotationY = angulo
                    cameraDistance = 16f * density
                }
                .shadow(10.dp)
                .background(if (angulo <= 90f) Color(0xFFF7F5EE) else PapelDorso)
        ) {
            if (angulo <= 90f) {
                Miniatura(Store.visible(c, f), 1400, Modifier.fillMaxSize().padding(6.dp), escala = ContentScale.Fit)
            } else {
                Dorso(c, f, Modifier.fillMaxSize().graphicsLayer { rotationY = 180f })
            }
        }
    }
}

@Composable
private fun Dorso(c: Carrete, f: Foto, modifier: Modifier) {
    val ref = RefFoto(c.id, f.archivo)
    var texto by remember(ref) { mutableStateOf(f.nota) }
    Column(modifier.padding(20.dp)) {
        // Sello del laboratorio, como en el dorso de las copias.
        Text(
            "LAB · ${c.tipo.nombre.uppercase()} · Nº ${c.numero}-${c.fotos.indexOf(f) + 1}",
            color = Color(0xFF9A8F7A), fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp,
        )
        Text(fechaHora(f.hechaEn), color = Color(0xFF9A8F7A), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(18.dp))
        BasicTextField(
            value = texto,
            onValueChange = {
                texto = it.take(400)
                Store.cambiarFoto(ref) { foto -> foto.copy(nota = texto) }
            },
            textStyle = TextStyle(color = Tinta, fontSize = 22.sp, fontFamily = FontFamily.Cursive, lineHeight = 30.sp),
            cursorBrush = SolidColor(Tinta),
            modifier = Modifier.fillMaxWidth().weight(1f),
            decorationBox = { campo ->
                Box {
                    if (texto.isEmpty()) {
                        Text("Escribe algo en el dorso…", color = Tinta.copy(alpha = 0.35f), fontSize = 22.sp, fontFamily = FontFamily.Cursive)
                    }
                    campo()
                }
            },
        )
        Row { Spacer(Modifier.width(1.dp)) }
    }
}
