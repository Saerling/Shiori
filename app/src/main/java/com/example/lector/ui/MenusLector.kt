package com.example.lector.ui

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.lector.Almacen
import com.example.lector.ModoVisor
import com.example.lector.Orientacion
import com.example.lector.Tinte
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Los menús de la barra de abajo del lector, como en la muestra: salen del botón que tocas y lo elegido lleva su visto. */
@Composable
internal fun MenuModo(abierto: Boolean, cerrar: () -> Unit, modo: ModoVisor?, comoAjustes: (() -> Unit)? = null, elegir: (ModoVisor) -> Unit) = MenuShiori(abierto, cerrar) {
    ModoVisor.entries.forEach { m ->
        val nombre = when (m) {
            ModoVisor.DERECHA_IZQUIERDA -> "Manga"; ModoVisor.IZQUIERDA_DERECHA -> "Cómic"; ModoVisor.VERTICAL -> "Vertical"
            ModoVisor.WEBTOON -> "Webtoon"; ModoVisor.CONTINUO -> "Vertical continuo"
        }
        OpcionMenu({ Text(nombre) }, { cerrar(); if (m != modo) elegir(m) }, elegida = m == modo)
    }
    if (comoAjustes != null) {
        RayaMenu()
        OpcionMenu({ Text("El de Ajustes") }, { cerrar(); if (modo != null) comoAjustes() }, elegida = modo == null)
    }
}

@Composable
internal fun MenuOrientacion(abierto: Boolean, cerrar: () -> Unit, almacen: Almacen) = MenuShiori(abierto, cerrar) {
    Orientacion.entries.forEach { o ->
        val nombre = when (o) { Orientacion.LIBRE -> "Según el celular"; Orientacion.VERTICAL -> "Vertical"; Orientacion.HORIZONTAL -> "Horizontal" }
        OpcionMenu({ Text(nombre) }, { cerrar(); almacen.elegirOrientacion(o) }, elegida = o == almacen.orientacion)
    }
}

/** Lo que se hace con la página que estás viendo, y con el capítulo. */
@Composable
internal fun MenuCompartirPagina(
    abierto: Boolean, cerrar: () -> Unit, ctx: Context, ambito: CoroutineScope, origen: OrigenPaginas, pagina: Int, titulo: String,
    usarComoPortada: (suspend (ByteArray) -> Unit)?, compartirEnlace: (() -> Unit)?, verWeb: (() -> Unit)?, recargar: () -> Unit,
) = MenuShiori(abierto, cerrar) {
    @Composable fun op(icono: ImageVector, t: String, f: () -> Unit) = OpcionMenu({ Text(t) }, { cerrar(); f() }, icono = icono)
    fun conBytes(accion: suspend (ByteArray) -> Unit) {
        ambito.launch {
            val bytes = runCatching { origen.bytes(pagina) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }
            if (bytes == null) Avisos.mostrar("No se pudo leer la página")
            else runCatching { accion(bytes) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Avisos.mostrar(it.message ?: "No se pudo completar") }
        }
    }
    op(Trazos.Compartir, "Compartir página") { conBytes { compartirImagen(ctx, it, titulo) } }
    op(Trazos.Imagen, "Guardar página") { conBytes { Avisos.mostrar(guardarImagen(ctx, it, titulo, pagina)) } }
    op(Trazos.Copiar, "Copiar página") { conBytes { copiarImagen(ctx, it) } }
    if (usarComoPortada != null) op(Trazos.Libro, "Usar como portada") { conBytes { usarComoPortada(it); Avisos.mostrar("Portada cambiada") } }
    RayaMenu()
    if (compartirEnlace != null) op(Trazos.Enlace, "Compartir el capítulo", compartirEnlace)
    if (verWeb != null) op(Trazos.Globo, "Ver en la web", verWeb)
    op(Trazos.Otra, "Recargar el capítulo", recargar)
}

/** Lo que más se cambia leyendo, a un toque; el resto, en «Todos los ajustes». */
@Composable
internal fun MenuAjustesLector(
    abierto: Boolean, cerrar: () -> Unit, almacen: Almacen, modo: ModoVisor, auto: Boolean, alAuto: (Boolean) -> Unit, todos: () -> Unit,
) = MenuShiori(abierto, cerrar) {
    fun si(v: Boolean) = if (v) "Sí" else "No"
    @Composable fun op(icono: ImageVector, t: String, d: String?, f: () -> Unit) = OpcionMenu({ Text(t) }, f, icono = icono, detalle = d)
    val tira = modo == ModoVisor.WEBTOON || modo == ModoVisor.CONTINUO
    if (tira) op(Trazos.Agrandar, "Recortar bordes", si(almacen.recortarWebtoon)) { almacen.recortarWebtoon = !almacen.recortarWebtoon }
    else {
        op(Trazos.Agrandar, "Recortar bordes", si(almacen.recortarBordes)) { almacen.elegirRecortarBordes(!almacen.recortarBordes) }
        op(Trazos.Columnas, "Dividir páginas dobles", si(almacen.dividirDobles)) { almacen.dividirDobles = !almacen.dividirDobles }
    }
    op(Trazos.Sol, "Brillo propio", si(almacen.brilloPersonalizado)) { almacen.elegirBrilloPersonalizado(!almacen.brilloPersonalizado) }
    op(Trazos.Paleta, "Filtro de color", nombreTinteVisor(almacen.tinte)) { almacen.elegirTinte(Tinte.entries[(almacen.tinte.ordinal + 1) % Tinte.entries.size]) }
    op(Trazos.Reloj, "Autodesplazamiento", si(auto)) { cerrar(); alAuto(!auto) }
    RayaMenu()
    op(Trazos.Tuerca, "Todos los ajustes", null) { cerrar(); todos() }
}
