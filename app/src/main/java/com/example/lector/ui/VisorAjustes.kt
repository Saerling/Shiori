package com.example.lector.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.lector.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.EscalaPagina
import com.example.lector.Fondo
import com.example.lector.InvertirZonas
import com.example.lector.ModoVisor
import com.example.lector.Orientacion
import com.example.lector.Tinte
import com.example.lector.ZonasToque
import kotlin.math.roundToInt

fun nombreZonas(z: ZonasToque) = when (z) {
    ZonasToque.AUTOMATICO -> "Automáticas"
    ZonasToque.L -> "En forma de L"
    ZonasToque.KINDLE -> "Kindle"
    ZonasToque.BORDES -> "Bordes"
    ZonasToque.IZQUIERDA_DERECHA -> "Izquierda y derecha"
    ZonasToque.DESACTIVADO -> "Desactivadas"
}

private fun nombreInvertir(i: InvertirZonas) = when (i) {
    InvertirZonas.NO -> "No"
    InvertirZonas.HORIZONTAL -> "Horizontal"
    InvertirZonas.VERTICAL -> "Vertical"
    InvertirZonas.AMBOS -> "Ambas"
}

private fun nombreEscala(e: EscalaPagina) = when (e) {
    EscalaPagina.AJUSTAR -> "Ajustar a la pantalla"
    EscalaPagina.AJUSTAR_ANCHO -> "Ajustar al ancho"
    EscalaPagina.AJUSTAR_ALTO -> "Ajustar al alto"
    EscalaPagina.ORIGINAL -> "Tamaño original"
}

private fun nombreFondoVisor(f: Fondo) = when (f) {
    Fondo.NEGRO -> "Negro"
    Fondo.GRIS -> "Gris"
    Fondo.BLANCO -> "Blanco"
}

private fun nombreOrientacionVisor(o: Orientacion) = when (o) {
    Orientacion.LIBRE -> "Automática"
    Orientacion.VERTICAL -> "Vertical"
    Orientacion.HORIZONTAL -> "Horizontal"
}

internal fun nombreTinteVisor(t: Tinte) = when (t) {
    Tinte.NINGUNO -> "Ninguno"
    Tinte.CALIDO -> "Cálido"
    Tinte.SEPIA -> "Sepia"
    Tinte.ROJO -> "Rojo"
    Tinte.VERDE -> "Verde"
    Tinte.AZUL -> "Azul"
}

/** Fila de píldoras con desplazamiento lateral (una opción marcada). */
@Composable
fun FilaChips(etiquetas: List<String>, elegida: Int, onElegir: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MargenLateral, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        etiquetas.forEachIndexed { i, e -> ChipSel(e, i == elegida) { onElegir(i) } }
    }
}

// ───────── Piezas de la hoja de ajustes del visor ─────────

private val ORDEN_MODOS = listOf(ModoVisor.DERECHA_IZQUIERDA, ModoVisor.IZQUIERDA_DERECHA, ModoVisor.WEBTOON, ModoVisor.VERTICAL, ModoVisor.CONTINUO)

internal fun nombreCortoModo(m: ModoVisor): String = when (m) {
    ModoVisor.DERECHA_IZQUIERDA -> "Manga"
    ModoVisor.IZQUIERDA_DERECHA -> "Cómic"
    ModoVisor.WEBTOON -> "Webtoon"
    ModoVisor.VERTICAL -> "Vertical"
    ModoVisor.CONTINUO -> "Continuo"
}

/**
 * Todos los ajustes del visor (los mismos que Komikku agrupa en «Lectura / General / Pantalla / Color»).
 * Se usa en la hoja de ajustes del visor y en Ajustes → Visor. Si [alElegirModo] es null, el modo elegido pasa a
 * ser el modo por defecto.
 */
@Composable
fun AjustesVisorContenido(
    almacen: Almacen,
    modoActual: ModoVisor? = null,
    paraSerie: Boolean = false,
    alElegirModo: ((ModoVisor, Boolean) -> Unit)? = null,
    /** Autodesplazamiento en marcha y cómo encenderlo o apagarlo (solo con el lector abierto). */
    autodesplaza: Boolean = false,
    alAutodesplazar: ((Boolean) -> Unit)? = null,
) {
    var soloSerie by remember { mutableStateOf(paraSerie) }
    val modo = modoActual ?: almacen.modoVisor
    fun elegirModo(m: ModoVisor) { if (alElegirModo != null) alElegirModo(m, soloSerie) else almacen.modoVisor = m }
    fun pct(v: Float) = "${(v * 100).roundToInt()} %"
    Column(Modifier.fillMaxWidth()) {
        GrupoBotones(ORDEN_MODOS.map { nombreCortoModo(it) }, ORDEN_MODOS.indexOf(modo), { elegirModo(ORDEN_MODOS[it]) }, Modifier.padding(horizontal = MargenLateral).padding(bottom = 9.dp))
        if (paraSerie || alAutodesplazar != null) ListaFilas(Modifier.padding(bottom = 4.dp)) {
            if (paraSerie) FilaSwitch("Solo para esta serie", "Apagado, el modo vale para todas", soloSerie) { soloSerie = it }
            if (alAutodesplazar != null) FilaSwitch("Desplazar solo", "Un toque lo detiene", autodesplaza) { alAutodesplazar(it) }
        }
        ListaFilas {
            FilaSwitch("Recortar bordes", null, almacen.recortarBordes) { almacen.elegirRecortarBordes(it) }
            FilaSwitch("Recortar bordes en la tira", "Webtoon y continuo", almacen.recortarWebtoon) { almacen.recortarWebtoon = it }
            FilaSwitch("Dividir páginas dobles", null, almacen.dividirDobles) { almacen.dividirDobles = it }
            if (almacen.dividirDobles) FilaSwitch("Invertir el orden de las mitades", null, almacen.invertirDivision) { almacen.invertirDivision = it }
            else FilaSwitch("Girar las páginas anchas", null, almacen.rotarAnchas) { almacen.rotarAnchas = it }
            FilaSwitch("Pantalla completa", null, almacen.pantallaCompleta) { almacen.pantallaCompleta = it }
            FilaSwitch("Mantener la pantalla encendida", null, almacen.mantenerEncendida) { almacen.elegirMantenerEncendida(it) }
            FilaSwitch("Número de página", null, almacen.mostrarNumeroPagina) { almacen.mostrarNumeroPagina = it }
            FilaSwitch("Pasar al siguiente capítulo solo", "Al final de la tira", almacen.pasarCapituloSolo) { almacen.pasarCapituloSolo = it }
            FilaSwitch("Páginas de transición", "Entre capítulos", almacen.mostrarTransiciones) { almacen.mostrarTransiciones = it }
            FilaSwitch("Saltar capítulos leídos", null, almacen.saltarLeidos) { almacen.saltarLeidos = it }
            FilaSwitch("Saltar capítulos repetidos", null, almacen.saltarDuplicados) { almacen.saltarDuplicados = it }
            FilaSwitch("Teclas de volumen", null, almacen.teclasVolumen) { almacen.elegirTeclasVolumen(it) }
            if (almacen.teclasVolumen) FilaSwitch("Invertir las teclas de volumen", null, almacen.invertirVolumen) { almacen.invertirVolumen = it }
            FilaSwitch("Animar el cambio de página", null, almacen.animarPaginas) { almacen.animarPaginas = it }
            FilaSwitch("Doble toque para ampliar", null, almacen.dobleToqueZoom) { almacen.dobleToqueZoom = it }
            FilaSwitch("Invertir colores", null, almacen.invertirColores) { almacen.elegirInvertirColores(it) }
            FilaSwitch("Escala de grises", null, almacen.escalaGrises) { almacen.elegirEscalaGrises(it) }
        }
        ListaFilas(Modifier.padding(top = 4.dp)) {
            FilaElegir(Trazos.Objetivo, "Zonas de toque", ZonasToque.entries.map { nombreZonas(it) }, almacen.zonasVisor.ordinal) { almacen.zonasVisor = ZonasToque.entries[it] }
            FilaElegir(Trazos.Girar, "Invertir zonas de toque", InvertirZonas.entries.map { nombreInvertir(it) }, almacen.invertirZonas.ordinal) { almacen.invertirZonas = InvertirZonas.entries[it] }
            FilaElegir(Trazos.Agrandar, "Escala de la página", EscalaPagina.entries.map { nombreEscala(it) }, almacen.escalaPagina.ordinal) { almacen.escalaPagina = EscalaPagina.entries[it] }
            val rellenos = listOf(0, 5, 10, 15, 20, 25)
            FilaElegir(Trazos.Mover, "Relleno lateral", rellenos.map { "$it %" }, rellenos.indexOf(almacen.rellenoLateral), "${almacen.rellenoLateral} %") { almacen.rellenoLateral = rellenos[it] }
            FilaElegir(Trazos.Paleta, "Color de fondo", Fondo.entries.map { nombreFondoVisor(it) }, almacen.fondoLector.ordinal) { almacen.elegirFondoLector(Fondo.entries[it]) }
            FilaDeslizador(Trazos.Sol, "Brillo", if (almacen.brilloPersonalizado) pct(almacen.brillo) else "El del celular", if (almacen.brilloPersonalizado) almacen.brillo else 0.5f, 0.01f..1f) {
                if (!almacen.brilloPersonalizado) almacen.elegirBrilloPersonalizado(true)
                almacen.elegirBrillo(it)
            }
            if (almacen.brilloPersonalizado) FilaAjuste(Trazos.Deshacer, "Volver al brillo del celular") { almacen.elegirBrilloPersonalizado(false) }
            FilaElegir(Trazos.Paleta, "Filtro de color", Tinte.entries.map { nombreTinteVisor(it) }, almacen.tinte.ordinal) { almacen.elegirTinte(Tinte.entries[it]) }
            if (almacen.tinte != Tinte.NINGUNO) FilaDeslizador(Trazos.Capas, "Intensidad del filtro", pct(almacen.intensidadTinte), almacen.intensidadTinte, 0.05f..0.6f) { almacen.elegirIntensidadTinte(it) }
            FilaElegir(Trazos.Recargar, "Orientación", Orientacion.entries.map { nombreOrientacionVisor(it) }, almacen.orientacion.ordinal) { almacen.elegirOrientacion(Orientacion.entries[it]) }
            val precargas = listOf(2, 4, 6, 8, 10)
            FilaElegir(Trazos.Capas, "Páginas que se precargan", precargas.map { "$it" }, precargas.indexOf(almacen.precargaPaginas), "${almacen.precargaPaginas}") { almacen.precargaPaginas = precargas[it] }
            FilaDeslizador(Trazos.Rayo, "Velocidad al desplazar solo", "${almacen.velocidadAuto.roundToInt()}", almacen.velocidadAuto, 1f..10f, 8) { almacen.velocidadAuto = it.roundToInt().toFloat() }
        }
    }
}

/** Ajustes → Visor (pantalla completa). */
@Composable
fun AjustesVisorScreen(almacen: Almacen, onBack: () -> Unit) {
    PaginaAjustes("Visor", onBack) { AjustesVisorContenido(almacen) }
}
