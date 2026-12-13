package com.sayalero.carrete.ui

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.SystemClock
import android.view.Surface
import android.hardware.camera2.CameraCharacteristics
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Preview
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/**
 * Mide cómo se está haciendo la foto: cuánta luz hay, a qué distancia está lo enfocado
 * y cuánto se mueve el móvil. La cámara de la app no se ajusta a nada de esto
 * (es una desechable); el laboratorio lo usa para que la foto salga como saldría.
 */
class Medidor(ctx: Context) : SensorEventListener {
    private val sensores = ctx.getSystemService(SensorManager::class.java)

    // Datos de la cámara del móvil (vista previa con autoexposición y autofoco).
    @Volatile private var exposicionNs: Long = 0
    @Volatile private var iso: Int = 0
    @Volatile private var apertura: Float = 0f
    @Volatile private var dioptrias: Float = -1f

    // Sensor de luz, por si la cámara no da datos.
    @Volatile private var lux: Float = -1f

    // Giroscopio: últimos ~2 s de muestras (tiempo, x, y).
    private val n = 512
    private val tiempos = LongArray(n)
    private val gx = FloatArray(n)
    private val gy = FloatArray(n)
    private var pos = 0

    fun iniciar() {
        sensores.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sensores.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        sensores.getDefaultSensor(Sensor.TYPE_LIGHT)?.let {
            sensores.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun parar() = sensores.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_LIGHT -> lux = e.values[0]
            Sensor.TYPE_GYROSCOPE -> synchronized(this) {
                tiempos[pos] = e.timestamp
                gx[pos] = e.values[0]
                gy[pos] = e.values[1]
                pos = (pos + 1) % n
            }
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit

    /** Engancha el medidor a la vista previa para leer exposición, ISO y foco de cada fotograma. */
    @SuppressLint("UnsafeOptInUsageError")
    @OptIn(ExperimentalCamera2Interop::class)
    fun conectar(builder: Preview.Builder) {
        Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, res: TotalCaptureResult) {
                res.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { exposicionNs = it }
                res.get(CaptureResult.SENSOR_SENSITIVITY)?.let { iso = it }
                res.get(CaptureResult.LENS_APERTURE)?.let { apertura = it }
                // La distancia solo vale si el autofoco ha terminado de enfocar.
                val af = res.get(CaptureResult.CONTROL_AF_STATE)
                if (focoFiable && (af == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
                        af == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED)
                ) {
                    res.get(CaptureResult.LENS_FOCUS_DISTANCE)?.let { dioptrias = it }
                }
            }
        })
    }

    @Volatile private var focoFiable = false

    /**
     * Mira si la distancia de enfoque de esta cámara es de fiar: tiene que tener autofoco
     * y la distancia calibrada (en muchos móviles es "UNCALIBRATED" y no sirve).
     */
    @SuppressLint("UnsafeOptInUsageError")
    @OptIn(ExperimentalCamera2Interop::class)
    fun configurar(info: CameraInfo) {
        val c = Camera2CameraInfo.from(info)
        val minimo = c.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val calibracion = c.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
        focoFiable = minimo > 0f && calibracion != null &&
            calibracion != CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED
        if (!focoFiable) dioptrias = -1f
    }

    /** Luz de la escena en EV100, o null si no hay forma de saberlo. */
    fun ev100(): Double? {
        val t = exposicionNs / 1e9
        if (t > 0 && iso > 0) {
            val n = if (apertura > 0f) apertura.toDouble() else 1.8
            return log2(n * n / t) - log2(iso / 100.0)
        }
        if (lux > 0f) return log2(lux / 2.5)
        return null
    }

    /** Distancia a lo enfocado en metros; null si el móvil no lo dice (foco fijo). */
    fun distanciaM(): Double? = when {
        dioptrias < 0f -> null
        dioptrias == 0f -> 1000.0 // infinito
        else -> 1.0 / dioptrias
    }

    fun ahora() = SystemClock.elapsedRealtimeNanos()

    /**
     * Movimiento máximo del móvil entre justo antes de pulsar y un poco después
     * (pulsar el botón ya mueve el móvil, como en las de verdad).
     * Devuelve (horizontal, vertical) en rad/s, en el sentido de la foto.
     */
    fun temblor(desde: Long, rotacion: Int): Pair<Float, Float> {
        val ini = desde - 80_000_000L
        val fin = desde + 260_000_000L
        var mx = 0f
        var my = 0f
        synchronized(this) {
            for (i in 0 until n) {
                val t = tiempos[i]
                if (t < ini || t > fin) continue
                // Girar sobre el eje Y mueve la imagen en horizontal y sobre el X en vertical.
                if (abs(gy[i]) + abs(gx[i]) > abs(mx) + abs(my)) {
                    mx = gy[i]; my = gx[i]
                }
            }
        }
        return if (rotacion == Surface.ROTATION_90 || rotacion == Surface.ROTATION_270) my to mx else mx to my
    }

    private fun log2(x: Double) = ln(max(x, 1e-9)) / ln(2.0)
}
