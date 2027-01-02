package com.example.lector.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun trazo(nombre: String, vararg trazados: String, lleno: Boolean = false): ImageVector =
    ImageVector.Builder(name = nombre, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        // «!» delante: un punto que va relleno.
        trazados.forEach { t ->
            addPath(
                addPathNodes(t.removePrefix("!")),
                fill = if (lleno || t.startsWith("!")) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

/**
 * Los iconos de la muestra: una línea de 1,9 sobre 24, puntas redondas, sin relleno.
 * Los dibujos son de Lucide (ISC), menos unos pocos hechos para estas apps.
 */
object Trazos {
    val Casa: ImageVector by lazy { trazo("Casa", "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8", "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z") }
    val Lista: ImageVector by lazy { trazo("Lista", "M3 5h.01", "M3 12h.01", "M3 19h.01", "M8 5h13", "M8 12h13", "M8 19h13") }
    val Campana: ImageVector by lazy { trazo("Campana", "M10.268 21a2 2 0 0 0 3.464 0", "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326") }
    val Calendario: ImageVector by lazy { trazo("Calendario", "M8 2v3", "M16 2v3", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M3 9h18") }
    val Tuerca: ImageVector by lazy { trazo("Tuerca", "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val Lupa: ImageVector by lazy { trazo("Lupa", "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z", "M20 20l-4.3-4.3") }
    val Mas: ImageVector by lazy { trazo("Mas", "M12 5v14M5 12h14") }
    val Menos: ImageVector by lazy { trazo("Menos", "M5 12h14") }
    val Cerrar: ImageVector by lazy { trazo("Cerrar", "M6 6l12 12M18 6 6 18") }
    val Atras: ImageVector by lazy { trazo("Atras", "M19 12H5M11 6l-6 6 6 6") }
    val Derecha: ImageVector by lazy { trazo("Derecha", "M9 6l6 6-6 6") }
    val Izquierda: ImageVector by lazy { trazo("Izquierda", "M15 6l-6 6 6 6") }
    val AbajoPunta: ImageVector by lazy { trazo("AbajoPunta", "M6 9l6 6 6-6") }
    val Adelante: ImageVector by lazy { trazo("Adelante", "M5 12h14M13 6l6 6-6 6") }
    val Subir: ImageVector by lazy { trazo("Subir", "M12 19V6M6.5 11.5 12 6l5.5 5.5") }
    val Bajar: ImageVector by lazy { trazo("Bajar", "M12 5v13M6.5 12.5 12 18l5.5-5.5") }
    val Recargar: ImageVector by lazy { trazo("Recargar", "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8", "M21 3v5h-5", "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16", "M8 16H3v5") }
    val Otra: ImageVector by lazy { trazo("Otra", "M19 12a7 7 0 1 1-2.2-5.1M19 4.5v4h-4") }
    val Deshacer: ImageVector by lazy { trazo("Deshacer", "M9 14 4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5 5.5 5.5 0 0 1-5.5 5.5H11") }
    val Listo: ImageVector by lazy { trazo("Listo", "M5 12.5l4.5 4.5L19 7.5") }
    val Visto: ImageVector by lazy { trazo("Visto", "M20 6 9 17l-5-5") }
    val Doble: ImageVector by lazy { trazo("Doble", "M18 6 7 17l-5-5", "m22 10-7.5 7.5L13 16") }
    val Papelera: ImageVector by lazy { trazo("Papelera", "M5 7h14M10 7V4.5h4V7M7 7l1 12.5h8L17 7") }
    val Lapiz: ImageVector by lazy { trazo("Lapiz", "M5 19l1-4L16 5l3 3L9 18l-4 1Z") }
    val Foto: ImageVector by lazy { trazo("Foto", "M4 8.5a2 2 0 0 1 2-2h2L9.5 4.5h5L16 6.5h2a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2Z", "M8.7 12.5a3.3 3.3 0 1 0 6.6 0a3.3 3.3 0 1 0 -6.6 0z") }
    val Imagen: ImageVector by lazy { trazo("Imagen", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21") }
    val Libro: ImageVector by lazy { trazo("Libro", "M12 5v16", "M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0-1.999-2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0-4-2H4a2 2 0 0 0-2 2v12a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2 5 5 0 0 1 4-2z") }
    val Compartir: ImageVector by lazy { trazo("Compartir", "M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M8.59 13.51L15.42 17.49", "M15.41 6.51L8.59 10.49") }
    val Marcador: ImageVector by lazy { trazo("Marcador", "M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1-1.496.868l-4.512-2.578a2 2 0 0 0-1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2-2z") }
    val Reloj: ImageVector by lazy { trazo("Reloj", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "M12 6v6l4 2") }
    val Embudo: ImageVector by lazy { trazo("Embudo", "M10 20a1 1 0 0 0 .553.895l2 1A1 1 0 0 0 14 21v-7a2 2 0 0 1 .517-1.341L21.74 4.67A1 1 0 0 0 21 3H3a1 1 0 0 0-.742 1.67l7.225 7.989A2 2 0 0 1 10 14z") }
    val Puntos: ImageVector by lazy { trazo("Puntos", "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M11 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M11 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z") }
    val Asa: ImageVector by lazy { trazo("Asa", "M8 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M8 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M8 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M14 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M14 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M14 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z") }
    val Ojo: ImageVector by lazy { trazo("Ojo", "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val OjoNo: ImageVector by lazy { trazo("OjoNo", "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.8 10.8 0 0 1-1.444 2.49", "M14.084 14.158a3 3 0 0 1-4.242-4.242", "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143", "m2 2 20 20") }
    val Aviso: ImageVector by lazy { trazo("Aviso", "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3", "M12 9v4", "M12 17h.01") }
    val Info: ImageVector by lazy { trazo("Info", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "M12 16v-4", "M12 8h.01") }
    val Corazon: ImageVector by lazy { trazo("Corazon", "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5") }
    val Estrella: ImageVector by lazy { trazo("Estrella", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.12 2.12 0 0 0 1.597-1.16z") }
    val Play: ImageVector by lazy { trazo("Play", "M8 5.5v13l10.5-6.5Z") }
    val Pausa: ImageVector by lazy { trazo("Pausa", "M8.5 6v12M15.5 6v12") }
    val Globo: ImageVector by lazy { trazo("Globo", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20", "M2 12h20") }
    val Candado: ImageVector by lazy { trazo("Candado", "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2z", "M7 11V7a5 5 0 0 1 10 0v4") }
    val Llave: ImageVector by lazy { trazo("Llave", "M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.106-3.105c.32-.322.863-.22.983.218a6 6 0 0 1-8.259 7.057l-7.91 7.91a1 1 0 0 1-2.999-3l7.91-7.91a6 6 0 0 1 7.057-8.259c.438.12.54.662.219.984z") }
    val Caja: ImageVector by lazy { trazo("Caja", "M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z", "m3.3 7 8.7 5 8.7-5", "M12 22V12") }
    val Nube: ImageVector by lazy { trazo("Nube", "M12 13v8", "M5 16.75A7 7 0 1 1 15.71 9h1.79a4.5 4.5 0 0 1 1.5 8.742", "m9 16 3-3 3 3") }
    val Subida: ImageVector by lazy { trazo("Subida", "M12 3v12", "m17 8-5-5-5 5", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4") }
    val Bajada: ImageVector by lazy { trazo("Bajada", "M12 15V3", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "m7 10 5 5 5-5") }
    val Archivo: ImageVector by lazy { trazo("Archivo", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z", "M14 2v5a1 1 0 0 0 1 1h5", "M10 9H8", "M16 13H8", "M16 17H8") }
    val Carpeta: ImageVector by lazy { trazo("Carpeta", "M4 7.5a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2Z") }
    val CarpetaMas: ImageVector by lazy { trazo("CarpetaMas", "M12 10v6", "M9 13h6", "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z") }
    val Archivar: ImageVector by lazy { trazo("Archivar", "M3 3h18a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-18a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z", "M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8", "M10 12h4") }
    val Barras: ImageVector by lazy { trazo("Barras", "M3 3v16a2 2 0 0 0 2 2h16", "M18 17V9", "M13 17V5", "M8 17v-3") }
    val Mover: ImageVector by lazy { trazo("Mover", "m18 8 4 4-4 4", "M2 12h20", "m6 8-4 4 4 4") }
    val Orden: ImageVector by lazy { trazo("Orden", "m21 16-4 4-4-4", "M17 20V4", "m3 8 4-4 4 4", "M7 4v16") }
    val Dado: ImageVector by lazy { trazo("Dado", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M16 8h.01", "M8 8h.01", "M8 16h.01", "M16 16h.01", "M12 12h.01") }
    val Cuadricula: ImageVector by lazy { trazo("Cuadricula", "M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z", "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z", "M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z", "M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z") }
    val Cuadro: ImageVector by lazy { trazo("Cuadro", "M7 6h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1Z") }
    val Fuego: ImageVector by lazy { trazo("Fuego", "M12 4c.5 3 5 5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 .3 1.5 1 2 1.5 2C11 10 10 7 12 4Z") }
    val Capas: ImageVector by lazy { trazo("Capas", "M12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83z", "M2 12a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 12", "M2 17a1 1 0 0 0 .58.91l8.6 3.91a2 2 0 0 0 1.65 0l8.58-3.9A1 1 0 0 0 22 17") }
    val Columnas: ImageVector by lazy { trazo("Columnas", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M12 3v18") }
    val Idiomas: ImageVector by lazy { trazo("Idiomas", "m5 8 6 6", "m4 14 6-6 2-3", "M2 5h12", "M7 2h1", "m22 22-5-10-5 10", "M14 18h6") }
    val Galleta: ImageVector by lazy { trazo("Galleta", "M11 17h.01", "M11.496 2c.324-.016.558.292.529.615a4 4 0 0 0 4.235 4.368.713.713 0 0 1 .758.757 4 4 0 0 0 4.366 4.237c.323-.03.63.204.614.527a10 10 0 0 1-2.915 6.566A1 1 0 1 1 4.93 4.918 10 10 0 0 1 11.496 2", "M12 12h.01", "M16 16h.01", "M16 3h.01", "M21 4h.01", "M21 8h.01", "M7 14h.01", "M9 8h.01") }
    val Enchufe: ImageVector by lazy { trazo("Enchufe", "M12 22v-5", "M15 8V2", "M17 8a1 1 0 0 1 1 1v4a4 4 0 0 1-4 4h-4a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1z", "M9 8V2") }
    val Bicho: ImageVector by lazy { trazo("Bicho", "M12 20v-9", "M14 7a4 4 0 0 1 4 4v3a6 6 0 0 1-12 0v-3a4 4 0 0 1 4-4z", "M14.12 3.88 16 2", "M21 21a4 4 0 0 0-3.81-4", "M21 5a4 4 0 0 1-3.55 3.97", "M22 13h-4", "M3 21a4 4 0 0 1 3.81-4", "M3 5a4 4 0 0 0 3.55 3.97", "M6 13H2", "m8 2 1.88 1.88", "M9 7.13V6a3 3 0 1 1 6 0v1.13") }
    val Paleta: ImageVector by lazy { trazo("Paleta", "M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z", "!M13 6.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "!M17 10.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "!M6 12.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "!M8 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z") }
    val Sol: ImageVector by lazy { trazo("Sol", "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M12 3v1.5M12 19.5V21M3 12h1.5M19.5 12H21M5.6 5.6l1 1M17.4 17.4l1 1M18.4 5.6l-1 1M6.6 17.4l-1 1") }
    val Agrandar: ImageVector by lazy { trazo("Agrandar", "M15 3h6v6", "m21 3-7 7", "m3 21 7-7", "M9 21H3v-6") }
    val Rama: ImageVector by lazy { trazo("Rama", "M9 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M3 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M15 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M18 9v2c0 .6-.4 1-1 1H7c-.6 0-1-.4-1-1V9", "M12 12v3") }
    val Personas: ImageVector by lazy { trazo("Personas", "M14 22v-1a3 3 0 0 0-3-3H5a3 3 0 0 0-3 3v1", "M22 16v-1a3 3 0 0 0-3-3h-4", "M13 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M5 11a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val Persona: ImageVector by lazy { trazo("Persona", "M7 8a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z", "M20 21a8 8 0 0 0-16 0") }
    val Copiar: ImageVector by lazy { trazo("Copiar", "M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2z", "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2") }
    val Brillos: ImageVector by lazy { trazo("Brillos", "M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z", "M20 2v4", "M22 4h-4", "M2 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z") }
    val Rayo: ImageVector by lazy { trazo("Rayo", "M15.914 4a1.5 1.5 0 0 0-2.474-1.561l-9 9A1.5 1.5 0 0 0 5.5 14h4.002a.5.5 0 0 1 .471.666L8.086 20a1.5 1.5 0 0 0 2.475 1.56l9-9A1.5 1.5 0 0 0 18.5 10h-3.997a.5.5 0 0 1-.472-.667z") }
    val Brujula: ImageVector by lazy { trazo("Brujula", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "m16.24 7.76-1.804 5.411a2 2 0 0 1-1.265 1.265L7.76 16.24l1.804-5.411a2 2 0 0 1 1.265-1.265z") }
    val Huella: ImageVector by lazy { trazo("Huella", "M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4", "M14 13.12c0 2.38 0 6.38-1 8.88", "M17.29 21.02c.12-.6.43-2.3.5-3.02", "M2 12a10 10 0 0 1 18-6", "M2 16h.01", "M21.8 16c.2-2 .131-5.354 0-6", "M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2", "M8.65 22c.21-.66.45-1.32.57-2", "M9 6.8a6 6 0 0 1 9 5.2v2") }
    val Telefono: ImageVector by lazy { trazo("Telefono", "M13.832 16.568a1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 6.392 6.384") }
    val Nota: ImageVector by lazy { trazo("Nota", "M2 6h4", "M2 10h4", "M2 14h4", "M2 18h4", "M6 2h12a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2z", "M9.5 8h5", "M9.5 12H16", "M9.5 16H14") }
    val Objetivo: ImageVector by lazy { trazo("Objetivo", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M3 7V5a2 2 0 0 1 2-2h2", "M17 3h2a2 2 0 0 1 2 2v2", "M21 17v2a2 2 0 0 1-2 2h-2", "M7 21H5a2 2 0 0 1-2-2v-2") }
    val Enlace: ImageVector by lazy { trazo("Enlace", "m11 6 1.5-1.5a5 5 0 0 1 8.415 3.51A5 5 0 0 1 19.5 11.5L18 13", "m13 18-1.5 1.5a5 5 0 0 1-8.415-3.51A5 5 0 0 1 4.5 12.5L6 11", "m9 15 6-6") }
    val Mano: ImageVector by lazy { trazo("Mano", "M12 2h0a7 7 0 0 1 7 7v6a7 7 0 0 1 -7 7h0a7 7 0 0 1 -7 -7v-6a7 7 0 0 1 7 -7z", "M12 6v4") }
    val Girar: ImageVector by lazy { trazo("Girar", "m17 2 4 4-4 4", "M3 11v-1a4 4 0 0 1 4-4h14", "m7 22-4-4 4-4", "M21 13v1a4 4 0 0 1-4 4H3") }
    val Filtros: ImageVector by lazy { trazo("Filtros", "M10 5H3", "M12 19H3", "M14 3v4", "M16 17v4", "M21 12h-9", "M21 19h-5", "M21 5h-7", "M8 10v4", "M8 12H3") }
    val Impresora: ImageVector by lazy { trazo("Impresora", "M19 17V5a2 2 0 0 0-2-2H4", "M8 21h12a2 2 0 0 0 2-2v-1a1 1 0 0 0-1-1H11a1 1 0 0 0-1 1v1a2 2 0 1 1-4 0V5a2 2 0 1 0-4 0v2a1 1 0 0 0 1 1h3") }
    val Etiqueta: ImageVector by lazy { trazo("Etiqueta", "M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z", "!M7 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z") }
    val Luna: ImageVector by lazy { trazo("Luna", "M20.985 12.486a9 9 0 1 1-9.473-9.472c.405-.022.617.46.402.803a6 6 0 0 0 8.268 8.268c.344-.215.825-.004.803.401") }
    val Mapa: ImageVector by lazy { trazo("Mapa", "M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0", "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val Hecho: ImageVector by lazy { trazo("Hecho", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M8.3 12.3l2.5 2.5 4.900-5") }
    val Sumar: ImageVector by lazy { trazo("Sumar", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 8v8M8 12h8") }
    val Parar: ImageVector by lazy { trazo("Parar", "M8.500 7h7a1.500 1.500 0 0 1 1.500 1.500v7a1.500 1.500 0 0 1 -1.500 1.500h-7a1.500 1.500 0 0 1 -1.500 -1.500v-7a1.500 1.500 0 0 1 1.500 -1.500z", lleno = true) }
    val ArribaPunta: ImageVector by lazy { trazo("ArribaPunta", "M6 15l6-6 6 6") }

    // Los mismos, llenos: la pestaña elegida, el corazón puesto, la marca puesta.
    val CasaLleno: ImageVector by lazy { trazo("CasaLleno", "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8", "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", lleno = true) }
    val ListaLleno: ImageVector by lazy { trazo("ListaLleno", "M3 5h.01", "M3 12h.01", "M3 19h.01", "M8 5h13", "M8 12h13", "M8 19h13", lleno = true) }
    val CampanaLleno: ImageVector by lazy { trazo("CampanaLleno", "M10.268 21a2 2 0 0 0 3.464 0", "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326", lleno = true) }
    val CalendarioLleno: ImageVector by lazy { trazo("CalendarioLleno", "M8 2v3", "M16 2v3", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M3 9h18", lleno = true) }
    val TuercaLleno: ImageVector by lazy { trazo("TuercaLleno", "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", lleno = true) }
    val CorazonLleno: ImageVector by lazy { trazo("CorazonLleno", "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5", lleno = true) }
    val EstrellaLleno: ImageVector by lazy { trazo("EstrellaLleno", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.12 2.12 0 0 0 1.597-1.16z", lleno = true) }
    val MarcadorLleno: ImageVector by lazy { trazo("MarcadorLleno", "M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1-1.496.868l-4.512-2.578a2 2 0 0 0-1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2-2z", lleno = true) }
    val PlayLleno: ImageVector by lazy { trazo("PlayLleno", "M8 5.5v13l10.5-6.5Z", lleno = true) }
}

/**
 * Los nombres que ya usaba la app, con los trazos de la muestra. Así ninguna pantalla se queda con los iconos rellenos de antes.
 */
internal object Icons {
    object Rounded {
        val Refresh get() = Trazos.Recargar
        val Check get() = Trazos.Listo
        val Done get() = Trazos.Listo
        val Delete get() = Trazos.Papelera
        val Add get() = Trazos.Mas
        val Search get() = Trazos.Lupa
        val Close get() = Trazos.Cerrar
        val Clear get() = Trazos.Cerrar
        val Share get() = Trazos.Compartir
        val ArrowForward get() = Trazos.Adelante
        val ArrowBack get() = Trazos.Atras
        val Settings get() = Trazos.Tuerca
        val Info get() = Trazos.Info
        val Warning get() = Trazos.Aviso
        val Menu get() = Trazos.Lista
        val List get() = Trazos.Lista
        val Star get() = Trazos.Estrella
        val PlayArrow get() = Trazos.PlayLleno
        val MoreVert get() = Trazos.Puntos
        val KeyboardArrowRight get() = Trazos.Derecha
        val KeyboardArrowLeft get() = Trazos.Izquierda
        val KeyboardArrowDown get() = Trazos.AbajoPunta
        val KeyboardArrowUp get() = Trazos.ArribaPunta
        val Lock get() = Trazos.Candado
        val Edit get() = Trazos.Lapiz
        val Create get() = Trazos.Lapiz
        val DateRange get() = Trazos.Calendario
        val Home get() = Trazos.CasaLleno
        val Person get() = Trazos.Persona
        val Notifications get() = Trazos.Campana
        val FavoriteBorder get() = Trazos.Corazon
        val Favorite get() = Trazos.CorazonLleno
        val CheckCircle get() = Trazos.Hecho
        val AddCircle get() = Trazos.Sumar
        val Build get() = Trazos.Llave
        val Place get() = Trazos.Mapa
        val Face get() = Trazos.Info
        val AccountBox get() = Trazos.Imagen
    }
}
