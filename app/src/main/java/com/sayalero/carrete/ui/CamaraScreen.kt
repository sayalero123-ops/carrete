package com.sayalero.carrete.ui

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.sayalero.carrete.data.TipoCarrete
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.sayalero.carrete.data.Revelado
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sayalero.carrete.Config
import com.sayalero.carrete.data.Carrete
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Foto
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.film.FilmLab
import com.sayalero.carrete.lab.Cola
import com.sayalero.carrete.film.Toma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Amarillo = Color(0xFFF2C200)
val AmarilloOscuro = Color(0xFFD9A800)
val Negro = Color(0xFF161616)
val NegroPlastico = Color(0xFF1E1E1E)
val Rojo = Color(0xFFD62828)
val Crema = Color(0xFFF5ECD7)

private enum class Flash { APAGADO, CARGANDO, LISTO }

private const val CARGA_FLASH_MS = 2200

@Composable
fun CamaraScreen(
    hayPermiso: Boolean,
    pedirPermiso: () -> Unit,
    abrirLab: () -> Unit,
    espiar: (Long) -> Unit,
    abrirCarrete: (Long) -> Unit,
) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val carretes by Store.carretes.collectAsState()
    val actual = carretes.firstOrNull { it.estado == Estado.EN_CAMARA }
    val extraHoy by Store.extraHoy.collectAsState()
    val fotosHoy = remember(carretes) { Store.fotosHoy() }
    val limiteHoy = remember(carretes, extraHoy) { Store.limiteHoy() }
    // Fotos hechas que aún se están procesando: cuentan ya para el contador y el límite.
    val pendientes by Cola.pendientes.collectAsState()
    val sinFotosHoy = fotosHoy + pendientes >= limiteHoy
    var secreto by remember { mutableStateOf(false) }
    var panelSecreto by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    BackHandler(enabled = secreto) { secreto = false }
    val sinAvanzar by Store.sinAvanzar.collectAsState()
    val conLugar by Store.conLugar.collectAsState()
    var recuerdo by remember { mutableStateOf<Recuerdo?>(null) }
    LaunchedEffect(carretes.size) { recuerdo = if (recuerdoCerradoHoy()) null else recuerdoDeHoy(carretes) }
    val enLab = carretes.count { it.estado == Estado.REVELANDO }

    val tipo = actual?.tipo ?: TipoCarrete.COLOR_400
    val cuerpo = colorCuerpo(tipo)
    var selfie by remember { mutableStateOf(false) }
    var flashPantalla by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(Flash.APAGADO) }
    var ocupado by remember { mutableStateOf(false) }
    var enviado by remember { mutableStateOf<Carrete?>(null) }
    val destello = remember { Animatable(0f) }
    var destelloBlanco by remember { mutableStateOf(false) }

    val sonidos = remember { Sonidos() }
    DisposableEffect(Unit) { onDispose { sonidos.liberar() } }

    val medidor = remember { Medidor(ctx) }
    DisposableEffect(Unit) {
        medidor.iniciar()
        onDispose { medidor.parar() }
    }

    // Lugar (solo si está activado y hay permiso).
    val lugar = remember { Lugar(ctx) }
    val pedirLugar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Store.ponerConLugar(ok)
        if (!ok) Toast.makeText(ctx, "Sin permiso no se puede guardar el lugar", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(conLugar) {
        if (conLugar) lugar.iniciar()
        onDispose { lugar.parar() }
    }

    // Aviso de "ya está revelado" (Android 13+ pide permiso para notificaciones).
    val pedirAvisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Avisos de la cámara: piloto, vibración al aparecer y pitido si disparas igual.
    var aviso by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(flash, selfie) {
        var anterior: String? = null
        while (true) {
            val luz = FilmLab.pocaLuz(medidor.ev100()) && flash != Flash.LISTO
            val cerca = FilmLab.demasiadoCerca(medidor.distanciaM())
            val nuevo = when {
                cerca -> "DEMASIADO CERCA"
                luz -> "POCA LUZ · PON EL FLASH"
                else -> null
            }
            if (nuevo != null && nuevo != anterior) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            anterior = nuevo
            aviso = nuevo
            delay(400)
        }
    }

    val selector = remember {
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
    }
    val captura = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(selector)
            .build()
    }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    if (hayPermiso) {
        LaunchedEffect(selfie) {
            val proveedor = suspendCancellableCoroutine { cont ->
                val futuro = ProcessCameraProvider.getInstance(ctx)
                futuro.addListener({ cont.resume(futuro.get()) }, ContextCompat.getMainExecutor(ctx))
            }
            val preview = Preview.Builder().setResolutionSelector(selector)
                .also { medidor.conectar(it) }.build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            proveedor.unbindAll()
            runCatching {
                val lado = if (selfie) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val camara = proveedor.bindToLifecycle(owner, lado, preview, captura)
                medidor.configurar(camara.cameraInfo)
            }.onFailure {
                Toast.makeText(ctx, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show()
                if (selfie) selfie = false
            }
        }
    }

    // La pantalla está fija en vertical; esto hace que las fotos en horizontal salgan bien giradas.
    DisposableEffect(Unit) {
        val l = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                captura.targetRotation = when (o) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        l.enable()
        onDispose { l.disable() }
    }

    fun cargarFlash() {
        when (flash) {
            Flash.CARGANDO -> return
            Flash.LISTO -> flash = Flash.APAGADO
            Flash.APAGADO -> {
                flash = Flash.CARGANDO
                sonidos.cargaFlash(CARGA_FLASH_MS)
                scope.launch {
                    delay(CARGA_FLASH_MS.toLong())
                    if (flash == Flash.CARGANDO) flash = Flash.LISTO
                }
            }
        }
    }

    fun disparar() {
        if (!hayPermiso || ocupado || sinFotosHoy || flash == Flash.CARGANDO || sinAvanzar) return
        ocupado = true
        if (aviso != null) sonidos.aviso()
        // Después de cada foto hay que pasar el carrete con la rueda (menos en la última).
        val ultima = (actual?.restantes ?: Config.FOTOS_POR_CARRETE) - pendientes <= 1
        if (!ultima) Store.ponerSinAvanzar(true)
        val conSitio = conLugar
        val conFlash = flash == Flash.LISTO
        if (conFlash) flash = Flash.APAGADO
        sonidos.disparo()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        destelloBlanco = conFlash
        scope.launch {
            destello.snapTo(1f)
            destello.animateTo(0f, tween(if (conFlash) 500 else 260))
        }
        // Lo que importa para que la foto salga bien o mal, medido justo al pulsar
        // (antes de que el flash cambie la medición de la vista previa).
        val pulsado = medidor.ahora()
        val rotacion = captura.targetRotation
        val ev = medidor.ev100()
        val distancia = medidor.distanciaM()
        val esSelfie = selfie
        // En selfie no hay flash delante: la pantalla se pone blanca y a tope de brillo.
        val conPantalla = conFlash && esSelfie
        captura.flashMode = if (conFlash && !esSelfie) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        if (conPantalla) {
            flashPantalla = true
            brilloMaximo(ctx, true)
        }
        fun apagarPantalla() {
            if (conPantalla) {
                flashPantalla = false
                brilloMaximo(ctx, false)
            }
        }
        scope.launch {
        if (conPantalla) delay(250) // que la pantalla llegue a blanco antes de disparar
        captura.takePicture(
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    apagarPantalla()
                    Cola.apuntar()
                    Cola.scope.launch {
                        // Espera a tener el movimiento de justo después de pulsar.
                        val falta = (pulsado + 300_000_000L - medidor.ahora()) / 1_000_000L
                        if (falta > 0) delay(falta)
                        val (tx, ty) = medidor.temblor(pulsado, rotacion)
                        val rot = image.imageInfo.rotationDegrees
                        val bmp = runCatching { image.use { it.toBitmap() } }
                        // El lugar se busca aquí, en segundo plano: no hace esperar al disparador.
                        val sitio = if (conSitio) runCatching { lugar.paraFoto() }.getOrNull() else null
                        // Ya se puede hacer la siguiente (como pasar el carrete con la ruedecita).
                        withContext(Dispatchers.Main) { ocupado = false }
                        val resultado = Cola.procesar {
                            runCatching {
                                val ahora = System.currentTimeMillis()
                                val c = Store.enCamara()
                                val nombre = "%02d_%d.jpg".format(c.fotos.size + 1, ahora)
                                val nombreLimpia = "%02d_%d_limpia.jpg".format(c.fotos.size + 1, ahora)
                                val toma = Toma(
                                    hechaEn = ahora,
                                    flash = conFlash,
                                    ev100 = ev,
                                    distanciaM = distancia,
                                    temblorX = tx,
                                    temblorY = ty,
                                    indice = c.fotos.size,
                                    total = Config.FOTOS_POR_CARRETE,
                                    carreteId = c.id,
                                    tipo = c.tipo,
                                )
                                val hayLimpia = FilmLab.procesar(
                                    bmp.getOrThrow(), rot, toma, File(Store.dir(c), nombre), File(Store.dir(c), nombreLimpia),
                                )
                                Store.anadirFoto(
                                    Foto(
                                        nombre, ahora, conFlash, limpia = if (hayLimpia) nombreLimpia else null, selfie = esSelfie,
                                        lat = sitio?.latitude, lon = sitio?.longitude,
                                    )
                                )
                            }
                        }
                        withContext(Dispatchers.Main) {
                            resultado.onSuccess { lleno ->
                                if (lleno != null) enviado = lleno
                            }.onFailure {
                                Toast.makeText(ctx, "La foto se ha velado: ${it.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    apagarPantalla()
                    ocupado = false
                    Toast.makeText(ctx, "No se pudo hacer la foto", Toast.LENGTH_SHORT).show()
                }
            },
        )
        }
    }

    // ---------------- Cuerpo de la cámara ----------------
    Box(
        Modifier
            .fillMaxSize()
            .background(cuerpo)
            .codigoSecreto {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                secreto = true
            }
            .cerrarAlTocarFuera(secreto, { panelSecreto }) { secreto = false }
    ) {
        Rayas(Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Cabecera(
                tipo = tipo,
                sePuedeCambiar = actual?.fotos?.isEmpty() == true,
                elegir = { Store.elegirTipo(it) },
                selfie = selfie,
                cambiarSelfie = { if (!ocupado) selfie = !selfie },
                conLugar = conLugar,
                cambiarLugar = {
                    when {
                        conLugar -> Store.ponerConLugar(false)
                        lugar.permitido() -> Store.ponerConLugar(true)
                        else -> pedirLugar.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                },
            )
            recuerdo?.let { rc ->
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Negro)
                        .clickable { cerrarRecuerdoHoy(); abrirCarrete(rc.carrete.id) }
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "📅 ${rc.texto}: ${rc.carrete.titulo} ›",
                        color = Amarillo, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                    Text("✕", color = Crema.copy(alpha = 0.6f), fontSize = 16.sp,
                        modifier = Modifier.clickable { cerrarRecuerdoHoy(); recuerdo = null }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
            Spacer(Modifier.height(12.dp))

            // Panel de plástico negro con el visor.
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(10.dp, RoundedCornerShape(30.dp))
                    .background(NegroPlastico, RoundedCornerShape(30.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    VentanaFlash(flash)
                    RuedaAvance(
                        pendiente = sinAvanzar,
                        clic = {
                            sonidos.clic()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        avanzada = {
                            Store.ponerSinAvanzar(false)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                    )
                    Contador(
                        ((actual?.restantes ?: Config.FOTOS_POR_CARRETE) - pendientes + (if (sinAvanzar) 1 else 0))
                            .coerceIn(0, Config.FOTOS_POR_CARRETE)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth(0.74f), contentAlignment = Alignment.Center) {
                    Visor(
                        previewView = previewView,
                        hayPermiso = hayPermiso,
                        pedirPermiso = pedirPermiso,
                        destello = destello.value,
                        blanco = destelloBlanco,
                    )
                }
                Piloto(aviso)
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BotonFlash(flash, ::cargarFlash)
                Obturador(habilitado = hayPermiso && !sinFotosHoy && !ocupado && !sinAvanzar, onClick = ::disparar)
                BotonLab(enLab, abrirLab)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (sinFotosHoy) "Ya has hecho las $limiteHoy fotos de hoy. Vuelve mañana."
                else if (sinAvanzar && !ocupado) "Pasa el carrete con la rueda para la siguiente"
                else "Hoy: ${fotosHoy + pendientes} de $limiteHoy fotos",
                color = Negro,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(cuerpo, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }

    // Flash de pantalla para los selfies.
    if (flashPantalla) Box(Modifier.fillMaxSize().background(Color.White))

    if (secreto) {
        // Velo sin toques: lo de debajo sigue funcionando (un toque fuera cierra el menú y pasa).
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            MenuSecreto(
                cerrar = { secreto = false },
                espiar = espiar,
                modifier = Modifier.onGloballyPositioned { panelSecreto = it.boundsInRoot() },
            )
        }
    }

    enviado?.let { c ->
        LaunchedEffect(c.id) {
            if (android.os.Build.VERSION.SDK_INT >= 33 && !com.sayalero.carrete.lab.Avisos.permitido(ctx)) {
                pedirAvisos.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        AlertDialog(
            onDismissRequest = { enviado = null },
            confirmButton = { TextButton(onClick = { enviado = null }) { Text("Normal (24 h)") } },
            title = { Text("¡Carrete terminado!") },
            text = {
                Column {
                    Text(
                        "Has gastado las ${c.fotos.size} fotos del carrete nº ${c.numero} y ya está en el laboratorio. " +
                            "¿Cómo quieres que lo revelen?"
                    )
                    Spacer(Modifier.height(12.dp))
                    Revelado.entries.forEach { rv ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    Store.cambiarRevelado(c.id, rv)?.let {
                                        Toast.makeText(ctx, "Listo el ${fechaHora(it.listoEn)}", Toast.LENGTH_LONG).show()
                                    }
                                    enviado = null
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text("${rv.nombre} · ${horasTexto(rv.horas)}", fontWeight = FontWeight.Bold)
                            Text(rv.descripcion, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Te avisaremos cuando esté listo. Ya tienes un carrete nuevo en la cámara.", fontSize = 13.sp)
                }
            },
        )
    }
}

fun horasTexto(h: Long) = when {
    h < 24 -> "$h h"
    h == 24L -> "24 h"
    h == 24L * 7 -> "1 semana"
    else -> "${h / 24} días"
}

/**
 * Cierra algo al tocar fuera de [zona] sin quedarse el toque: el botón que haya debajo
 * también se entera (por eso no hace falta un segundo toque).
 */
private fun Modifier.cerrarAlTocarFuera(
    activo: Boolean, zona: () -> androidx.compose.ui.geometry.Rect?, cerrar: () -> Unit,
) = pointerInput(activo) {
    if (!activo) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val z = zona()
        if (z != null && !z.contains(down.position)) cerrar()
    }
}

fun fechaHora(ms: Long): String =
    DateTimeFormatter.ofPattern("EEEE d 'a las' HH:mm", Locale.forLanguageTag("es-ES"))
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** Color del cartón según el carrete que lleva dentro. */
fun colorCuerpo(t: TipoCarrete) = when (t) {
    TipoCarrete.COLOR_400 -> Amarillo
    TipoCarrete.BN_400 -> Color(0xFFC9C9C4)
    TipoCarrete.COLOR_800 -> Color(0xFF3FA66A)
    TipoCarrete.CADUCADO -> Color(0xFFC8A55A)
    TipoCarrete.VERANO -> Color(0xFFFF9E57)
    TipoCarrete.FRIO -> Color(0xFF8EC5E8)
    TipoCarrete.CINE -> Color(0xFFB79CE0)
}

/** Pone el brillo de la pantalla al máximo (flash de selfie) o lo devuelve a lo normal. */
private fun brilloMaximo(ctx: Context, si: Boolean) {
    val act = ctx as? Activity ?: return
    act.window.attributes = act.window.attributes.apply {
        screenBrightness = if (si) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
}

@Composable
private fun Cabecera(
    tipo: TipoCarrete, sePuedeCambiar: Boolean, elegir: (TipoCarrete) -> Unit,
    selfie: Boolean, cambiarSelfie: () -> Unit, conLugar: Boolean, cambiarLugar: () -> Unit,
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "CARRETE",
                color = Negro,
                fontSize = 40.sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                letterSpacing = (-1).sp,
            )
            Text(
                "${tipo.nombre.uppercase()} · ${Config.FOTOS_POR_CARRETE} EXP",
                color = Negro,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
            )
        }
        Interruptor(if (selfie) "◐" else "◑", selfie, cambiarSelfie)
        Spacer(Modifier.width(8.dp))
        Interruptor("📍", conLugar, cambiarLugar)
        Spacer(Modifier.width(10.dp))
        Box {
            Box(
                Modifier
                    .background(Rojo, RoundedCornerShape(6.dp))
                    .clickable {
                        if (sePuedeCambiar) menu = true
                        else Toast.makeText(ctx, "El tipo de carrete se elige al estrenar uno nuevo", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(tipo.etiqueta, color = Crema, fontWeight = FontWeight.Black, fontSize = 15.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
            }
            DropdownMenu(menu, { menu = false }) {
                Text("¿Qué carrete metes?", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                val revelados = Store.carretesRevelados()
                TipoCarrete.entries.forEach { t ->
                    val libre = revelados >= t.desbloqueo
                    val faltan = t.desbloqueo - revelados
                    DropdownMenuItem(
                        enabled = libre,
                        text = {
                            Column {
                                Text(
                                    (if (libre) "" else "🔒 ") + t.nombre,
                                    fontWeight = if (t == tipo) FontWeight.Bold else FontWeight.Normal,
                                )
                                Text(
                                    if (libre) t.descripcion
                                    else "Se desbloquea al revelar $faltan carrete${if (faltan > 1) "s" else ""} más",
                                    fontSize = 12.sp,
                                )
                            }
                        },
                        onClick = { elegir(t); menu = false },
                    )
                }
            }
        }
    }
}

/** Franjas diagonales negras en la parte de abajo del cartón. */
@Composable
private fun Rayas(modifier: Modifier) {
    Canvas(modifier) {
        val alto = size.height * 0.30f
        val y0 = size.height - alto
        val ancho = 26.dp.toPx()
        var x = -alto
        while (x < size.width + alto) {
            val p = Path().apply {
                moveTo(x, size.height)
                lineTo(x + ancho, size.height)
                lineTo(x + ancho + alto, y0)
                lineTo(x + alto, y0)
                close()
            }
            drawPath(p, Negro.copy(alpha = 0.9f))
            x += ancho * 2.6f
        }
        drawRect(Rojo, Offset(0f, y0 - 6.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 6.dp.toPx()))
    }
}

@Composable
private fun VentanaFlash(flash: Flash) {
    val brilla = flash == Flash.LISTO
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 58.dp, height = 26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    Brush.verticalGradient(
                        if (brilla) listOf(Color.White, Color(0xFFFFF6C8))
                        else listOf(Color(0xFFBFC4C8), Color(0xFF8E9398))
                    )
                )
                .border(2.dp, Color(0xFF0A0A0A), RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.height(5.dp))
        Text(
            when (flash) {
                Flash.APAGADO -> "FLASH"
                Flash.CARGANDO -> "CARGANDO…"
                Flash.LISTO -> "LISTO"
            },
            color = if (brilla) Amarillo else Crema.copy(alpha = 0.6f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
    }
}

/**
 * Contador de fotos de rueda numerada, como el de las desechables: el número va pintado
 * en un disco que gira (los vecinos asoman por arriba y por abajo) y cambia al pasar el carrete.
 */
@Composable
private fun Contador(restantes: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 50.dp, height = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF050505), Color(0xFF2A2A2A), Color(0xFF050505))))
                .border(2.dp, Color(0xFF3A3A3A), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = restantes,
                transitionSpec = {
                    (slideInVertically(tween(420)) { -it } togetherWith slideOutVertically(tween(420)) { it })
                },
                label = "contador",
            ) { n ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (n < Config.FOTOS_POR_CARRETE) "${n + 1}" else "", color = Crema.copy(alpha = 0.25f), fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 10.sp)
                    Text(
                        n.toString(),
                        color = if (n <= 3) Color(0xFFFF6B4A) else Crema,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, lineHeight = 19.sp,
                    )
                    Text(if (n > 0) "${n - 1}" else "", color = Crema.copy(alpha = 0.25f), fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 10.sp)
                }
            }
            // Flechita que marca el número.
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height / 2
                val p = Path().apply { moveTo(0f, y - 5.dp.toPx()); lineTo(5.dp.toPx(), y); lineTo(0f, y + 5.dp.toPx()); close() }
                drawPath(p, Rojo)
            }
        }
        Spacer(Modifier.height(3.dp))
        Text("QUEDAN", color = Crema.copy(alpha = 0.6f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

/**
 * Rueda de avance: después de cada foto hay que girarla (deslizando hacia la izquierda)
 * hasta que haga tope. Hace clic-clic a cada diente.
 */
@Composable
private fun RuedaAvance(pendiente: Boolean, clic: () -> Unit, avanzada: () -> Unit) {
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val diente = with(dens) { 9.dp.toPx() }
    val recorrido = with(dens) { 150.dp.toPx() }
    var giro by remember { mutableStateOf(0f) }
    val pendienteActual by androidx.compose.runtime.rememberUpdatedState(pendiente)
    val parpadeo = androidx.compose.animation.core.rememberInfiniteTransition(label = "rueda")
    val brillo by parpadeo.animateFloat(
        0.35f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(600), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "brillo",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(width = 92.dp, height = 40.dp)
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    var hecho = 0f
                    var ultimoDiente = 0
                    detectHorizontalDragGestures(
                        onDragStart = { hecho = 0f; ultimoDiente = 0 },
                    ) { cambio, dx ->
                        cambio.consume()
                        if (!pendienteActual) {
                            // Con el carrete ya pasado, la rueda hace tope: apenas se mueve.
                            giro += dx * 0.05f
                            return@detectHorizontalDragGestures
                        }
                        if (dx >= 0f) return@detectHorizontalDragGestures // solo gira en un sentido
                        hecho += -dx
                        giro += dx
                        val d = (hecho / diente).toInt()
                        if (d > ultimoDiente) { ultimoDiente = d; clic() }
                        if (hecho >= recorrido) { hecho = 0f; ultimoDiente = 0; avanzada() }
                    }
                }
        ) {
            // Cilindro de plástico negro con estrías.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF050505), Color(0xFF3C3C3C), Color(0xFF2A2A2A), Color(0xFF050505))))
            val sep = diente
            var x = ((giro % sep) + sep) % sep - sep
            while (x < size.width + sep) {
                // Las estrías se ven más claras en el centro (es un cilindro visto de frente).
                val t = (x / size.width).coerceIn(0f, 1f)
                val alfa = 0.25f + 0.55f * (1f - kotlin.math.abs(t - 0.5f) * 2f)
                drawLine(Color.Black.copy(alpha = alfa), Offset(x, 3f), Offset(x, size.height - 3f), 2.5.dp.toPx())
                drawLine(Color.White.copy(alpha = alfa * 0.25f), Offset(x + 2.dp.toPx(), 3f), Offset(x + 2.dp.toPx(), size.height - 3f), 1.dp.toPx())
                x += sep
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            if (pendiente) "◀ PASA EL CARRETE" else "AVANCE",
            color = if (pendiente) Amarillo.copy(alpha = brillo) else Crema.copy(alpha = 0.45f),
            fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
        )
    }
}

/** Piloto rojo bajo el visor cuando la foto va a salir mal. */
@Composable
private fun Piloto(aviso: String?) {
    val parpadeo = androidx.compose.animation.core.rememberInfiniteTransition(label = "piloto")
    val a by parpadeo.animateFloat(
        0.25f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(380), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "a",
    )
    Row(Modifier.height(24.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(8.dp).background(
                if (aviso != null) Color(0xFFFF3B30).copy(alpha = a) else Color(0xFF3A1010), CircleShape,
            )
        )
        if (aviso != null) {
            Spacer(Modifier.width(6.dp))
            Text(aviso, color = Color(0xFFFF6B4A), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun Interruptor(icono: String, activo: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (activo) Negro else Color.Black.copy(alpha = 0.12f))
            .border(1.5.dp, Negro, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(icono, fontSize = 16.sp, color = if (activo) Amarillo else Negro)
    }
}

@Composable
private fun Visor(
    previewView: PreviewView,
    hayPermiso: Boolean,
    pedirPermiso: () -> Unit,
    destello: Float,
    blanco: Boolean,
) {
    // Mirilla pequeña, como en las desechables: no ves la foto, solo encuadras.
    Box(
        Modifier
            .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
            .border(7.dp, Color(0xFF050505), RoundedCornerShape(16.dp))
            .padding(7.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (hayPermiso) {
            AndroidView({ previewView }, Modifier.fillMaxSize())
        } else {
            Text(
                "La cámara necesita permiso.\nToca para darlo.",
                color = Crema,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(onClick = pedirPermiso).padding(16.dp),
            )
        }
        // Cristal del visor: viñeta oscura, reflejo y marcas de encuadre.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.75f),
                    center = center,
                    radius = size.maxDimension * 0.62f,
                )
            )
            drawRect(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    start = Offset.Zero,
                    end = Offset(size.width * 0.6f, size.height * 0.35f),
                )
            )
            val m = size.minDimension * 0.10f
            val l = size.minDimension * 0.10f
            val s = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            val c = Color.White.copy(alpha = 0.55f)
            for ((x, y, dx, dy) in listOf(
                listOf(m, m, 1f, 1f), listOf(size.width - m, m, -1f, 1f),
                listOf(m, size.height - m, 1f, -1f), listOf(size.width - m, size.height - m, -1f, -1f),
            )) {
                val p = Path().apply {
                    moveTo(x, y + l * dy); lineTo(x, y); lineTo(x + l * dx, y)
                }
                drawPath(p, c, style = s)
            }
            if (destello > 0f) drawRect(if (blanco) Color.White.copy(alpha = destello) else Color.Black.copy(alpha = destello))
        }
    }
}

@Composable
private fun BotonFlash(flash: Flash, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 76.dp, height = 44.dp)
                .shadow(4.dp, RoundedCornerShape(12.dp))
                .background(Negro, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text("⚡", fontSize = 22.sp, color = Amarillo)
            // Piloto: rojo parpadeando mientras carga, verde cuando está listo.
            val led = when (flash) {
                Flash.APAGADO -> Color(0xFF3A1010)
                Flash.CARGANDO -> Color(0xFFFF3B30)
                Flash.LISTO -> Color(0xFF39FF6A)
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset((-7).dp, 7.dp)
                    .size(8.dp)
                    .background(led, CircleShape)
            )
        }
        Spacer(Modifier.height(4.dp))
        Etiqueta("FLASH")
    }
}

@Composable
private fun Obturador(habilitado: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(96.dp)
            .shadow(8.dp, CircleShape)
            .background(Negro, CircleShape)
            .padding(9.dp)
            .background(if (habilitado) Rojo else Color(0xFF5A2A2A), CircleShape)
            .border(3.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
            .clickable(enabled = habilitado, onClick = onClick),
    )
}

@Composable
private fun BotonLab(enLab: Int, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 76.dp, height = 44.dp)
                .shadow(4.dp, RoundedCornerShape(12.dp))
                .background(Negro, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text("🎞", fontSize = 22.sp)
            if (enLab > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset((-4).dp, 4.dp)
                        .size(18.dp)
                        .background(Rojo, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("$enLab", color = Crema, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Etiqueta("FOTOS")
    }
}

@Composable
private fun Etiqueta(t: String) = Text(
    t,
    color = Negro,
    fontSize = 10.sp,
    fontWeight = FontWeight.Black,
    letterSpacing = 1.5.sp,
    modifier = Modifier
        .background(Amarillo, RoundedCornerShape(4.dp))
        .padding(horizontal = 6.dp, vertical = 1.dp),
)
