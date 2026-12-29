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
            Notificaciones.ACCION_REINTENTAR_DESCARGAS -> Descargas.reintentar(app)
            Notificaciones.ACCION_CANCELAR_DESCARGAS -> Descargas.cancelarTodo(app)
            Notificaciones.ACCION_MARCAR_LEIDOS -> {
                val f = i.getLongExtra("fuente", 0L)
                val u = i.getStringExtra("url") ?: return
                val caps = i.getStringArrayExtra("caps")?.toList().orEmpty()
                val r = goAsync()
                Thread {
                    runCatching {
                        val ext = com.example.lector.ext.ExtManager.obtener(app)
                        val alm = Almacen.obtener(app)
                        ext.marcarLeidos(f, u, caps)
                        val avances = AccionesCapitulos.trasMarcar(app, listOf(CapitulosDe(f, u, caps)), true)
                        alm.quitarActualizaciones(caps.map { "$f|$u|$it" }.toSet())
                        Notificaciones.quitarDeManga(app, i.getIntExtra("id_notif", 0))
                        // Android puede cerrar la app en cuanto acabe este aviso: primero se deja en el disco y luego se sube.
                        alm.guardarPendiente(); ext.guardarPendiente()
                        Persistencia.hilo.submit { }.get(5, java.util.concurrent.TimeUnit.SECONDS)
                        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(4_000) { AccionesCapitulos.subirProgreso(app, avances) } }
                    }
                    r.finish()
                }.start()
            }
        }
    }
}
