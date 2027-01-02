package com.example.lector.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.example.lector.ui.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.lector.Seguidores
import kotlinx.coroutines.launch

/** Cuentas de MyAnimeList, Kitsu y MangaUpdates (Ajustes → Seguimiento). */
@Composable
fun FilaCuenta(nombre: String, detalle: String, conectada: Boolean, onClick: () -> Unit) = FilaSilencio(if (conectada) Trazos.Listo else Trazos.Mas, nombre, detalle, onClick, bien = conectada)

@Composable
fun CuentasSeguimiento(modifier: Modifier = Modifier, antes: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var entrando by remember { mutableStateOf<Seguidores.Servicio?>(null) }
    @Suppress("UNUSED_VARIABLE") val v = version
    var salir by remember { mutableStateOf<Seguidores.Servicio?>(null) }
    ListaFilas(modifier) {
        antes()
        Seguidores.todos.forEach { s ->
            val con = s.conectado(ctx)
            FilaCuenta(s.nombre, if (con) "Conectado" else "Sin conectar", con) { if (con) salir = s else entrando = s }
        }
    }
    salir?.let { s ->
        DialogoAlerta(
            onDismissRequest = { salir = null },
            title = { Text(s.nombre) },
            text = { Text("¿Cerrar la sesión? Lo que ya subiste se queda allí.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { s.salir(ctx); version++; salir = null }) { Text("Cerrar sesión") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { salir = null }) { Text("Volver") } },
        )
    }
    entrando?.let { s ->
        var usuario by remember(s) { mutableStateOf("") }
        var clave by remember(s) { mutableStateOf("") }
        var ocupado by remember(s) { mutableStateOf(false) }
        val esMal = s === Seguidores.mal
        DialogoShiori(
            "Conectar ${s.nombre}", { entrando = null },
            aceptar = (if (esMal) "Autorizar" else "Entrar") to {
                if (esMal) {
                    if (usuario.isBlank()) Avisos.mostrar("Pega tu Client ID de MyAnimeList")
                    else { Seguidores.mal.autorizar(ctx, usuario); entrando = null }
                } else if (!ocupado) {
                    ocupado = true
                    scope.launch {
                        runCatching {
                            if (s === Seguidores.kitsu) Seguidores.kitsu.entrar(ctx, usuario, clave) else Seguidores.mangaUpdates.entrar(ctx, usuario, clave)
                        }.onSuccess { Tacto.confirmar(); Avisos.mostrar("${s.nombre} conectado"); entrando = null; version++ }
                            .onFailure { Avisos.mostrar("No se pudo conectar: ${it.message}") }
                        ocupado = false
                    }
                }
            },
        ) {
            if (esMal) {
                LText(
                    "MyAnimeList pide que cada app tenga su Client ID. Créalo gratis en myanimelist.net/apiconfig (tipo «Android», redirección «lector://mal») y pégalo aquí.",
                    LectorType.Label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = LectorColors.Muted,
                )
                CampoTextoShiori(usuario, { usuario = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp), placeholder = { Text("Client ID") }, singleLine = true)
            } else {
                CampoTextoShiori(
                    usuario, { usuario = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), placeholder = { Text("Usuario o correo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                CampoTextoShiori(
                    clave, { clave = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), placeholder = { Text("Contraseña") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            if (ocupado) IndicadorCarga(Modifier.padding(10.dp), estado = null)
        }
    }
}

/**
 * Lo que la hoja necesita de cada servicio vinculado: leer y guardar la entrada de tu lista y desvincular.
 * AniList va aparte en la app (su vínculo vive en el Almacen), así que también entra por aquí.
 */
private class Pista(
    val clave: String,
    val nombre: String,
    val titulo: String,
    val estados: List<Seguidores.EstadoLista>,
    val conFechas: Boolean,
    val leer: suspend () -> Seguidores.Entrada,
    val guardar: suspend (Seguidores.Entrada) -> Unit,
    val quitar: () -> Unit,
    /** AniList vinculado por volúmenes: su progreso no se compara con números de capítulo. */
    val volumenes: Boolean = false,
)

private fun pistasDe(ctx: android.content.Context, almacen: com.example.lector.Almacen?, comicId: String): List<Pista> {
    val r = mutableListOf<Pista>()
    val al = almacen?.seguimientoDe(comicId)
    val tk = almacen?.anilistToken
    if (almacen != null && al != null && tk != null) r += Pista(
        "al", "AniList", al.titulo, Seguidores.EstadoLista.entries, true,
        leer = { withContext(Dispatchers.IO) { com.example.lector.Anilist.leerEntrada(tk, al.mediaId, al.volumenes) } },
        guardar = { e ->
            withContext(Dispatchers.IO) {
                com.example.lector.Anilist.guardarEntrada(tk, al.mediaId, al.volumenes, e)
                almacen.guardarSeguimiento(comicId, al.copy(numero = e.capitulo))
            }
        },
        quitar = { almacen.guardarSeguimiento(comicId, null) },
        volumenes = al.volumenes,
    )
    Seguidores.todos.filter { it.conectado(ctx) }.forEach { s ->
        val v = Seguidores.vinculo(ctx, s, comicId) ?: return@forEach
        r += Pista(
            s.clave, s.nombre, v.titulo, s.estados, s.conFechas,
            leer = { s.leer(ctx, v.id) },
            guardar = { e -> s.guardar(ctx, v.id, e); Seguidores.vincular(ctx, s, comicId, v.copy(capitulo = e.capitulo)) },
            quitar = { Seguidores.vincular(ctx, s, comicId, null) },
        )
    }
    return r
}

/**
 * Progreso más alto que tienen tus servicios vinculados para este manga (para traerlo a la app, como la
 * sincronización en dos sentidos de Komikku). null si no hay ninguno o ninguno respondió.
 */
suspend fun progresoRemoto(ctx: android.content.Context, almacen: com.example.lector.Almacen?, comicId: String): Int? =
    withContext(Dispatchers.IO) { pistasDe(ctx, almacen, comicId) }.filter { !it.volumenes }.mapNotNull { p ->
        try { p.leer().takeIf { it.estado != null }?.capitulo } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }.maxOrNull()

private val formatoFecha = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale("es"))
private fun hoy() = java.time.LocalDate.now().toString()
private fun fechaBonita(f: String?) = f?.let { runCatching { java.time.LocalDate.parse(it).format(formatoFecha) }.getOrNull() } ?: "sin fecha"

/** Tarjeta de un servicio: progreso, estado, nota y fechas, con guardar y traer a la app. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TarjetaPista(p: Pista, leidoLocal: Int, alTraer: ((Int) -> Unit)?, alCambiar: () -> Unit) {
    val scope = rememberCoroutineScope()
    var e by remember(p.clave) { mutableStateOf<Seguidores.Entrada?>(null) }
    var error by remember(p.clave) { mutableStateOf<String?>(null) }
    var ocupado by remember(p.clave) { mutableStateOf(false) }
    var eligiendoFecha by remember(p.clave) { mutableStateOf<Boolean?>(null) } // true = inicio, false = fin
    var intento by remember(p.clave) { mutableIntStateOf(0) }
    LaunchedEffect(p.clave, p.titulo, intento) {
        error = null
        try { e = p.leer() } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Exception) { error = x.message ?: "sin respuesta" }
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(SuaveShape(20.dp)).background(LectorColors.Linea.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LText(p.nombre, LectorType.Body, color = LectorColors.Text)
                LText(p.titulo, LectorType.Label, color = LectorColors.Muted, maxLines = 1)
            }
            Box(Modifier.pressable { p.quitar(); Tacto.confirmar(); alCambiar() }.padding(8.dp)) { LText("Desvincular", LectorType.Label, color = LectorColors.Muted) }
        }
        val x = e
        when {
            error != null && x == null -> Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                LText("No se pudo leer: $error", LectorType.Label, Modifier.weight(1f), color = LectorColors.Muted, maxLines = 3)
                Spacer(Modifier.width(8.dp))
                PillButton("Reintentar", Icons.Rounded.Refresh, { intento++ })
            }
            x == null -> IndicadorCarga(Modifier.padding(8.dp), estado = null)
            else -> {
                Spacer(Modifier.height(8.dp))
                // Progreso
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText((if (p.volumenes) "Volumen " else "Capítulo ") + "${x.capitulo}" + (x.total?.let { " de $it" } ?: ""), LectorType.Body, Modifier.weight(1f))
                    BotonRedondoTema(Icons.Rounded.KeyboardArrowDown, "Uno menos", { e = x.copy(capitulo = (x.capitulo - 1).coerceAtLeast(0)) })
                    Spacer(Modifier.width(6.dp))
                    BotonRedondoTema(Icons.Rounded.KeyboardArrowUp, "Uno más", { e = x.copy(capitulo = x.capitulo + 1) })
                }
                if (!p.volumenes && leidoLocal > x.capitulo) {
                    Box(Modifier.pressable { e = x.copy(capitulo = leidoLocal) }.padding(vertical = 4.dp)) {
                        LText("En la app vas por el $leidoLocal · usarlo", LectorType.Label, color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
                    }
                }
                // Estado
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    p.estados.forEach { st ->
                        ChipSel(st.texto, x.estado == st) {
                            var n = x.copy(estado = st)
                            // Como Komikku: empezar pone la fecha de inicio; terminar, la de fin y el total.
                            if (st == Seguidores.EstadoLista.LEYENDO && n.inicio == null && p.conFechas) n = n.copy(inicio = hoy())
                            if (st == Seguidores.EstadoLista.COMPLETADO) {
                                if (n.fin == null && p.conFechas) n = n.copy(fin = hoy())
                                n.total?.let { t -> if (n.capitulo < t) n = n.copy(capitulo = t) }
                            }
                            e = n
                        }
                    }
                }
                // Nota
                Spacer(Modifier.height(8.dp))
                LText("Nota", LectorType.Label, color = LectorColors.Muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipSel("Sin nota", x.puntuacion == null) { e = x.copy(puntuacion = null) }
                    (1..10).forEach { n -> ChipSel("$n", x.puntuacion == n) { e = x.copy(puntuacion = n) } }
                }
                // Fechas
                if (p.conFechas) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChipSel("Inicio: ${fechaBonita(x.inicio)}", x.inicio != null, onLongClick = { e = x.copy(inicio = null) }) { eligiendoFecha = true }
                        ChipSel("Fin: ${fechaBonita(x.fin)}", x.fin != null, onLongClick = { e = x.copy(fin = null) }) { eligiendoFecha = false }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (alTraer != null && !p.volumenes && x.estado != null && x.capitulo > leidoLocal) {
                        Box(Modifier.weight(1f).pressable { alTraer(x.capitulo); Tacto.confirmar() }.padding(vertical = 8.dp)) {
                            LText("Marcar hasta el ${x.capitulo} en la app", LectorType.Label, color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
                        }
                    } else Spacer(Modifier.weight(1f))
                    if (ocupado) IndicadorCarga(Modifier.size(28.dp), estado = null)
                    else PillButton("Guardar", Icons.Rounded.Check, {
                        ocupado = true
                        scope.launch {
                            val n = if (x.estado == null) x.copy(estado = Seguidores.EstadoLista.LEYENDO) else x
                            runCatching { p.guardar(n) }
                                .onSuccess { e = n.copy(puntuacionLeida = n.puntuacion); Tacto.confirmar(); Avisos.mostrar("Guardado en ${p.nombre}") }
                                .onFailure { Avisos.mostrar("${p.nombre} no lo guardó: ${it.message}") }
                            ocupado = false
                        }
                    })
                }
            }
        }
    }
    eligiendoFecha?.let { esInicio ->
        val actual = e?.let { if (esInicio) it.inicio else it.fin }
        val estado = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = actual?.let { runCatching { java.time.LocalDate.parse(it).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
                ?: System.currentTimeMillis(),
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { eligiendoFecha = null },
            confirmButton = {
                androidx.compose.material3.TextButton({
                    val f = estado.selectedDateMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString() }
                    e = e?.let { if (esInicio) it.copy(inicio = f) else it.copy(fin = f) }
                    eligiendoFecha = null
                }) { Text("Aceptar") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton({
                    e = e?.let { if (esInicio) it.copy(inicio = null) else it.copy(fin = null) }
                    eligiendoFecha = null
                }) { Text("Quitar fecha") }
            },
        ) { androidx.compose.material3.DatePicker(estado) }
    }
}

/**
 * En la ficha: la hoja de seguimiento. Cada servicio vinculado (AniList, MyAnimeList, Kitsu, MangaUpdates) muestra y
 * deja cambiar estado, nota, progreso y fechas; los conectados sin vínculo se pueden vincular aquí mismo.
 * [leidoLocal] = número del último capítulo leído en la app; [alTraer] marca como leídos hasta ese número.
 */
@Composable
fun DialogoServicios(
    comicId: String,
    titulo: String,
    alCerrar: () -> Unit,
    almacen: com.example.lector.Almacen? = null,
    leidoLocal: Int = 0,
    alTraer: ((Int) -> Unit)? = null,
    /** Abre la elección de la serie en AniList (también sin cuenta: queda vinculada). */
    alAnilist: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var buscando by remember { mutableStateOf<Seguidores.Servicio?>(null) }
    var q by remember { mutableStateOf(titulo) }
    var resultados by remember { mutableStateOf<List<Seguidores.Resultado>?>(null) }
    var trabajo by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var cargando by remember { mutableStateOf(false) }
    var fallo by remember { mutableStateOf<String?>(null) }
    fun buscarEn(s: Seguidores.Servicio) {
        if (q.isBlank()) return
        trabajo?.cancel()
        resultados = null; fallo = null; cargando = true
        trabajo = scope.launch {
            try { resultados = s.buscar(ctx, q.trim()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { fallo = e.message ?: "sin respuesta" }
            cargando = false
        }
    }
    val pistas = remember(version, almacen?.version) { pistasDe(ctx, almacen, comicId) }
    DialogoShiori("Seguimiento", alCerrar) {
        val conectados = Seguidores.todos.filter { it.conectado(ctx) }
        val enAnilist = almacen?.seguimientoDe(comicId)
        if (conectados.isEmpty() && pistas.isEmpty()) LText(if (alAnilist != null) "Elige su serie en AniList. Para MyAnimeList, Kitsu o MangaUpdates, conecta antes tu cuenta en Ajustes → Seguimiento." else "Conecta AniList, MyAnimeList, Kitsu o MangaUpdates en Ajustes → Seguimiento.", LectorType.Body, Modifier.padding(10.dp), color = LectorColors.Muted)
        pistas.forEach { p -> key(p.clave + p.titulo) { TarjetaPista(p, leidoLocal, alTraer) { version++ } } }
        if (alAnilist != null) OpcionPildora(if (enAnilist == null) "AniList: vincular con su serie…" else if (pistas.any { it.clave == "al" }) "AniList: cambiar de serie…" else "AniList: ${enAnilist.titulo}", false, onClick = alAnilist)
        conectados.filter { Seguidores.vinculo(ctx, it, comicId) == null }.forEach { s ->
            OpcionPildora("${s.nombre}: vincular…", buscando === s) { buscando = s; buscarEn(s) }
        }
        buscando?.let { s ->
            Spacer(Modifier.height(10.dp))
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val foco = androidx.compose.ui.platform.LocalFocusManager.current
                val buscarYa: () -> Unit = {
                    foco.clearFocus()
                    buscarEn(s)
                }
                Box(Modifier.weight(1f)) { CampoBusqueda(q, { q = it }, "Buscar en ${s.nombre}", alBuscar = buscarYa) }
                Spacer(Modifier.width(8.dp))
                BotonRedondoTema(Icons.Rounded.Search, "Buscar", buscarYa)
            }
            if (cargando) IndicadorCarga(Modifier.padding(14.dp).size(28.dp), estado = null)
            else (fallo?.let { "No se pudo buscar: $it" } ?: if (resultados?.isEmpty() == true) "No apareció. Prueba con otro título." else null)?.let {
                LText(it, LectorType.Label, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = LectorColors.Muted, maxLines = 3)
            }
            resultados?.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().pressable {
                        Seguidores.vincular(ctx, s, comicId, Seguidores.Vinculo(r.id, r.titulo, 0))
                        Tacto.confirmar(); buscando = null; version++
                    }.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ImagenRemota(r.portada, Modifier.width(40.dp).aspectRatio(2f / 3f).clip(SuaveShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    LText(r.titulo, LectorType.Body, maxLines = 2)
                }
            }
        }
    }
}
