package com.sayalero.carrete

import android.app.Application
import com.sayalero.carrete.data.Store

class CarreteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}
