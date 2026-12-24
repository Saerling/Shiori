package com.example.lector.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em

// Inter en todos los textos de la app ().
val LectorFont: FontFamily = com.example.lector.Inter

/**
 * Tema actual (claro / oscuro / negro puro). Es estado de Compose: al cambiarlo, todo lo que lee [LectorColors]
 * se vuelve a pintar. Lo fija la actividad al arrancar y cada vez que cambia el ajuste o el modo del sistema.
 */
@Stable
object TemaActual {
    var oscuro by mutableStateOf(true)
    var puro by mutableStateOf(true)
}

/**
 * Colores de Silencio. Oscuro = grafito (como Obsidian): fondo #1E1E1E, superficies #262626 y líneas #363636.
 * Negro puro = lo mismo sobre negro. Claro = crema, como el papel de día. Son propiedades calculadas: siguen al tema.
 */
object LectorColors {
    private val o get() = TemaActual.oscuro
    private val p get() = TemaActual.puro
    private fun c(claro: Long, grafito: Long, negro: Long) = Color(if (!o) claro else if (p) negro else grafito)
    /** Muestra: colores de la forma [Muestra.forma] (1 = todo sobre la luz, 2 = con tarjetas). */
    private fun m(claro: Long, grafito: Long, negro: Long, d1: Long, n1: Long, d2: Long = d1, n2: Long = n1) = when (Muestra.forma) {
        0 -> c(claro, grafito, negro)
        1 -> Color(if (o) n1 else d1)
        else -> Color(if (o) n2 else d2)
    }

    val Bg: Color get() = when (Muestra.clave) { 1 -> Color.Black; 2 -> Color.White; else -> c(0xFFFBF8F1, 0xFF1E1E1E, 0xFF000000) }
    /** Campos, filas agrupadas y tarjetas. */
    val Card: Color get() = m(0xFFF2EDE2, 0xFF262626, 0xFF141414, 0x66FFFFFF, 0x14FFFFFF, 0xFFF8FAFF, 0xFF0D1428)
    /** Un escalón más (campo con foco, botones neutros). */
    val CardHigh: Color get() = m(0xFFE7E1D3, 0xFF303030, 0xFF222222, 0x99FFFFFF, 0x24FFFFFF, 0xFFE3EBFC, 0xFF1C2643)
    /** Fondo de hojas inferiores y menús. */
    val Hoja: Color get() = m(0xFFFBF8F1, 0xFF262626, 0xFF141414, 0xFFDFE9FF, 0xFF141C36, 0xFFF8FAFF, 0xFF0D1428)
    val HojaFila: Color get() = m(0xFFF2EDE2, 0xFF303030, 0xFF1E1E1E, 0x99FFFFFF, 0x14FFFFFF, 0xFFE9EFFC, 0xFF18213B)
    /** Tinte de lo que flota (barra, mini lector). */
    val Cristal: Color get() = m(0xFFF8F4EB, 0xFF262626, 0xFF161616, 0xFFDCE7FF, 0xFF141C36, 0xFFF8FAFF, 0xFF0D1428)
    val Glass: Color get() = Cristal.copy(alpha = 0.92f)
    val GlassBorder: Color get() = Linea
    val GlassBorderBrush: Brush get() = Brush.verticalGradient(listOf(Linea, Linea))
    val Text: Color get() = m(0xFF141311, 0xFFDCDDDE, 0xFFF2F2F2, 0xFF0B0B0C, 0xFFF5F7FF)
    val Muted: Color get() = m(0xFF6B665C, 0xFF999999, 0xFF8E8E93, 0xFF2F3A5C, 0xFFC2CDEB)
    val Pista: Color get() = m(0xFF928B7E, 0xFF6E6E6E, 0xFF636366, 0xFF3C4768, 0xFFA9B6DC)
    val PillFill: Color get() = CardHigh
    /** Línea finísima (estilo Obsidian). */
    val Linea: Color get() = m(0xFFE2DBCC, 0xFF363636, 0xFF262626, 0x1F0B1430, 0x1FFFFFFF)
    val Resalte: Color get() = Text.copy(alpha = 0.08f)
    val Iluminada: Color get() = Text.copy(alpha = 0.10f)
    val SobreImagen: Color get() = if (!o) Color(0x99FFFFFF) else Color(0x80000000)
    val IconoFila: Color get() = CardHigh
    val IconoFilaGlifo: Color get() = Text
    val Aviso: Color get() = c(0xFF111113, 0xFF303030, 0xFF222222)
    val Error: Color get() = if (Muestra.forma == 0) Color(0xFFE5534B) else if (o) Color(0xFFFF9C95) else Color(0xFFA31F1A)
}

/** Tipografía de Silencio: Inter, títulos grandes y apretados; metadatos en monoespaciada. */
object LectorType {
    private fun t(peso: FontWeight, tam: Int, alto: Int, esp: Double) = TextStyle(fontFamily = LectorFont, fontWeight = peso, fontSize = tam.sp, lineHeight = alto.sp, letterSpacing = esp.em)
    val Display = t(FontWeight.Bold, 32, 38, -0.035)
    val Hero = t(FontWeight.Bold, 24, 29, -0.025)
    val Section = t(FontWeight.SemiBold, 17, 22, -0.015)
    val Body = t(FontWeight.Normal, 15, 21, -0.005)
    val Label = t(FontWeight.Medium, 12, 16, 0.0)
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
}

/** Solo para la muestra del fondo. [clave]: 1 = fondo negro, 2 = fondo blanco; con las dos se separa lo que va encima. */
object Muestra {
    var forma by mutableStateOf(0)
    var clave by mutableStateOf(0)
    var prueba = false
    var hoja = false
    /** Aclara u oscurece un acento sacado de una portada hasta que se lea sobre la luz. */
    fun legible(c: Color): Color {
        if (!prueba || forma == 0) return c
        var r = c; val meta = if (TemaActual.oscuro) Color.White else Color.Black
        fun ok() = r.luminanciaM().let { if (TemaActual.oscuro) it >= 0.5f else it <= 0.055f }
        var k = 0; while (!ok() && k++ < 30) r = androidx.compose.ui.graphics.lerp(r, meta, 0.08f)
        return r
    }
    private fun Color.luminanciaM(): Float { fun f(v: Float) = if (v <= .03928f) v / 12.92f else Math.pow(((v + .055f) / 1.055f).toDouble(), 2.4).toFloat(); return .2126f * f(red) + .7152f * f(green) + .0722f * f(blue) }
}
