package com.example.lector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Manga con capítulos nuevos tras una revisión (para los avisos por manga). */
data class NuevosDeManga(
    val comicId: String, val titulo: String, val fuenteId: Long, val urlManga: String,
    val capitulos: List<com.example.lector.ext.CapituloFuente>,
)

/** Botones de las notificaciones: cancelar la revisión, pausar/seguir/cancelar descargas, marcar leído. */
class ReceptorNotificaciones : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val app = ctx.applicationContext
        when (i.action) {
            Notificaciones.ACCION_CANCELAR_REVISION -> Actualizador.cancelar(app)
            Notificaciones.ACCION_PAUSAR_DESCARGAS -> Descargas.pausar(app)
            Notificaciones.ACCION_REANUDAR_DESCARGAS -> Descargas.reanudar(app)
            Notificaciones.ACCION_CANCELAR_DESCARGAS -> Descargas.cancelarTodo(app)
            Notificaciones.ACCION_MARCAR_LEIDOS -> {
                val f = i.getLongExtra("fuente", 0L)
                val u = i.getStringExtra("url") ?: return
                val caps = i.getStringArrayExtra("caps")?.toList().orEmpty()
                val r = goAsync()
                Thread {
                    runCatching {
                        val ext = com.example.lector.ext.ExtManager.obtener(app)
                        ext.marcarLeidos(f, u, caps)
                        val alm = Almacen.obtener(app)
                        alm.quitarActualizaciones(caps.map { "$f|$u|$it" }.toSet())
                    }
                    Notificaciones.quitar(app, i.getIntExtra("id_notif", 0))
                    r.finish()
                }.start()
            }
        }
    }
}
