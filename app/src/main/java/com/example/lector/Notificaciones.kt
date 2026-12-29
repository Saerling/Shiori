package com.example.lector

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo

/** Canales, identificadores y ayudas para las notificaciones (actualizaciones, descargas, extensiones, copias). */
object Notificaciones {
    const val CANAL_PROGRESO = "progreso"
    const val CANAL_CAPITULOS = "capitulos_nuevos"
    const val CANAL_DESCARGAS = "descargas"
    const val CANAL_EXTENSIONES = "extensiones"
    const val CANAL_COPIAS = "copias"

    const val ID_DESCARGAS = 101
    const val ID_ACTUALIZANDO = 102
    const val ID_CAPITULOS = 103
    const val ID_EXTENSIONES = 104
    const val ID_COPIA = 105
    const val ID_DESCARGAS_FIN = 106
    const val ID_APP = 107
    const val ID_ERRORES = 108
    const val ID_COPIA_AVANCE = 109

    const val GRUPO_CAPITULOS = "com.example.lector.CAPITULOS"

    /** Destinos que entiende MainActivity (extra "destino" del intent). */
    const val DESTINO_ACTUALIZACIONES = "actualizaciones"
    const val DESTINO_DESCARGAS = "descargas"
    const val DESTINO_EXTENSIONES = "extensiones"
    const val DESTINO_DATOS = "datos"
    const val DESTINO_ERRORES = "errores_act"
    /** «manga:<id de la biblioteca>»: abre la ficha de ese manga. */
    const val DESTINO_MANGA = "manga:"

    fun crearCanales(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CANAL_PROGRESO, "Progreso de la biblioteca", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Mientras se buscan capítulos nuevos"; setShowBadge(false) },
                NotificationChannel(CANAL_CAPITULOS, "Capítulos nuevos", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Cuando salen capítulos de los mangas de tu biblioteca" },
                NotificationChannel(CANAL_DESCARGAS, "Descargas", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Progreso de las descargas de capítulos"; setShowBadge(false) },
                NotificationChannel(CANAL_EXTENSIONES, "Extensiones", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Extensiones con una versión nueva" },
                NotificationChannel(CANAL_COPIAS, "Copias de seguridad", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Avance y resultado de las copias de seguridad"; setShowBadge(false) },
            ),
        )
    }

    fun abrirApp(ctx: Context, destino: String?, codigo: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (destino != null) i.putExtra("destino", destino)
        return PendingIntent.getActivity(ctx, codigo, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun base(ctx: Context, canal: String): NotificationCompat.Builder =
        NotificationCompat.Builder(ctx, canal)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(0xFFFA233B.toInt())
            // Seguridad → «Ocultar el contenido de las notificaciones»: no se ve en la pantalla de bloqueo.
            .setVisibility(
                if (ctx.getSharedPreferences("lector", Context.MODE_PRIVATE).getBoolean("ocultar_notif", false)) NotificationCompat.VISIBILITY_SECRET
                else NotificationCompat.VISIBILITY_PRIVATE,
            )

    fun progreso(
        ctx: Context, canal: String, titulo: String, texto: String, hechas: Int, total: Int, destino: String?, id: Int,
        acciones: List<NotificationCompat.Action> = emptyList(), detalle: String? = null,
    ): Notification =
        base(ctx, canal)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setLargeIcon(iconoApp(ctx))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(total.coerceAtLeast(0), hechas.coerceIn(0, total.coerceAtLeast(0)), total <= 0)
            .setContentIntent(abrirApp(ctx, destino, id))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .apply {
                if (detalle != null && !oculto(ctx)) setStyle(NotificationCompat.BigTextStyle().bigText(detalle))
                acciones.forEach { addAction(it) }
            }
            .build()

    /** Seguridad → «Ocultar el contenido de las notificaciones». */
    fun oculto(ctx: Context): Boolean =
        ctx.getSharedPreferences("lector", Context.MODE_PRIVATE).getBoolean("ocultar_notif", false)

    // ---- Imágenes (como Komikku: el icono de la app grande y la portada del manga en cada aviso) ----
    @Volatile private var icono: android.graphics.Bitmap? = null

    fun iconoApp(ctx: Context): android.graphics.Bitmap? = icono ?: runCatching {
        val d = androidx.core.content.ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher) ?: return null
        val lado = (64 * ctx.resources.displayMetrics.density).toInt()
        android.graphics.Bitmap.createBitmap(lado, lado, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            val c = android.graphics.Canvas(b)
            d.setBounds(0, 0, lado, lado); d.draw(c)
        }
    }.getOrNull()?.also { icono = it }

    /** Portada guardada de un manga de la biblioteca, reducida (las notificaciones no aceptan imágenes grandes). */
    fun portada(ctx: Context, comicId: String, ladoMax: Int = 512): android.graphics.Bitmap? = runCatching {
        val f = Almacen.obtener(ctx).portadaDe(comicId)
        if (!f.exists()) return null
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        var m = 1
        while (maxOf(o.outWidth, o.outHeight) / (m * 2) >= ladoMax) m *= 2
        android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = m })
    }.getOrNull()

    // ---- Acciones (las recibe [ReceptorNotificaciones]) ----
    const val ACCION_CANCELAR_REVISION = "com.example.lector.CANCELAR_REVISION"
    const val ACCION_PAUSAR_DESCARGAS = "com.example.lector.PAUSAR_DESCARGAS"
    const val ACCION_REANUDAR_DESCARGAS = "com.example.lector.REANUDAR_DESCARGAS"
    const val ACCION_REINTENTAR_DESCARGAS = "com.example.lector.REINTENTAR_DESCARGAS"
    const val ACCION_CANCELAR_DESCARGAS = "com.example.lector.CANCELAR_DESCARGAS"
    const val ACCION_MARCAR_LEIDOS = "com.example.lector.MARCAR_LEIDOS"

    fun accion(ctx: Context, icono: Int, texto: String, accion: String, codigo: Int, extras: (Intent) -> Unit = {}): NotificationCompat.Action {
        val i = Intent(ctx, ReceptorNotificaciones::class.java).setAction(accion).also(extras)
        val pi = PendingIntent.getBroadcast(ctx, codigo, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action.Builder(icono, texto, pi).build()
    }

    fun cancelarRevision(ctx: Context) = accion(ctx, android.R.drawable.ic_menu_close_clear_cancel, "Cancelar", ACCION_CANCELAR_REVISION, 9001)

    /**
     * Capítulos nuevos como Komikku: un aviso resumen agrupado y, debajo, uno por manga con su portada,
     * «Marcar como leído» y «Ver capítulos». Pulsar el de un manga abre su ficha.
     */
    fun capitulosNuevos(ctx: Context, mangas: List<NuevosDeManga>) {
        if (mangas.isEmpty()) return
        val total = mangas.sumOf { it.capitulos.size }
        val ocultar = oculto(ctx)
        val resumen = base(ctx, CANAL_CAPITULOS)
            .setContentTitle(if (total == 1) "1 capítulo nuevo" else "$total capítulos nuevos")
            .setContentText(
                if (ocultar) "En " + com.example.lector.ui.plural(mangas.size, "manga", "mangas")
                else if (mangas.size == 1) mangas.first().titulo else "${mangas.size} mangas con novedades",
            )
            .setLargeIcon(iconoApp(ctx))
            .setNumber(total)
            .setGroup(GRUPO_CAPITULOS)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(abrirApp(ctx, DESTINO_ACTUALIZACIONES, ID_CAPITULOS))
            .setAutoCancel(true)
            .apply {
                if (!ocultar && mangas.size > 1) {
                    val st = NotificationCompat.InboxStyle()
                    mangas.take(6).forEach { st.addLine("${it.titulo.take(40)} · ${it.capitulos.size}") }
                    if (mangas.size > 6) st.setSummaryText("y ${mangas.size - 6} más")
                    setStyle(st)
                }
            }
            .build()
        mostrar(ctx, ID_CAPITULOS, resumen)
        if (ocultar) return
        // Como mucho 20 avisos sueltos (Android agrupa y recorta igualmente).
        mangas.take(20).forEach { m ->
            val id = 20_000 + (m.comicId.hashCode() and 0x7FFF)
            val texto = describir(m.capitulos.map { it.nombre })
            val img = portada(ctx, m.comicId)
            val n = base(ctx, CANAL_CAPITULOS)
                .setContentTitle(m.titulo)
                .setContentText(texto)
                .setLargeIcon(img ?: iconoApp(ctx))
                .setStyle(
                    if (img != null) NotificationCompat.BigPictureStyle().bigPicture(img)
                        .bigLargeIcon(null as android.graphics.Bitmap?).setSummaryText(texto)
                    else NotificationCompat.BigTextStyle().bigText(texto),
                )
                .setGroup(GRUPO_CAPITULOS)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(abrirApp(ctx, DESTINO_MANGA + m.comicId, id))
                .setAutoCancel(true)
                .addAction(
                    accion(ctx, android.R.drawable.checkbox_on_background, "Marcar como leído", ACCION_MARCAR_LEIDOS, id) {
                        it.putExtra("fuente", m.fuenteId).putExtra("url", m.urlManga).putExtra("id_notif", id)
                            .putExtra("caps", m.capitulos.map { c -> c.url }.toTypedArray())
                    },
                )
                .addAction(
                    NotificationCompat.Action.Builder(android.R.drawable.ic_menu_view, "Ver capítulos", abrirApp(ctx, DESTINO_MANGA + m.comicId, id + 1)).build(),
                )
                .build()
            mostrar(ctx, id, n)
        }
    }

    /** «Capítulo 12», «Capítulos 12, 13 y 14», «Capítulo 12 y 4 más». */
    private fun describir(nombres: List<String>): String = when {
        nombres.isEmpty() -> ""
        nombres.size == 1 -> nombres[0]
        nombres.size <= 3 -> nombres.dropLast(1).joinToString(", ") + " y " + nombres.last()
        else -> "${nombres.first()} y ${nombres.size - 1} más"
    }

    fun erroresRevision(ctx: Context, fallos: Int) {
        if (fallos <= 0) { quitar(ctx, ID_ERRORES); return }
        mostrar(
            ctx, ID_ERRORES,
            base(ctx, CANAL_PROGRESO)
                .setContentTitle(if (fallos == 1) "1 manga no se pudo revisar" else "$fallos mangas no se pudieron revisar")
                .setContentText("Toca para ver los errores")
                .setLargeIcon(iconoApp(ctx))
                .setContentIntent(abrirApp(ctx, DESTINO_ERRORES, ID_ERRORES))
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Para que WorkManager ejecute un trabajo largo como servicio en primer plano (Android 14: tipo dataSync). */
    fun primerPlano(id: Int, n: Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(id, n)

    fun mostrar(ctx: Context, id: Int, n: Notification) {
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    fun quitar(ctx: Context, id: Int) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(id) }
    }

    /** Quita el aviso de un manga y, si era el último, también el resumen del grupo («N capítulos nuevos»). */
    fun quitarDeManga(ctx: Context, id: Int) {
        val quedan = runCatching {
            ctx.getSystemService(android.app.NotificationManager::class.java).activeNotifications
                .any { it.id != id && it.id != ID_CAPITULOS && it.notification.group == GRUPO_CAPITULOS }
        }.getOrDefault(true)
        quitar(ctx, id)
        if (!quedan) quitar(ctx, ID_CAPITULOS)
    }

    fun permitidas(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
}
