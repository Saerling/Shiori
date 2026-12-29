package com.example.lector.ui

// Piezas de lectura de Silencio: propiedades y #etiquetas (idea de Obsidian) y mapa de lectura por días
// (idea de Anx Reader y Readest). Redibujadas desde cero con las piezas de Shiori.

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.Almacen
import com.example.lector.Comic
import com.example.lector.herramientas.ReplayRegistro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Capítulos leídos por día del calendario local (índice 0 = hoy): del registro de Replay, que anota cada capítulo con su hora
 * (el historial solo guarda el último de cada manga), y de los cómics locales. Un día con tiempo de lectura pero sin capítulos
 * nuevos (releer, o seguir uno de ayer) cuenta como uno. Lee un archivo la primera vez: fuera del hilo principal.
 */
internal fun lecturasPorDia(comics: List<Comic>, dias: Int): IntArray {
    val (lecturas, tiempos) = ReplayRegistro.instantanea()
    return contarPorDia(lecturas.map { it.cuando } + comics.filter { !it.enLinea && it.leido > 0 }.map { it.leido }, tiempos, dias)
}

internal fun contarPorDia(
    cuando: List<Long>, tiempoPorDia: Map<String, Long>, dias: Int, hoy: LocalDate = LocalDate.now(), zona: ZoneId = ZoneId.systemDefault(),
): IntArray {
    val cuenta = IntArray(dias)
    val desde = hoy.minusDays(dias - 1L).atStartOfDay(zona).toInstant().toEpochMilli()
    fun sumar(dia: LocalDate, n: Int) { val d = hoy.toEpochDay() - dia.toEpochDay(); if (d in 0 until dias) cuenta[d.toInt()] += n }
    cuando.forEach { if (it >= desde) sumar(Instant.ofEpochMilli(it).atZone(zona).toLocalDate(), 1) }
    tiempoPorDia.forEach { (k, ms) ->
        val dia = if (ms >= 60_000L) runCatching { LocalDate.parse(k) }.getOrNull() else null
        if (dia != null && (hoy.toEpochDay() - dia.toEpochDay()).let { it in 0 until dias && cuenta[it.toInt()] == 0 }) sumar(dia, 1)
    }
    return cuenta
}

private var ultimasLecturas = IntArray(0) // lo último calculado: al volver a la pantalla no parte de cero

/** [lecturasPorDia] al día, calculado en segundo plano (pueden ser miles de capítulos). */
@Composable
internal fun rememberLecturasPorDia(comics: List<Comic>, dias: Int): IntArray {
    val v by produceState(ultimasLecturas.copyOf(dias), ReplayRegistro.version, comics, dias) {
        value = withContext(Dispatchers.Default) { lecturasPorDia(comics, dias) }
        if (dias >= ultimasLecturas.size) ultimasLecturas = value
    }
    return v
}

private val EstiloClave = LectorType.Label.copy(fontSize = 12.sp, fontFeatureSettings = "tnum")

// ───────────── Propiedades (Obsidian) ─────────────

/**
 * Bloque de propiedades como el de una nota de Obsidian: clave apagada a la izquierda, valor a la derecha,
 * filas separadas por una línea finísima. Las filas sin valor no se pintan.
 */
@Composable
fun PropiedadesFicha(filas: List<Pair<String, String?>>, modifier: Modifier = Modifier) {
    val visibles = filas.filter { !it.second.isNullOrBlank() }
    if (visibles.isEmpty()) return
    val forma = SuaveShape(14.dp)
    Column(modifier.fillMaxWidth().clip(forma).background(LectorColors.Card).border(1.dp, LectorColors.Linea, forma)) {
        visibles.forEachIndexed { i, (k, v) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(LectorColors.Linea))
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                LText(k, EstiloFilaSub, Modifier.width(108.dp), color = LectorColors.Muted, maxLines = 1)
                LText(v!!, LectorType.Body, Modifier.weight(1f), maxLines = 2)
            }
        }
    }
}

/** Etiqueta de Obsidian: «#género», texto de acento sobre un fondo tonal, esquinas pequeñas. */
@Composable
fun EtiquetaObsidian(texto: String, onClick: () -> Unit) {
    val a = MaterialTheme.colorScheme.primary
    LText(
        "#" + texto.trim().replace(' ', '-').lowercase(), LectorType.Label.copy(fontWeight = FontWeight.Medium),
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (TemaActual.conLuz) LectorColors.Card else a.copy(alpha = 0.14f)).pressable(onClick).padding(horizontal = 9.dp, vertical = 4.dp),
        color = a, maxLines = 1,
    )
}

@Composable
fun FilaEtiquetas(generos: List<String>, modifier: Modifier = Modifier, alTocar: (String) -> Unit) {
    val desliza = rememberScrollState()
    // Si no caben todos, un solo vaivén al abrir lo enseña; tocar la fila lo corta y se arrastra con el dedo.
    LaunchedEffect(generos) {
        if (!Fx.bucles || generos.size <= 3) return@LaunchedEffect
        kotlinx.coroutines.delay(1200)
        if (desliza.maxValue in 1 until Int.MAX_VALUE && desliza.value == 0) {
            desliza.animateScrollTo(desliza.maxValue, tween((desliza.maxValue * 2).coerceIn(600, 2400)))
            desliza.animateScrollTo(0, tween(600))
        }
    }
    Row(
        modifier.horizontalScroll(desliza),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        generos.forEach { g -> EtiquetaObsidian(g) { alTocar(g) } }
    }
}

/** Tres tarjetas sobre el mapa: capítulos de esta semana, racha de días seguidos y días con lectura. */
@Composable
fun TarjetasLectura(almacen: Almacen, comics: List<Comic>, modifier: Modifier = Modifier) {
    val dias = rememberLecturasPorDia(comics, 126)
    val semana = remember(dias) { (0 until 7).sumOf { dias[it] } }
    val racha = remember(dias) { var i = if (dias[0] > 0) 0 else 1; var n = 0; while (i < dias.size && dias[i] > 0) { n++; i++ }; n }
    val activos = remember(dias) { dias.count { it > 0 } }
    Row(modifier.fillMaxWidth().padding(horizontal = MargenLateral, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TarjetaDato("Semana", semana.toString(), Modifier.weight(1f), "caps.")
        TarjetaDato("Racha", racha.toString(), Modifier.weight(1f), if (racha == 1) "día" else "días")
        TarjetaDato("Activos", activos.toString(), Modifier.weight(1f), if (activos == 1) "día" else "días")
    }
}

// ───────────── Mapa de lectura (Anx Reader / Readest) ─────────────

/**
 * Cuadrícula de días leídos (semanas en columnas, de lunes a domingo en filas), del más antiguo a hoy.
 * La intensidad del acento sigue a los capítulos leídos ese día. Se dibuja en un solo Canvas.
 */
@Composable
fun MapaLectura(almacen: Almacen, comics: List<Comic>, modifier: Modifier = Modifier, semanas: Int = 20) {
    val dias = rememberLecturasPorDia(comics, semanas * 7)
    val maximo = remember(dias) { (dias.maxOrNull() ?: 0).coerceAtLeast(1) }
    val total = remember(dias) { dias.sum() }
    val activos = remember(dias) { dias.count { it > 0 } }
    val acento = MaterialTheme.colorScheme.primary
    val vacio = LectorColors.CardHigh
    var entro by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entro = true }
    val t by animateFloatAsState(if (entro || Mov.reducido) 1f else 0f, tween(1400), label = "mapa")
    // Hoy cae en la fila de su día de la semana (lunes = 0); la última columna puede quedar a medias.
    val hoyFila = remember { (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 }
    Column(modifier.fillMaxWidth().padding(horizontal = MargenLateral, vertical = 8.dp).clip(SuaveShape(16.dp)).background(LectorColors.Card).borde(16.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            LText("Mapa de lectura", LectorType.Section, Modifier.weight(1f))
            LText(plural(total, "cap.", "caps.") + " · " + plural(activos, "día", "días"), EstiloClave, color = LectorColors.Muted)
        }
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().aspectRatio(semanas / 7f)) {
            val paso = size.width / semanas
            val lado = paso * 0.78f
            val r = CornerRadius(lado * 0.28f)
            for (col in 0 until semanas) for (fila in 0 until 7) {
                // Días hacia atrás desde hoy para esta casilla.
                val atras = (semanas - 1 - col) * 7 + (hoyFila - fila)
                if (atras < 0 || atras >= dias.size) continue
                val n = dias[atras]
                val aparicion = ((t * (semanas + 4) - col) / 4f).coerceIn(0f, 1f)
                val c = if (n == 0) vacio else acento.copy(alpha = 0.28f + 0.72f * (n.toFloat() / maximo))
                // Pop con rebote (cada celda crece un poco más de la cuenta y vuelve), columna por columna.
                val e = if (aparicion >= 1f) 1f else (1f + 2.2f * (aparicion - 1f) * (aparicion - 1f) * (aparicion - 1f) + 1.2f * (aparicion - 1f) * (aparicion - 1f)).coerceIn(0f, 1.15f)
                val l2 = lado * e; val m = (lado - l2) / 2f
                drawRoundRect(c.copy(alpha = c.alpha * aparicion.coerceAtMost(1f)), Offset(col * paso + m, fila * paso + m), Size(l2, l2), r)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LText("hace ${semanas} semanas", EstiloClave, Modifier.weight(1f), color = LectorColors.Muted)
            listOf(0f, 0.35f, 0.65f, 1f).forEach { f ->
                Box(Modifier.padding(start = 3.dp).size(10.dp).clip(RoundedCornerShape(3.dp)).background(if (f == 0f) vacio else acento.copy(alpha = 0.28f + 0.72f * f)))
            }
        }
    }
}

