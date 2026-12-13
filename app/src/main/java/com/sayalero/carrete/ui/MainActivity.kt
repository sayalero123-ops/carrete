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
import com.sayalero.carrete.lab.Lab
import kotlinx.coroutines.launch

sealed interface Pantalla {
    data object Camara : Pantalla
    data object Laboratorio : Pantalla
    data class Album(val id: Long) : Pantalla
    data class Visor(val id: Long, val indice: Int) : Pantalla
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

    BackHandler(enabled = pantalla != Pantalla.Camara) {
        pantalla = when (val p = pantalla) {
            is Pantalla.Visor -> Pantalla.Album(p.id)
            is Pantalla.Album -> Pantalla.Laboratorio
            else -> Pantalla.Camara
        }
    }

    when (val p = pantalla) {
        Pantalla.Camara -> CamaraScreen(
            hayPermiso = hayCamara,
            pedirPermiso = { pedir.launch(Manifest.permission.CAMERA) },
            abrirLab = { pantalla = Pantalla.Laboratorio },
            espiar = { pantalla = Pantalla.Album(it) },
        )
        Pantalla.Laboratorio -> LabScreen(
            volver = { pantalla = Pantalla.Camara },
            abrir = { pantalla = Pantalla.Album(it) },
        )
        is Pantalla.Album -> AlbumScreen(
            id = p.id,
            volver = { pantalla = Pantalla.Laboratorio },
            abrirFoto = { pantalla = Pantalla.Visor(p.id, it) },
        )
        is Pantalla.Visor -> VisorScreen(p.id, p.indice, volver = { pantalla = Pantalla.Album(p.id) })
    }
}
