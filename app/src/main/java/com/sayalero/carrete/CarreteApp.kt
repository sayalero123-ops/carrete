package com.sayalero.carrete

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.work.Lab

class CarreteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        val canal = NotificationChannel(
            Lab.CANAL, "Revelado de carretes", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "Avisa cuando un carrete está revelado" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        // Por si el móvil se reinició o se mató la app: vuelve a programar los carretes pendientes.
        Lab.reprogramarPendientes(this)
    }
}
