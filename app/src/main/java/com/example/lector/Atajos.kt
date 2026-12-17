package com.example.lector

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Atajos del icono (mantener pulsado el icono de Shiori), como los de Mihon/Komikku: Biblioteca, Actualizaciones,
 * Historial y Explorar. Se publican como dinámicos para que sirvan con cualquier sufijo del paquete (.silencio).
 */
object Atajos {
    const val DESTINO_BIBLIOTECA = "biblioteca"
    const val DESTINO_HISTORIAL = "historial"

    fun publicar(ctx: Context) = runCatching {
        fun atajo(id: String, corto: String, largo: String, icono: Int, destino: String) =
            ShortcutInfoCompat.Builder(ctx, id).setShortLabel(corto).setLongLabel(largo)
                .setIcon(IconCompat.createWithResource(ctx, icono))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("destino", destino)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                .build()
        val lista = listOf(
            atajo("biblioteca", "Biblioteca", "Abrir la biblioteca", R.drawable.ic_atajo_biblioteca, DESTINO_BIBLIOTECA),
            atajo("actualizaciones", "Actualizaciones", "Capítulos nuevos", R.drawable.ic_atajo_novedades, Notificaciones.DESTINO_ACTUALIZACIONES),
            atajo("historial", "Historial", "Seguir leyendo", R.drawable.ic_atajo_historial, DESTINO_HISTORIAL),
            atajo("explorar", "Explorar", "Fuentes y extensiones", R.drawable.ic_atajo_explorar, Notificaciones.DESTINO_EXTENSIONES),
        )
        ShortcutManagerCompat.setDynamicShortcuts(ctx, lista)
    }
}
