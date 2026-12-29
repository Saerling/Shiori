package com.example.lector

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import java.io.File

/**
 * Carpeta de la app en el almacenamiento del móvil (como «Ubicación de almacenamiento» de Komikku): la eliges y dentro
 * se crean `descargas` (capítulos .cbz) y `copias` (copias de seguridad automáticas). Así se ven desde el gestor de
 * archivos, no se pierden al borrar los datos de la app y se pueden llevar a otro móvil.
 * Usa rutas normales (java.io.File), por eso pide «Acceso a todos los archivos» (Android 11+).
 */
object CarpetaApp {
    private const val PREF = "carpeta_app"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("lector", Context.MODE_PRIVATE)

    fun ruta(ctx: Context): String? = prefs(ctx).getString(PREF, null)

    fun hayPermiso(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Abre el ajuste del sistema para dar el permiso (Android 11+). */
    fun pedirPermiso(ctx: Context) {
        val i = if (Build.VERSION.SDK_INT >= 30)
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** La carpeta elegida, si existe y se puede escribir; si no, null (se usa la interna). */
    fun raiz(ctx: Context): File? {
        val r = ruta(ctx) ?: return null
        if (!hayPermiso(ctx)) return null
        return File(r).takeIf { (it.isDirectory || it.mkdirs()) && it.canWrite() }
    }

    private fun sub(ctx: Context, nombre: String): File? = raiz(ctx)?.let { File(it, nombre) }?.takeIf { it.isDirectory || it.mkdirs() }

    fun descargas(ctx: Context): File =
        sub(ctx, "descargas") ?: File(ctx.filesDir, "descargas").apply { mkdirs() }

    fun copias(ctx: Context): File? = sub(ctx, "copias")

    /** Ruta real de una carpeta elegida con el selector del sistema (memoria interna o tarjeta SD). */
    fun rutaDeArbol(uri: Uri): String? = runCatching {
        val id = DocumentsContract.getTreeDocumentId(uri) // «primary:Documents/Shiori» o «1A2B-3C4D:Shiori»
        // Otras apps (Descargas, Drive…) dan un identificador suyo, no una ruta; solo «raw:/…» lo es.
        if (uri.authority != "com.android.externalstorage.documents")
            return@runCatching if (id.startsWith("raw:/")) id.removePrefix("raw:") else null
        val vol = id.substringBefore(':')
        val resto = id.substringAfter(':', "")
        val base = when {
            vol.equals("primary", true) -> Environment.getExternalStorageDirectory().path
            vol == "home" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).path
            else -> "/storage/$vol"
        }
        if (resto.isEmpty()) base else "$base/$resto"
    }.getOrNull()

    /**
     * Cambia la carpeta ([nueva] = null: vuelve a la interna) y mueve allí las descargas que ya había. Devuelve cuántas
     * movió y cuántas no pudo. Lanza un error, sin haber cambiado nada, si en la nueva no se puede escribir.
     * Llamar fuera del hilo principal.
     */
    fun cambiar(ctx: Context, nueva: String?, alAvanzar: (Int, Int) -> Unit = { _, _ -> }): Pair<Int, Int> {
        if (nueva != null && !seEscribe(File(nueva, "descargas"))) error("No se puede escribir en esa carpeta: elige otra de la memoria del celular")
        val antes = ruta(ctx)?.let { File(it, "descargas") } ?: File(ctx.filesDir, "descargas")
        // La vieja queda apuntada antes de cambiar: si el traslado se corta, se termina al volver a abrir la app.
        prefs(ctx).edit()
            .putStringSet(RESTOS, prefs(ctx).getStringSet(RESTOS, null).orEmpty() + antes.path)
            .apply { if (nueva == null) remove(PREF) else putString(PREF, nueva) }
            .commit()
        copias(ctx)
        Almacen.obtener(ctx).recargarCarpeta() // lo que se baje mientras tanto ya va a la nueva
        return trasladar(ctx, alAvanzar)
    }

    private fun seEscribe(d: File): Boolean = runCatching {
        d.mkdirs()
        val prueba = File(d, ".prueba")
        prueba.writeText("1")
        prueba.delete()
    }.getOrDefault(false)

    private const val RESTOS = "carpeta_app_restos"
    private const val A_MEDIAS = ".mudando"
    private const val MARGEN = 200L * 1024 * 1024

    /** Solo se mueven los capítulos de Shiori: la carpeta puede tener también archivos tuyos. */
    private fun suya(f: File) = f.name.endsWith(".cbz") && Almacen.NOMBRE_DESCARGA.matches(f.name)

    /** Lleva a la carpeta de ahora las descargas que quedaron en otras. */
    @Synchronized
    private fun trasladar(ctx: Context, alAvanzar: (Int, Int) -> Unit): Pair<Int, Int> {
        val alm = Almacen.obtener(ctx)
        val destino = descargas(ctx)
        val interna = File(ctx.filesDir, "descargas")
        val dirs = (prefs(ctx).getStringSet(RESTOS, null).orEmpty().map { File(it) } + interna)
            .distinctBy { it.absolutePath }.filter { it.absolutePath != destino.absolutePath }
        val archivos = dirs.flatMap { d -> d.listFiles()?.filter { it.isFile && suya(it) }.orEmpty() }
        if (archivos.isNotEmpty()) destino.listFiles()?.forEach { if (it.name.endsWith(A_MEDIAS)) it.delete() }
        var bien = 0
        if (archivos.isNotEmpty()) alm.mudandoDesde(dirs)
        archivos.forEachIndexed { i, f ->
            alAvanzar(i, archivos.size)
            val d = File(destino, f.name)
            // Entre memorias distintas hay que copiar: con otro nombre hasta el final, para que un corte no deje un capítulo a medias.
            // Si no cabe (con un margen para que el celular siga trabajando), se queda donde estaba.
            val tmp = File(destino, f.name + A_MEDIAS)
            val movido = f.renameTo(d) || (destino.usableSpace > f.length() + MARGEN && runCatching {
                f.copyTo(tmp, overwrite = true)
                f.isFile && tmp.length() == f.length() && tmp.renameTo(d) // (isFile: que no la hayan borrado mientras se copiaba)
            }.getOrDefault(false).also { if (it) f.delete() else tmp.delete() })
            if (movido) bien++
        }
        // Sin permiso, o con la tarjeta fuera, no se ve lo que hay: esas carpetas siguen apuntadas hasta poder mirarlas.
        val quedan = dirs.filter { d -> d != interna && (d.listFiles()?.any { suya(it) } ?: true) }
        prefs(ctx).edit().putStringSet(RESTOS, quedan.mapTo(HashSet()) { it.path }).commit()
        // Las que no se pudieron pasar se siguen leyendo donde están, también en la memoria interna.
        val conRestos = if (bien < archivos.size) dirs.filter { d -> d.listFiles()?.any { suya(it) } ?: true } else emptyList()
        if (archivos.isNotEmpty()) { alm.mudandoDesde(conRestos); Descargas.version.value++ }
        return bien to archivos.size - bien
    }

    private val retomado = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Al abrir la app: termina un traslado que se cortó, si lo hay. */
    fun retomar(ctx: Context) {
        val app = ctx.applicationContext
        if (!retomado.compareAndSet(false, true)) return
        if (ruta(app) == null && prefs(app).getStringSet(RESTOS, null).isNullOrEmpty()) return
        Thread { runCatching { trasladar(app) { _, _ -> } } }.apply { priority = Thread.MIN_PRIORITY }.start()
    }
}
