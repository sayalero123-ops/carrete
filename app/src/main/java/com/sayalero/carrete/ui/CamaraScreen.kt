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
import androidx.compose.animation.core.Animatable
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
        if (!hayPermiso || ocupado || sinFotosHoy || flash == Flash.CARGANDO) return
        ocupado = true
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
                                    Foto(nombre, ahora, conFlash, limpia = if (hayLimpia) nombreLimpia else null, selfie = esSelfie)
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
            )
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
                    Text(
                        if (selfie) "◐ SELFIE" else "◑ SELFIE",
                        color = if (selfie) Negro else Crema.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selfie) Amarillo else Color(0xFF2E2E2E))
                            .clickable(enabled = !ocupado) { selfie = !selfie }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Contador(((actual?.restantes ?: Config.FOTOS_POR_CARRETE) - pendientes).coerceAtLeast(0))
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
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BotonFlash(flash, ::cargarFlash)
                Obturador(habilitado = hayPermiso && !sinFotosHoy && !ocupado, onClick = ::disparar)
                BotonLab(enLab, abrirLab)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (sinFotosHoy) "Ya has hecho las $limiteHoy fotos de hoy. Vuelve mañana."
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

    if (secreto) MenuSecreto(cerrar = { secreto = false }, espiar = espiar)

    enviado?.let { c ->
        AlertDialog(
            onDismissRequest = { enviado = null },
            confirmButton = { TextButton(onClick = { enviado = null }) { Text("Vale") } },
            title = { Text("¡Carrete terminado!") },
            text = {
                Text(
                    "Has gastado las ${c.fotos.size} fotos del carrete nº ${c.numero}. " +
                        "Ya está en el laboratorio y estará revelado el ${fechaHora(c.listoEn)}. " +
                        "Abre la app a partir de esa hora para verlas.\n\nYa tienes un carrete nuevo en la cámara."
                )
            },
        )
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
}

/** Pone el brillo de la pantalla al máximo (flash de selfie) o lo devuelve a lo normal. */
private fun brilloMaximo(ctx: Context, si: Boolean) {
    val act = ctx as? Activity ?: return
    act.window.attributes = act.window.attributes.apply {
        screenBrightness = if (si) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
}

@Composable
private fun Cabecera(tipo: TipoCarrete, sePuedeCambiar: Boolean, elegir: (TipoCarrete) -> Unit) {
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
                TipoCarrete.entries.forEach { t ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(t.nombre, fontWeight = if (t == tipo) FontWeight.Bold else FontWeight.Normal)
                                Text(
                                    when (t) {
                                        TipoCarrete.COLOR_400 -> "El de siempre"
                                        TipoCarrete.BN_400 -> "Blanco y negro con contraste"
                                        TipoCarrete.COLOR_800 -> "Aguanta mejor la poca luz, más grano"
                                        TipoCarrete.CADUCADO -> "Colores raros y desvaídos, cada uno distinto"
                                    },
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
    Row(verticalAlignment = Alignment.CenterVertically) {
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
        Spacer(Modifier.width(10.dp))
        Text(
            when (flash) {
                Flash.APAGADO -> "FLASH"
                Flash.CARGANDO -> "CARGANDO…"
                Flash.LISTO -> "FLASH LISTO"
            },
            color = if (brilla) Amarillo else Crema.copy(alpha = 0.6f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun Contador(restantes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("QUEDAN", color = Crema.copy(alpha = 0.6f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(46.dp)
                .background(Color(0xFF0A0A0A), CircleShape)
                .border(3.dp, Color(0xFF3A3A3A), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                restantes.toString(),
                color = if (restantes <= 3) Color(0xFFFF6B4A) else Crema,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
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
