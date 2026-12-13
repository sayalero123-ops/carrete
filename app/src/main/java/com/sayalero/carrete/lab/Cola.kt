package com.sayalero.carrete.lab

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Cola de fotos recién hechas que se están procesando. Va aparte de las pantallas,
 * así que aunque salgas de la cámara las fotos se terminan de guardar, y en orden.
 */
object Cola {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val _pendientes = MutableStateFlow(0)
    val pendientes: StateFlow<Int> = _pendientes

    fun apuntar() = _pendientes.update { it + 1 }

    suspend fun <T> procesar(trabajo: suspend () -> T): T = try {
        mutex.withLock { trabajo() }
    } finally {
        _pendientes.update { it - 1 }
    }
}
