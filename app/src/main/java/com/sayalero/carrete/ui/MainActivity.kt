package com.sayalero.carrete.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.sayalero.carrete.data.RefFoto
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.launch

sealed interface Pantalla {
    data object Camara : Pantalla
    data object Laboratorio : Pantalla
    /** [desde]: a dónde volver (al laboratorio, o a la cámara si se entró espiando). */
    data class Album(val id: Long, val desde: Pantalla = Laboratorio) : Pantalla
    data class Visor(val refs: List<RefFoto>, val indice: Int, val desde: Pantalla) : Pantalla
    data class Diapositivas(val id: Long, val desde: Pantalla) : Pantalla
    data class Editor(val ref: RefFoto, val desde: Pantalla) : Pantalla
    data class Recortes(val refs: List<RefFoto>, val titulo: String, val desde: Pantalla) : Pantalla
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }

    override fun onResume() {
        super.onResume()
        // Al volver a la app: ¿ha llegado ya la hora de revelar algún carrete?
        lifecycleScope.launch { Lab.comprobar(applicationContext) }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    var pantalla by remember { mutableStateOf<Pantalla>(Pantalla.Camara) }
    var hayCamara by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hayCamara = it || hayCamara
    }
    LaunchedEffect(Unit) { if (!hayCamara) pedir.launch(Manifest.permission.CAMERA) }

    var pestana by remember { mutableStateOf(PestanaLab.CARRETES) }
    var recientes by remember { mutableStateOf(true) }

    fun atras(p: Pantalla): Pantalla = when (p) {
        is Pantalla.Visor -> p.desde
        is Pantalla.Diapositivas -> p.desde
        is Pantalla.Editor -> p.desde
        is Pantalla.Recortes -> p.desde
        is Pantalla.Album -> p.desde
        else -> Pantalla.Camara
    }

    BackHandler(enabled = pantalla != Pantalla.Camara) { pantalla = atras(pantalla) }

    when (val p = pantalla) {
        Pantalla.Camara -> CamaraScreen(
            hayPermiso = hayCamara,
            pedirPermiso = { pedir.launch(Manifest.permission.CAMERA) },
            abrirLab = { pantalla = Pantalla.Laboratorio },
            espiar = { pantalla = Pantalla.Album(it, desde = Pantalla.Camara) },
            abrirCarrete = { pantalla = Pantalla.Album(it, desde = Pantalla.Camara) },
        )
        Pantalla.Laboratorio -> LabScreen(
            pestana = pestana,
            cambiarPestana = { pestana = it },
            recientesPrimero = recientes,
            cambiarOrden = { recientes = it },
            volver = { pantalla = Pantalla.Camara },
            abrirCarrete = { pantalla = Pantalla.Album(it) },
            abrirFoto = { refs, i -> pantalla = Pantalla.Visor(refs, i, Pantalla.Laboratorio) },
            abrirPagina = { refs, t -> pantalla = Pantalla.Recortes(refs, t, Pantalla.Laboratorio) },
        )
        is Pantalla.Album -> AlbumScreen(
            id = p.id,
            volver = { pantalla = p.desde },
            abrirFoto = { refs, i -> pantalla = Pantalla.Visor(refs, i, p) },
            diapositivas = { pantalla = Pantalla.Diapositivas(p.id, p) },
            abrirPagina = { refs, t -> pantalla = Pantalla.Recortes(refs, t, p) },
        )
        is Pantalla.Visor -> VisorScreen(
            p.refs, p.indice,
            volver = { pantalla = p.desde },
            retocar = { ref, i -> pantalla = Pantalla.Editor(ref, p.copy(indice = i)) },
        )
        is Pantalla.Editor -> EditorScreen(p.ref, volver = { pantalla = p.desde })
        is Pantalla.Recortes -> RecortesScreen(p.refs, p.titulo, volver = { pantalla = p.desde })
        is Pantalla.Diapositivas -> DiapositivasScreen(p.id, volver = { pantalla = p.desde })
    }
}
