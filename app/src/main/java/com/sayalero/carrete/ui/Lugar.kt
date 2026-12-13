package com.sayalero.carrete.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Dónde se hace la foto, de forma aproximada (zona, no la dirección exacta). Solo escucha
 * mientras la cámara está abierta y el lugar está activado.
 */
class Lugar(private val ctx: Context) : LocationListener {
    private val lm = ctx.getSystemService(LocationManager::class.java)
    @Volatile private var ultima: Location? = null
    private var escuchando = false

    fun permitido() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun proveedores(): List<String> {
        val todos = lm?.getProviders(true).orEmpty()
        val preferidos = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        return preferidos.filter { it in todos }
    }

    @SuppressLint("MissingPermission")
    fun iniciar() {
        if (escuchando || lm == null || !permitido()) return
        proveedores().forEach { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { if (mejor(it)) ultima = it }
        }
        proveedores().firstOrNull { it != LocationManager.PASSIVE_PROVIDER }?.let { p ->
            runCatching {
                if (Build.VERSION.SDK_INT >= 31) {
                    val req = android.location.LocationRequest.Builder(30_000L)
                        .setQuality(android.location.LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                        .setMinUpdateDistanceMeters(50f).build()
                    lm.requestLocationUpdates(p, req, ctx.mainExecutor, this)
                } else {
                    lm.requestLocationUpdates(p, 30_000L, 50f, this, Looper.getMainLooper())
                }
            }
            escuchando = true
        }
    }

    /**
     * La posición para una foto: la última si es reciente y, si no, se pide una al
     * momento (como mucho [esperaMs]; si no llega, la foto se queda sin lugar).
     */
    @SuppressLint("MissingPermission")
    suspend fun paraFoto(esperaMs: Long = 6_000): Location? {
        ahora()?.let { return it }
        if (lm == null || !permitido() || Build.VERSION.SDK_INT < 30) return null
        val p = proveedores().firstOrNull { it != LocationManager.PASSIVE_PROVIDER } ?: return null
        return withTimeoutOrNull(esperaMs) {
            suspendCancellableCoroutine { cont ->
                val cancelar = android.os.CancellationSignal()
                cont.invokeOnCancellation { cancelar.cancel() }
                runCatching {
                    lm.getCurrentLocation(p, cancelar, ctx.mainExecutor) { l ->
                        if (l != null) onLocationChanged(l)
                        if (cont.isActive) cont.resume(l)
                    }
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
    }

    fun parar() {
        if (escuchando) runCatching { lm?.removeUpdates(this) }
        escuchando = false
    }

    private fun mejor(l: Location): Boolean {
        val u = ultima ?: return true
        return l.time > u.time
    }

    override fun onLocationChanged(l: Location) {
        if (mejor(l)) ultima = l
    }

    /** La última posición, si es de los últimos 20 minutos. */
    fun ahora(): Location? = ultima?.takeIf { System.currentTimeMillis() - it.time < 20 * 60_000L }

    companion object {
        /** "Barrio, Ciudad" a partir de las coordenadas; null si no se puede saber (sin conexión...). */
        suspend fun nombre(ctx: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            val g = Geocoder(ctx, Locale.forLanguageTag("es-ES"))
            val dirs = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    withTimeoutOrNull(8_000) {
                        suspendCancellableCoroutine { cont ->
                            g.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                                override fun onGeocode(l: MutableList<android.location.Address>) { if (cont.isActive) cont.resume(l) }
                                override fun onError(e: String?) { if (cont.isActive) cont.resume(emptyList()) }
                            })
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    g.getFromLocation(lat, lon, 1)
                }
            }.getOrNull()
            val d = dirs?.firstOrNull() ?: return@withContext null
            listOfNotNull(d.subLocality ?: d.thoroughfare, d.locality ?: d.subAdminArea ?: d.adminArea)
                .distinct().joinToString(", ").ifEmpty { null }
        }
    }
}
