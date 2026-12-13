package com.sayalero.carrete.data

import android.content.Context
import com.sayalero.carrete.Config
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class Estado { EN_CAMARA, REVELANDO, REVELADO }

data class Foto(val archivo: String, val hechaEn: Long, val flash: Boolean)

data class Carrete(
    val id: Long,
    val numero: Int,
    val estado: Estado,
    val fotos: List<Foto>,
    val enviadoEn: Long = 0,
    val listoEn: Long = 0,
) {
    val lleno get() = fotos.size >= Config.FOTOS_POR_CARRETE
    val restantes get() = Config.FOTOS_POR_CARRETE - fotos.size
}

/**
 * Guarda los carretes en un JSON dentro de la app. Las fotos sin revelar viven en
 * filesDir/carretes/<id>/ y la app no las enseña hasta que el carrete está revelado.
 */
object Store {
    private lateinit var json: File
    lateinit var dirCarretes: File
        private set

    private val _carretes = MutableStateFlow<List<Carrete>>(emptyList())
    val carretes: StateFlow<List<Carrete>> = _carretes

    private lateinit var prefs: android.content.SharedPreferences

    /** Fotos extra concedidas hoy desde el menú secreto. */
    private val _extraHoy = MutableStateFlow(0)
    val extraHoy: StateFlow<Int> = _extraHoy

    fun init(ctx: Context) {
        if (::json.isInitialized) return
        prefs = ctx.getSharedPreferences("secreto", Context.MODE_PRIVATE)
        _extraHoy.value = leerExtra()
        json = File(ctx.filesDir, "carretes.json")
        dirCarretes = File(ctx.filesDir, "carretes").apply { mkdirs() }
        _carretes.value = leer()
        if (_carretes.value.none { it.estado == Estado.EN_CAMARA }) nuevoCarrete()
    }

    fun dir(c: Carrete) = File(dirCarretes, c.id.toString()).apply { mkdirs() }
    fun archivo(c: Carrete, f: Foto) = File(dir(c), f.archivo)

    @Synchronized
    fun enCamara(): Carrete = _carretes.value.first { it.estado == Estado.EN_CAMARA }

    fun get(id: Long) = _carretes.value.firstOrNull { it.id == id }

    /** Fotos hechas hoy (hora local), sumando todos los carretes. */
    fun fotosHoy(): Int {
        val zona = ZoneId.systemDefault()
        val hoy = LocalDate.now(zona)
        return _carretes.value.sumOf { c ->
            c.fotos.count { Instant.ofEpochMilli(it.hechaEn).atZone(zona).toLocalDate() == hoy }
        }
    }

    fun limiteHoy(): Int = Config.LIMITE_DIARIO + leerExtra().also { _extraHoy.value = it }

    private fun leerExtra(): Int =
        if (prefs.getString("extra_fecha", "") == LocalDate.now().toString()) prefs.getInt("extra_n", 0) else 0

    fun sumarFotosHoy(n: Int) {
        val total = leerExtra() + n
        prefs.edit().putString("extra_fecha", LocalDate.now().toString()).putInt("extra_n", total).apply()
        _extraHoy.value = total
    }

    /** Manda a revelar el carrete de la cámara aunque no esté lleno. Devuelve null si está vacío. */
    @Synchronized
    fun terminarCarrete(): Carrete? {
        val actual = enCamara()
        if (actual.fotos.isEmpty()) return null
        val ahora = System.currentTimeMillis()
        val enviado = actual.copy(
            estado = Estado.REVELANDO,
            enviadoEn = ahora,
            listoEn = ahora + Config.HORAS_REVELADO * 3_600_000L,
        )
        reemplazar(enviado)
        nuevoCarrete()
        return enviado
    }

    /**
     * Añade una foto al carrete de la cámara. Si con ella se llena, lo manda a revelar,
     * mete uno nuevo y devuelve el carrete enviado.
     */
    @Synchronized
    fun anadirFoto(foto: Foto): Carrete? {
        val actual = enCamara()
        val conFoto = actual.copy(fotos = actual.fotos + foto)
        if (!conFoto.lleno) {
            reemplazar(conFoto)
            return null
        }
        val ahora = System.currentTimeMillis()
        val enviado = conFoto.copy(
            estado = Estado.REVELANDO,
            enviadoEn = ahora,
            listoEn = ahora + Config.HORAS_REVELADO * 3_600_000L,
        )
        reemplazar(enviado)
        nuevoCarrete()
        return enviado
    }

    @Synchronized
    fun marcarRevelado(id: Long) {
        get(id)?.let { reemplazar(it.copy(estado = Estado.REVELADO)) }
    }

    /** Menú secreto: pone la hora de revelado a "ahora". */
    @Synchronized
    fun adelantar(id: Long) {
        get(id)?.let { reemplazar(it.copy(listoEn = System.currentTimeMillis())) }
    }

    private fun nuevoCarrete() {
        val numero = (_carretes.value.maxOfOrNull { it.numero } ?: 0) + 1
        val c = Carrete(System.currentTimeMillis(), numero, Estado.EN_CAMARA, emptyList())
        _carretes.value = _carretes.value + c
        guardar()
    }

    private fun reemplazar(c: Carrete) {
        _carretes.value = _carretes.value.map { if (it.id == c.id) c else it }
        guardar()
    }

    private fun guardar() {
        val arr = JSONArray()
        for (c in _carretes.value) {
            val fotos = JSONArray()
            c.fotos.forEach {
                fotos.put(JSONObject().put("f", it.archivo).put("t", it.hechaEn).put("flash", it.flash))
            }
            arr.put(
                JSONObject().put("id", c.id).put("n", c.numero).put("estado", c.estado.name)
                    .put("enviado", c.enviadoEn).put("listo", c.listoEn).put("fotos", fotos)
            )
        }
        val tmp = File(json.parentFile, "carretes.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(json)
    }

    private fun leer(): List<Carrete> {
        if (!json.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(json.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val fa = o.getJSONArray("fotos")
                Carrete(
                    id = o.getLong("id"),
                    numero = o.getInt("n"),
                    estado = Estado.valueOf(o.getString("estado")),
                    fotos = (0 until fa.length()).map { j ->
                        val f = fa.getJSONObject(j)
                        Foto(f.getString("f"), f.getLong("t"), f.optBoolean("flash"))
                    },
                    enviadoEn = o.optLong("enviado"),
                    listoEn = o.optLong("listo"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
