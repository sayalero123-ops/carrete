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

/** Tipos de carrete que se pueden meter en la cámara. */
enum class TipoCarrete(
    val nombre: String, val etiqueta: String, val iso: Int, val descripcion: String,
    /** Carretes que hay que haber revelado para poder usarlo. */
    val desbloqueo: Int = 0,
) {
    COLOR_400("Color 400", "ISO\n400", 400, "El de siempre"),
    BN_400("Blanco y negro", "B/N\n400", 400, "Blanco y negro con contraste"),
    COLOR_800("Color 800", "ISO\n800", 800, "Aguanta mejor la poca luz, más grano"),
    CADUCADO("Caducado", "CAD\n'98", 200, "Colores raros y desvaídos, cada uno distinto"),
    VERANO("Verano", "SOL\n400", 400, "Dorado y con mucho color, de tarde de playa", 1),
    FRIO("Invierno", "FRÍO\n400", 400, "Tonos fríos y suaves", 2),
    CINE("Cine", "CINE\n500", 500, "Sombras verdeazuladas y luces cálidas, de película", 3),
}

/** Cuánto tarda el laboratorio. Lo rápido sale peor y lo lento, mejor. */
enum class Revelado(val nombre: String, val horas: Long, val descripcion: String) {
    EXPRES("Exprés", 1, "En 1 hora. Las prisas se notan: más grano y algún churrete"),
    NORMAL("Normal", 24, "En 24 horas"),
    MIMO("Con mimo", 24 * 7, "En una semana. Más fino y con mejor color"),
}

data class Foto(
    val archivo: String,
    val hechaEn: Long,
    val flash: Boolean,
    /** Copia sin los defectos del carrete (null si salió sin ninguno). Oculta hasta revelar. */
    val limpia: String? = null,
    /** Si se está usando la copia limpia en vez de la original. */
    val restaurada: Boolean = false,
    val favorita: Boolean = false,
    /** Lo escrito en el dorso. */
    val nota: String = "",
    /** Dónde está en la galería del móvil (tras revelar). */
    val uri: String? = null,
    val selfie: Boolean = false,
    /** Retoque hecho a mano tras revelar (null si no se ha tocado). */
    val edicion: Edicion? = null,
    /** Archivo con el retoque aplicado (cambia de nombre en cada retoque). */
    val editada: String? = null,
    /** Dónde se hizo (solo si estaba activado el lugar). */
    val lat: Double? = null,
    val lon: Double? = null,
    /** Nombre del sitio, cuando se ha podido averiguar. */
    val lugar: String? = null,
) {
    /** Lo revelado sin retocar: la copia limpia si se ha restaurado. */
    val revelada get() = if (restaurada && limpia != null) limpia else archivo

    /** El archivo que se enseña: el retocado si lo hay. */
    val visible get() = editada ?: revelada
}

data class Carrete(
    val id: Long,
    val numero: Int,
    val estado: Estado,
    val fotos: List<Foto>,
    val enviadoEn: Long = 0,
    val listoEn: Long = 0,
    val nombre: String = "",
    val tipo: TipoCarrete = TipoCarrete.COLOR_400,
    /** Si ya se ha abierto el sobre del laboratorio. */
    val visto: Boolean = false,
    val revelado: Revelado = Revelado.NORMAL,
) {
    val lleno get() = fotos.size >= Config.FOTOS_POR_CARRETE
    val restantes get() = Config.FOTOS_POR_CARRETE - fotos.size
    val titulo get() = nombre.ifBlank { "Carrete nº $numero" }
}

/** Una foto concreta de un carrete (para listas que mezclan carretes). */
data class RefFoto(val carreteId: Long, val archivo: String)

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
        _sinAvanzar.value = prefs.getBoolean("sin_avanzar", false)
        _conLugar.value = prefs.getBoolean("lugar", false)
        json = File(ctx.filesDir, "carretes.json")
        dirCarretes = File(ctx.filesDir, "carretes").apply { mkdirs() }
        _carretes.value = leer()
        if (_carretes.value.none { it.estado == Estado.EN_CAMARA }) nuevoCarrete()
    }

    fun dir(c: Carrete) = File(dirCarretes, c.id.toString()).apply { mkdirs() }
    fun archivo(c: Carrete, f: Foto) = File(dir(c), f.archivo)
    fun visible(c: Carrete, f: Foto) = File(dir(c), f.visible)
    fun revelada(c: Carrete, f: Foto) = File(dir(c), f.revelada)
    fun neutra(c: Carrete, f: Foto) = com.sayalero.carrete.film.FilmLab.neutraDe(archivo(c, f))
    fun limpia(c: Carrete, f: Foto) = f.limpia?.let { File(dir(c), it) }

    @Synchronized
    fun enCamara(): Carrete = _carretes.value.first { it.estado == Estado.EN_CAMARA }

    fun get(id: Long) = _carretes.value.firstOrNull { it.id == id }

    fun foto(ref: RefFoto): Pair<Carrete, Foto>? {
        val c = get(ref.carreteId) ?: return null
        val f = c.fotos.firstOrNull { it.archivo == ref.archivo } ?: return null
        return c to f
    }

    /** Fotos hechas hoy (hora local), sumando todos los carretes. */
    fun fotosHoy(): Int {
        val zona = ZoneId.systemDefault()
        val hoy = LocalDate.now(zona)
        val enCarretes = _carretes.value.sumOf { c ->
            c.fotos.count { Instant.ofEpochMilli(it.hechaEn).atZone(zona).toLocalDate() == hoy }
        }
        // Lo apuntado aparte cuenta aunque luego se borre alguna foto.
        val apuntadas = if (prefs.getString("dia_fecha", "") == hoy.toString()) prefs.getInt("dia_n", 0) else 0
        return maxOf(enCarretes, apuntadas)
    }

    private fun apuntarFotoHoy() {
        val hoy = LocalDate.now().toString()
        val n = if (prefs.getString("dia_fecha", "") == hoy) prefs.getInt("dia_n", 0) else fotosHoy()
        prefs.edit().putString("dia_fecha", hoy).putInt("dia_n", n + 1).apply()
    }

    /** Si después de la última foto aún no se ha pasado el carrete con la rueda. */
    private val _sinAvanzar = MutableStateFlow(false)
    val sinAvanzar: StateFlow<Boolean> = _sinAvanzar

    fun ponerSinAvanzar(si: Boolean) {
        _sinAvanzar.value = si
        prefs.edit().putBoolean("sin_avanzar", si).apply()
    }

    /** Carretes revelados en total (aunque luego se hayan borrado). */
    fun carretesRevelados(): Int =
        maxOf(prefs.getInt("revelados", 0), _carretes.value.count { it.estado == Estado.REVELADO })

    fun desbloqueado(t: TipoCarrete) = carretesRevelados() >= t.desbloqueo

    /** Guardar el lugar de cada foto (desactivado de entrada). */
    private val _conLugar = MutableStateFlow(false)
    val conLugar: StateFlow<Boolean> = _conLugar

    fun ponerConLugar(si: Boolean) {
        _conLugar.value = si
        prefs.edit().putBoolean("lugar", si).apply()
    }

    fun preferencias() = prefs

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
        nuevoCarrete(actual.tipo)
        ponerSinAvanzar(false)
        return enviado
    }

    /**
     * Añade una foto al carrete de la cámara. Si con ella se llena, lo manda a revelar,
     * mete uno nuevo y devuelve el carrete enviado.
     */
    @Synchronized
    fun anadirFoto(foto: Foto): Carrete? {
        apuntarFotoHoy()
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
        nuevoCarrete(actual.tipo)
        ponerSinAvanzar(false)
        return enviado
    }

    /** Cambia cuánto tarda el laboratorio con un carrete que se está revelando. */
    @Synchronized
    fun cambiarRevelado(id: Long, r: Revelado): Carrete? {
        val c = get(id) ?: return null
        if (c.estado != Estado.REVELANDO) return null
        val nuevo = c.copy(revelado = r, listoEn = c.enviadoEn + r.horas * 3_600_000L)
        reemplazar(nuevo)
        return nuevo
    }

    /** Cambia el tipo del carrete de la cámara (solo si aún no tiene fotos). */
    @Synchronized
    fun elegirTipo(tipo: TipoCarrete) {
        val c = enCamara()
        if (c.fotos.isEmpty() && desbloqueado(tipo)) reemplazar(c.copy(tipo = tipo))
    }

    @Synchronized
    fun renombrar(id: Long, nombre: String) {
        get(id)?.let { reemplazar(it.copy(nombre = nombre.trim())) }
    }

    @Synchronized
    fun marcarVisto(id: Long) {
        get(id)?.let { if (!it.visto) reemplazar(it.copy(visto = true)) }
    }

    @Synchronized
    fun cambiarFoto(ref: RefFoto, cambio: (Foto) -> Foto) {
        val c = get(ref.carreteId) ?: return
        reemplazar(c.copy(fotos = c.fotos.map { if (it.archivo == ref.archivo) cambio(it) else it }))
    }

    @Synchronized
    fun marcarRevelado(id: Long, uris: Map<String, String>) {
        prefs.edit().putInt("revelados", carretesRevelados() + 1).apply()
        get(id)?.let { c ->
            reemplazar(
                c.copy(
                    estado = Estado.REVELADO,
                    fotos = c.fotos.map { f -> uris[f.archivo]?.let { f.copy(uri = it) } ?: f },
                )
            )
        }
    }

    /**
     * Quita una foto revelada del carrete y borra sus archivos. Si el carrete se queda
     * vacío, desaparece también.
     */
    @Synchronized
    fun quitarFoto(ref: RefFoto) {
        val (c, f) = foto(ref) ?: return
        if (c.estado != Estado.REVELADO) return
        listOfNotNull(f.archivo, f.limpia, f.editada).forEach { nombre ->
            val a = File(dir(c), nombre)
            a.delete()
            com.sayalero.carrete.film.FilmLab.esquinaFecha(a).delete()
        }
        com.sayalero.carrete.film.FilmLab.neutraDe(archivo(c, f)).delete()
        val resto = c.fotos.filter { it.archivo != f.archivo }
        if (resto.isEmpty()) {
            _carretes.value = _carretes.value.filter { it.id != c.id }
            dir(c).deleteRecursively()
            guardar()
        } else {
            reemplazar(c.copy(fotos = resto))
        }
    }

    /** Menú secreto: pone la hora de revelado a "ahora". */
    @Synchronized
    fun adelantar(id: Long) {
        get(id)?.let { reemplazar(it.copy(listoEn = System.currentTimeMillis())) }
    }

    /** Vuelve a leer todo del disco (tras recuperar una copia de seguridad). */
    @Synchronized
    fun recargar() {
        _carretes.value = leer()
        if (_carretes.value.none { it.estado == Estado.EN_CAMARA }) nuevoCarrete()
        _extraHoy.value = leerExtra()
        _sinAvanzar.value = prefs.getBoolean("sin_avanzar", false)
        _conLugar.value = prefs.getBoolean("lugar", false)
    }

    fun rutaJson(): File = json

    private fun nuevoCarrete(tipo: TipoCarrete = TipoCarrete.COLOR_400) {
        val numero = (_carretes.value.maxOfOrNull { it.numero } ?: 0) + 1
        val c = Carrete(System.currentTimeMillis(), numero, Estado.EN_CAMARA, emptyList(), tipo = tipo)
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
                fotos.put(
                    JSONObject().put("f", it.archivo).put("t", it.hechaEn).put("flash", it.flash)
                        .put("limpia", it.limpia ?: JSONObject.NULL).put("restaurada", it.restaurada)
                        .put("fav", it.favorita).put("nota", it.nota)
                        .put("uri", it.uri ?: JSONObject.NULL).put("selfie", it.selfie)
                        .put("ed", it.edicion?.toJson() ?: JSONObject.NULL)
                        .put("editada", it.editada ?: JSONObject.NULL)
                        .put("lat", it.lat ?: JSONObject.NULL).put("lon", it.lon ?: JSONObject.NULL)
                        .put("lugar", it.lugar ?: JSONObject.NULL)
                )
            }
            arr.put(
                JSONObject().put("id", c.id).put("n", c.numero).put("estado", c.estado.name)
                    .put("enviado", c.enviadoEn).put("listo", c.listoEn).put("fotos", fotos)
                    .put("nombre", c.nombre).put("tipo", c.tipo.name).put("visto", c.visto)
                    .put("revelado", c.revelado.name)
            )
        }
        val tmp = File(json.parentFile, "carretes.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(json)
    }

    private fun JSONObject.textoONull(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }

    private fun leer(): List<Carrete> {
        if (!json.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(json.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val fa = o.getJSONArray("fotos")
                val estado = Estado.valueOf(o.getString("estado"))
                Carrete(
                    id = o.getLong("id"),
                    numero = o.getInt("n"),
                    estado = estado,
                    fotos = (0 until fa.length()).map { j ->
                        val f = fa.getJSONObject(j)
                        Foto(
                            archivo = f.getString("f"),
                            hechaEn = f.getLong("t"),
                            flash = f.optBoolean("flash"),
                            limpia = f.textoONull("limpia"),
                            restaurada = f.optBoolean("restaurada"),
                            favorita = f.optBoolean("fav"),
                            nota = f.optString("nota"),
                            uri = f.textoONull("uri"),
                            selfie = f.optBoolean("selfie"),
                            edicion = Edicion.de(f.optJSONObject("ed")),
                            editada = f.textoONull("editada"),
                            lat = if (!f.has("lat") || f.isNull("lat")) null else f.optDouble("lat").takeIf { !it.isNaN() },
                            lon = if (!f.has("lon") || f.isNull("lon")) null else f.optDouble("lon").takeIf { !it.isNaN() },
                            lugar = if (f.has("lugar")) f.textoONull("lugar") else null,
                        )
                    },
                    enviadoEn = o.optLong("enviado"),
                    listoEn = o.optLong("listo"),
                    nombre = o.optString("nombre"),
                    tipo = runCatching { TipoCarrete.valueOf(o.optString("tipo")) }.getOrDefault(TipoCarrete.COLOR_400),
                    // Los carretes revelados antes de existir el sobre cuentan como ya abiertos.
                    visto = if (o.has("visto")) o.getBoolean("visto") else estado == Estado.REVELADO,
                    revelado = runCatching { Revelado.valueOf(o.optString("revelado")) }.getOrDefault(Revelado.NORMAL),
                )
            }
        }.getOrDefault(emptyList())
    }
}
