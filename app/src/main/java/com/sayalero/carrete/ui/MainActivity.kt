package com.sayalero.carrete.ui

import android.Manifest
import android.content.Intent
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.sayalero.carrete.work.Lab
import kotlinx.coroutines.launch

sealed interface Pantalla {
    data object Camara : Pantalla
    data object Laboratorio : Pantalla
    data class Album(val id: Long) : Pantalla
    data class Visor(val id: Long, val indice: Int) : Pantalla
}

class MainActivity : ComponentActivity() {
    private val abrirLab = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        abrirLab.value = intent.getBooleanExtra(Lab.EXTRA_ABRIR_LAB, false)
        setContent { App(abrirLab) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(Lab.EXTRA_ABRIR_LAB, false)) abrirLab.value = true
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { Lab.revelarAtrasados(applicationContext) }
    }
}

@Composable
private fun App(abrirLab: MutableState<Boolean>) {
    val ctx = LocalContext.current
    var pantalla by remember { mutableStateOf<Pantalla>(Pantalla.Camara) }
    var hayCamara by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hayCamara = it[Manifest.permission.CAMERA] == true || hayCamara
    }
    LaunchedEffect(Unit) {
        pedir.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.POST_NOTIFICATIONS))
    }
    LaunchedEffect(abrirLab.value) {
        if (abrirLab.value) {
            pantalla = Pantalla.Laboratorio
            abrirLab.value = false
        }
    }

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
            pedirPermiso = { pedir.launch(arrayOf(Manifest.permission.CAMERA)) },
            abrirLab = { pantalla = Pantalla.Laboratorio },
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
