package com.example.lector

import android.app.Application
import android.content.Context
import com.example.lector.ext.ExtManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo guardado sobrevive a cerrar la app: biblioteca, página de cada capítulo, historial y novedades. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DatosGuardadosTest {
    private lateinit var ctx: Context

    @Before fun preparar() {
        ctx = RuntimeEnvironment.getApplication()
        ctx.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        prefs("lector").edit().clear().commit()
        prefs("lector_ext").edit().clear().commit()
    }

    private fun prefs(n: String) = ctx.getSharedPreferences(n, Context.MODE_PRIVATE)
    private fun esperarEscrituras() { Persistencia.hilo.submit { }.get(10, TimeUnit.SECONDS) }

    // Cada «apertura» de la app es una instancia nueva (la de siempre es única por proceso).
    private fun abrirAlmacen(): Almacen =
        Almacen::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)
    private fun abrirExt(): ExtManager =
        ExtManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)

    private fun manga(id: String, extra: String = "") =
        """{"id":"$id","titulo":"Manga $id","paginas":10,"ultima":3,"leido":5,"fuente":6247824327199706550,"url_manga":"/m/$id","anadido":7,"generos":["Acción",""],"editado":true$extra}"""
    private val biblioteca get() = File(ctx.filesDir, "biblioteca.json")

    @Test fun `lee la biblioteca con todos sus campos`() {
        biblioteca.writeText("[${manga("a", ""","autor":"Yo","descripcion":"","prox_rev":99""")},${manga("b")}]")
        val l = abrirAlmacen().cargar()
        assertEquals(listOf("a", "b"), l.map { it.id })
        val c = l[0]
        assertEquals(6247824327199706550L, c.fuenteId); assertEquals("/m/a", c.urlManga); assertEquals(10, c.paginas)
        assertEquals(3, c.ultimaPagina); assertEquals(listOf("Acción"), c.generos); assertEquals("Yo", c.autor)
        assertEquals(null, c.descripcion); assertTrue(c.editado); assertEquals(99L, c.proximaRevision)
    }

    @Test fun `un manga ilegible no vacia la biblioteca`() {
        biblioteca.writeText("""[${manga("a")},{"titulo":"sin id"},null,{"id":"c","titulo":null,"paginas":"x"},${manga("b")}]""")
        assertEquals(listOf("a", "c", "b"), abrirAlmacen().cargar().map { it.id })
    }

    @Test fun `con el archivo cortado se vuelve al respaldo y no se pisa`() {
        File(ctx.filesDir, "biblioteca.json.bak").apply { writeText("[${manga("a")},${manga("b")}]"); setLastModified(1000) }
        biblioteca.writeText("[${manga("a")},{\"id\":\"b\",\"tit")
        val alm = abrirAlmacen()
        assertEquals(2, alm.cargar().size)
        alm.actualizarComic("a") { it.copy(titulo = "Otro") }
        alm.guardarBibliotecaYa(); esperarEscrituras()
        alm.guardarBibliotecaYa(); esperarEscrituras() // la segunda escritura tampoco debe pisar el respaldo
        assertEquals(listOf("Otro", "Manga b"), abrirAlmacen().cargar().map { it.titulo })
        assertEquals("[${manga("a")},${manga("b")}]", File(ctx.filesDir, "biblioteca.json.bak").readText())
    }

    @Test fun `la biblioteca vaciada a proposito sigue vacia`() {
        File(ctx.filesDir, "biblioteca.json.bak").writeText("[${manga("a")}]")
        biblioteca.writeText("[]")
        assertTrue(abrirAlmacen().cargar().isEmpty())
    }

    @Test fun `la pagina de un capitulo sigue ahi al reabrir`() {
        prefs("lector_ext").edit().putBoolean("estado_por_manga", true).commit()
        val a = abrirExt()
        a.guardarPagina(1L, "/m/a", "/cap/1", 7); a.guardarPendiente(); esperarEscrituras()
        assertEquals(7, abrirExt().paginaDe(1L, "/m/a", "/cap/1"))
    }

    @Test fun `se recuperan las paginas que la 083 dejo en el archivo viejo`() {
        prefs("lector_ext").edit().putBoolean("estado_por_manga", true).commit()
        File(ctx.filesDir, "estado_capitulos").mkdirs()
        File(ctx.filesDir, "estado_capitulos/paginas.txt").writeText("1|/m/a|/cap/2\t4\n")
        assertEquals(4, abrirExt().paginaDe(1L, "/m/a", "/cap/2"))
    }

    @Test fun `el historial pasa de las preferencias a su archivo`() {
        prefs("lector").edit().putString("historial_linea", """[{"fuente":1,"manga":"/m/a","titulo":"A","cap":"/c/1","cap_nombre":"Uno","leido":50}]""").commit()
        val a = abrirAlmacen()
        esperarEscrituras()
        assertFalse(prefs("lector").contains("historial_linea"))
        a.registrarHistorialLinea(EntradaHistorial(2L, "/m/b", "B\ncon salto", null, "/c/9", "Nueve", 3, 20, 60L))
        a.guardarPendiente(); esperarEscrituras()
        val h = abrirAlmacen().historialLinea
        assertEquals(listOf("/m/b", "/m/a"), h.map { it.urlManga }); assertEquals("B\ncon salto", h[0].titulo); assertEquals("Uno", h[1].capNombre)
    }

    @Test fun `quitar una novedad solo quita la de ese manga`() {
        prefs("lector").edit().putString(
            "actualizaciones",
            """[{"fuente":1,"manga":"/m/a","titulo":"A","cap":"/c/1"},{"fuente":1,"manga":"/m/b","titulo":"B","cap":"/c/1"}]""",
        ).commit()
        val a = abrirAlmacen()
        a.quitarActualizaciones(setOf("1|/m/a|/c/1"))
        assertEquals(listOf("/m/b"), a.actualizaciones.map { it.urlManga })
    }
}
