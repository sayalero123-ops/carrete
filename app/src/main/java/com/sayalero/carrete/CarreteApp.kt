package com.sayalero.carrete

import android.app.Application
import com.sayalero.carrete.data.Estado
import com.sayalero.carrete.data.Store
import com.sayalero.carrete.lab.Avisos
import com.sayalero.carrete.lab.Cola
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class CarreteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        // Cada vez que un carrete entra en el laboratorio (o cambia su hora), se deja la
        // alarma del aviso de recogida. No es un servicio: solo se programa la alarma.
        Cola.scope.launch {
            Store.carretes
                .map { l -> l.filter { it.estado == Estado.REVELANDO }.map { it.id to it.listoEn } }
                .distinctUntilChanged()
                .collect { Avisos.programar(this@CarreteApp) }
        }
    }
}
