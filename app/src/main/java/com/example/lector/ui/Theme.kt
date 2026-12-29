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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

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
    /** El tema elegido lleva la luz (Día, Noche y Sistema); Negro y Grafito, no. */
    var luz by mutableStateOf(true)
    /** La luz de la portada es el fondo de toda la app. */
    val conLuz: Boolean get() = luz || !oscuro

    fun fijar(modo: com.example.lector.ModoTema, sistemaOscuro: Boolean) {
        oscuro = when (modo) { com.example.lector.ModoTema.SISTEMA -> sistemaOscuro; com.example.lector.ModoTema.CLARO -> false; else -> true }
        puro = modo != com.example.lector.ModoTema.OSCURO
        luz = modo != com.example.lector.ModoTema.OSCURO && modo != com.example.lector.ModoTema.OSCURO_PURO
    }
}

/**
 * Colores de Silencio. Son propiedades calculadas: siguen al tema.
 *  - Día y Noche: la luz de la portada es el fondo (ui/Fondo.kt) y las tarjetas son vidrio mate que la deja pasar. Los
 *    textos se midieron sobre el peor punto de la luz con su grano: 4,5 o más.
 *  - Grafito (como Obsidian: #1E1E1E, #262626, #363636) y Negro puro: sin luz.
 * [Card] y [CardHigh] son translúcidas con la luz: lo que tapa otra cosa (diálogos, menús, filas que se arrastran) usa [Hoja].
 */
object LectorColors {
    private val o get() = TemaActual.oscuro
    private val p get() = TemaActual.puro
    private fun c(dia: Long, noche: Long, grafito: Long, negro: Long) = Color(if (!o) dia else if (TemaActual.luz) noche else if (p) negro else grafito)

    /** Color medio del fondo. Para pintar una pantalla: fondoPantalla(); para una cabecera fija: fondoCabecera(). */
    val Bg: Color get() = c(0xFFDCE7FF, 0xFF10182F, 0xFF1E1E1E, 0xFF000000)
    /** Campos, filas agrupadas y tarjetas. */
    val Card: Color get() = c(0x66FFFFFF, 0x14FFFFFF, 0xFF262626, 0xFF141414)
    /** Un escalón más (campo con foco, botones neutros). */
    val CardHigh: Color get() = c(0x99FFFFFF, 0x24FFFFFF, 0xFF303030, 0xFF222222)
    /** Fondo de hojas inferiores y menús. */
    val Hoja: Color get() = c(0xFFDFE9FF, 0xFF141C36, 0xFF262626, 0xFF141414)
    val HojaFila: Color get() = c(0x99FFFFFF, 0x14FFFFFF, 0xFF303030, 0xFF1E1E1E)
    /** Tinte de lo que flota (barra, mini lector). */
    val Cristal: Color get() = c(0xFFDCE7FF, 0xFF141C36, 0xFF262626, 0xFF161616)
    val Glass: Color get() = Cristal.copy(alpha = 0.92f)
    val GlassBorder: Color get() = Linea
    val GlassBorderBrush: Brush get() = Brush.verticalGradient(listOf(Linea, Linea))
    val Text: Color get() = c(0xFF0B0B0C, 0xFFF5F7FF, 0xFFDCDDDE, 0xFFF2F2F2)
    val Muted: Color get() = c(0xFF2F3A5C, 0xFFC2CDEB, 0xFF999999, 0xFF8E8E93)
    val Pista: Color get() = c(0xFF3C4768, 0xFFBDC9EA, 0xFF6E6E6E, 0xFF636366)
    val PillFill: Color get() = CardHigh
    /** El carril vacío de un deslizador: de día, blanco sobre un panel claro no se veía. */
    val Carril: Color get() = if (o) PillFill else Color(0x2E0B1430)
    /** Línea finísima (estilo Obsidian). */
    val Linea: Color get() = c(0x1F0B1430, 0x1FFFFFFF, 0xFF363636, 0xFF262626)
    val Resalte: Color get() = Text.copy(alpha = 0.08f)
    val Iluminada: Color get() = Text.copy(alpha = 0.10f)
    val SobreImagen: Color get() = if (!o) Color(0x99FFFFFF) else Color(0x80000000)
    val IconoFila: Color get() = CardHigh
    val IconoFilaGlifo: Color get() = Text
    val Aviso: Color get() = c(0xFF111113, 0xFF222C4A, 0xFF303030, 0xFF222222)
    val Error: Color get() = c(0xFF7A0F0D, 0xFFFF9C95, 0xFFE5534B, 0xFFE5534B)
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

/** El mismo color, más tenue. (Con la luz las tarjetas ya son translúcidas: `copy(alpha = …)` las volvería más fuertes.) */
fun Color.tenue(f: Float): Color = copy(alpha = alpha * f)

/** Un acento cualquiera (el elegido o el que sale de una portada), oscurecido o aclarado lo justo para leerse sobre la luz. */
fun legibleSobreLuz(c: Color): Color {
    if (!TemaActual.conLuz) return c
    val oscuro = TemaActual.oscuro
    var r = c
    repeat(30) { if (if (oscuro) r.luminance() < 0.5f else r.luminance() > 0.052f) r = lerp(r, if (oscuro) Color.White else Color.Black, 0.08f) }
    return r
}
