package com.sayalero.carrete.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaActionSound
import kotlin.math.PI
import kotlin.math.sin

/** Obturador y el pitido agudo del flash cargando. */
class Sonidos {
    private val obturador = MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
    private var pitido: AudioTrack? = null

    fun disparo() = obturador.play(MediaActionSound.SHUTTER_CLICK)

    /** Silbido que sube de tono, como el condensador del flash. */
    fun cargaFlash(ms: Int) {
        pitido?.release()
        val rate = 44_100
        val n = rate * ms / 1000
        val pcm = ShortArray(n)
        var fase = 0.0
        for (i in 0 until n) {
            val t = i / n.toDouble()
            val freq = 2_800 + 5_200 * t * (2 - t)
            fase += 2 * PI * freq / rate
            val envolvente = (minOf(1.0, i / 2000.0)) * (0.35 + 0.65 * t) * minOf(1.0, (n - i) / 1500.0)
            pcm[i] = (sin(fase) * 0.07 * envolvente * Short.MAX_VALUE).toInt().toShort()
        }
        pitido = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(n * 2)
            .build().also {
                it.write(pcm, 0, n)
                it.play()
            }
    }

    fun liberar() {
        obturador.release()
        pitido?.release()
    }
}
