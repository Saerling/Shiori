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

    private fun cap(n: Int) = com.example.lector.ext.CapituloFuente("/c/$n", "Capítulo $n", 1000L + n, null, n.toFloat())

    @Test fun `las novedades pasan de las preferencias a su archivo sin perderse`() {
        val viejas = org.json.JSONArray().apply {
            repeat(500) { put(org.json.JSONObject("""{"fuente":6247824327199706550,"manga":"/m/${it % 7}","titulo":"T\n\"é\t\\n $it","portada":"","cap":"/c/$it","nombre":"Cap $it","numero":$it.5,"fecha":3,"scan":"","detectado":${9000 - it}}""")) }
        }
        prefs("lector").edit().putString("actualizaciones", viejas.toString()).commit()
        val antes = abrirAlmacen().actualizaciones
        assertEquals(500, antes.size); assertEquals("T\n\"é\t\\n 3", antes[3].titulo); assertEquals(3.5f, antes[3].capNumero)
        esperarEscrituras()
        assertFalse(prefs("lector").contains("actualizaciones"))
        assertEquals(antes, abrirAlmacen().actualizaciones)
    }

    @Test fun `novedades guarda hasta 3000 y quedan las mas recientes`() {
        val a = abrirAlmacen()
        a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0))) // la primera vez solo anota lo que hay
        esperarEscrituras()
        a.registrarCapitulos(1L, "/m/a", "A", "p", (0..2000).map(::cap)); esperarEscrituras()
        assertEquals(2000, a.actualizaciones.size)
        a.registrarCapitulos(1L, "/m/a", "A", "p", (0..3500).map(::cap)); a.guardarPendiente(); esperarEscrituras()
        assertEquals(3000, a.actualizaciones.size)
        assertEquals("/c/2001", a.actualizaciones[0].capUrl); assertEquals("/c/1", a.actualizaciones[1500].capUrl)
        val b = abrirAlmacen()
        assertEquals(a.actualizaciones, b.actualizaciones)
        b.limpiarActualizaciones(); b.guardarPendiente(); esperarEscrituras()
        assertTrue(abrirAlmacen().actualizaciones.isEmpty())
    }

    @Test fun `una linea de novedades rota no borra las demas`() {
        val n = ActualizacionCap(1L, "/m/a", "A\r\n\\t", null, "/c/1", "", 1.25f, 5L, "Grupo", 9L)
        File(ctx.filesDir, "novedades.txt").writeText("${LineaNovedad.escribir(n)}\nrota\t1\n${LineaNovedad.escribir(n.copy(capUrl = "/c/2"))}\n")
        assertEquals(listOf(n, n.copy(capUrl = "/c/2")), abrirAlmacen().actualizaciones)
    }

    @Test fun `las novedades se reparten bien por dia`() {
        val h = 3_600_000L
        val l = List(3000) { ActualizacionCap(1L, "/m/${it % 40}", "T", null, "/c/$it", "", 1f, 0L, null, 1_790_000_000_000L - (it * 37 % 3000) * h / 3) }
        fun inicio(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = com.example.lector.ui.novedadesPorDia(l, true)
        assertEquals(l.map { inicio(it.detectado) }.distinct().sortedDescending(), r.map { it.first })
        r.forEach { (d, g) -> g.forEach { f -> assertEquals(1, f.map { it.urlManga }.distinct().size); f.forEach { assertEquals(d, inicio(it.detectado)) } } }
        assertEquals(3000, r.sumOf { (_, g) -> g.sumOf { it.size } })
    }

    @Test fun `si la app se cierra antes de guardar la novedad vuelve a salir`() {
        abrirAlmacen().registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0))); esperarEscrituras()
        val tapon = File(ctx.filesDir, "novedades.txt.tmp").apply { mkdirs() } // no deja escribir: como si no llegara a guardarse
        val a = abrirAlmacen()
        assertEquals(1, a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))).size)
        assertEquals(0, a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))).size) // en la misma sesión ya se conoce
        a.guardarPendiente(); esperarEscrituras()
        assertEquals(setOf("/c/0"), abrirAlmacen().capitulosConocidos(1L, "/m/a"))
        tapon.delete()
        a.guardarPendiente(); esperarEscrituras() // lo que falló se vuelve a intentar
        val b = abrirAlmacen()
        assertEquals(setOf("/c/0", "/c/1"), b.capitulosConocidos(1L, "/m/a")); assertEquals(listOf("/c/1"), b.actualizaciones.map { it.capUrl })
    }

    // ---- Copia de seguridad ----

    private fun empezarDeCero() {
        preparar()
        listOf("notas", "seguidores", "aspecto", "gestos", "actualizaciones_ui", "filtros_caps", "bitchord_webdav").forEach { prefs(it).edit().clear().commit() }
    }

    @Test fun `la copia lleva notas, vinculos, portadas, categorias y ajustes, y nada secreto`() {
        empezarDeCero()
        biblioteca.writeText("[${manga("a", ""","portada_propia":true""")}]")
        val a = abrirAlmacen(); val extA = abrirExt()
        val foto = ByteArray(300) { (it % 7).toByte() }
        a.portadaDe("a").writeBytes(foto)
        val f = 6247824327199706550L
        a.crearCategoria("Otra"); val pausa = a.crearCategoria("Pausa")!!
        a.actCatExcluidas = pausa; a.catDefecto = "-"; a.explorarColumnas = 3; a.copiaAutoDias = 7
        prefs("notas").edit().putString("$f|/m/a", "Voy por el arco 2").commit()
        prefs("aspecto").edit().putFloat("vidrio", 0.9f).putLong("portada_vista", 5L).commit()
        prefs("actualizaciones_ui").edit().putStringSet("fuentes_ocultas", setOf("11", "12")).commit()
        Seguidores.vincular(ctx, Seguidores.mal, "a", Seguidores.Vinculo(77L, "Manga a", 4))
        extA.activar(9L, false); extA.fusionar("$f|/m/a", "3|/m/z"); extA.alternarGrupo(f, "/m/a", "Grupo")
        extA.guardarFiltroCaps(f, "/m/a", extA.filtroCapsPredeterminado().copy(orden = 2))
        // Lo que nunca debe salir del celular.
        prefs("seguidores").edit().putString("tk_mal", "SECRETO1").putString("extra_kitsu", "SECRETO2").commit()
        prefs("lector").edit().putString("anilist_token", "SECRETO3").putBoolean("bloqueo", true).commit()
        prefs("bitchord_webdav").edit().putString("clave", "SECRETO4").commit()

        val texto = CopiaSeguridad.crear(ctx, a, extA)
        assertFalse(texto.contains("SECRETO")); assertFalse(texto.contains("\"bloqueo\"")); assertFalse(texto.contains("portada_vista"))

        esperarEscrituras(); empezarDeCero()
        val b = abrirAlmacen(); val extB = abrirExt()
        CopiaSeguridad.restaurar(ctx, texto, b, extB)
        val c = b.cargar().single()
        assertEquals("/m/a", c.urlManga); assertTrue(c.portadaPropia); assertTrue(foto.contentEquals(b.portadaDe(c.id).readBytes()))
        assertEquals("Voy por el arco 2", prefs("notas").getString("$f|/m/a", null))
        assertEquals(Seguidores.Vinculo(77L, "Manga a", 4), Seguidores.vinculo(ctx, Seguidores.mal, c.id))
        // Los ajustes se notan sin reabrir, y las categorías excluidas apuntan a las de aquí (tienen otro id).
        assertEquals(3, b.explorarColumnas); assertEquals(7, b.copiaAutoDias); assertEquals("-", b.catDefecto)
        assertEquals(setOf("Pausa"), b.categorias().filter { it.id in b.idsDe(b.actCatExcluidas) }.map { it.nombre }.toSet())
        assertEquals(0.9f, prefs("aspecto").getFloat("vidrio", 0f), 0.001f)
        assertEquals(setOf("11", "12"), prefs("actualizaciones_ui").getStringSet("fuentes_ocultas", null))
        assertFalse(extB.activa(9L)); assertEquals(listOf("3|/m/z"), extB.unidas("$f|/m/a")); assertEquals(setOf("Grupo"), extB.gruposOcultos(f, "/m/a"))
        assertEquals(2, extB.filtroCapsDe(f, "/m/a").orden)
    }

    @Test fun `una copia vieja se restaura sin pisar lo nuevo`() {
        empezarDeCero()
        prefs("notas").edit().putString("1|/m/x", "Mi nota").commit()
        val a = abrirAlmacen(); val ext = abrirExt()
        ext.activar(9L, false); a.explorarColumnas = 4
        val r = CopiaSeguridad.restaurar(
            ctx, """{"version":2,"ajustes2":{"columnas":{"t":"i","v":3}},"categorias":[{"nombre":"Uno","oculta":false}],
                "en_linea":[{"fuente":1,"url":"/m/x","titulo":"X","caps":5,"leidos":2,"categorias":["Uno"]}],"ext":{"fijadas":["1"]}}""", a, ext,
        )
        assertEquals(1, r.actualizados); assertEquals("X", a.cargar().single().titulo); assertFalse(a.cargar().single().portadaPropia)
        assertEquals("Mi nota", prefs("notas").getString("1|/m/x", null)); assertFalse(ext.activa(9L)); assertEquals(4, a.explorarColumnas)
    }

    @Test fun `la portada de un comic que espera su archivo se guarda aparte`() {
        empezarDeCero()
        val img = android.util.Base64.encodeToString(byteArrayOf(1, 2, 3), android.util.Base64.NO_WRAP)
        val a = abrirAlmacen()
        a.restaurarCopia(org.json.JSONObject("""{"version":2,"comics":[{"titulo":"Local","paginas":3,"ultima":1,"leido":5,"portada_img":"$img"}]}"""))
        assertFalse(prefs("lector").getString("pendientes", "")!!.contains("portada_img"))
        assertEquals(img, a.crearCopia().getJSONArray("comics").getJSONObject(0).getString("portada_img"))
    }

    // ---- Apagones y días ----

    @Test fun `con los leidos vacios por un apagon se usa el respaldo`() {
        val f = File(ctx.filesDir, "leidos_prueba.bin")
        val uno = ConjuntoLargo().apply { add(5L); add(6L) }
        ArchivoConjuntoLargo(f).apply { escribirYa(uno); escribirYa(ConjuntoLargo().apply { add(5L); add(6L); add(7L) }) }
        assertEquals(3, ArchivoConjuntoLargo(f).leer().size)
        f.writeBytes(ByteArray(0))
        val arch = ArchivoConjuntoLargo(f)
        assertEquals(2, arch.leer().size)
        arch.escribirYa(uno); assertEquals(2, ArchivoConjuntoLargo(f).leer().size)
        arch.escribirYa(ConjuntoLargo()); assertEquals(0, ArchivoConjuntoLargo(f).leer().size) // vaciado a propósito
    }

    @Test fun `una lista de conocidos vacia no convierte todo en novedad`() {
        val a = abrirAlmacen()
        a.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))); esperarEscrituras()
        File(ctx.filesDir, "conocidos").listFiles()!!.filter { !it.name.startsWith(".") }.forEach { it.writeBytes(ByteArray(0)) }
        val b = abrirAlmacen()
        assertEquals(0, b.registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1))).size); esperarEscrituras()
        assertEquals(1, abrirAlmacen().registrarCapitulos(1L, "/m/a", "A", null, listOf(cap(0), cap(1), cap(2))).size)
    }

    @Test fun `el dia de lectura es el del calendario local`() {
        val zona = java.time.ZoneId.of("America/Bogota"); val hoy = java.time.LocalDate.of(2026, 12, 29)
        fun a(dia: Int, hora: Int) = java.time.LocalDateTime.of(2026, 12, dia, hora, 30).atZone(zona).toInstant().toEpochMilli()
        val d = com.example.lector.ui.contarPorDia(listOf(a(29, 9), a(29, 22), a(28, 23), a(1, 5)), mapOf("2026-12-27" to 90_000L, "2026-12-28" to 90_000L, "2026-12-26" to 100L), 5, hoy, zona)
        assertEquals(listOf(2, 1, 1, 0, 0), d.toList())
    }

    @Test fun `al migrar pasan la nota y la fila del historial`() {
        empezarDeCero()
        biblioteca.writeText("[${manga("a")}]")
        val f = 6247824327199706550L
        prefs("notas").edit().putString("$f|/m/a", "Nota").commit()
        val a = abrirAlmacen()
        a.registrarHistorialLinea(EntradaHistorial(f, "/m/a", "A", null, "/c/5", "Cinco", 3, 20, 60L))
        assertTrue(a.migrarEnLinea(a.cargar().single(), 2L, "/n/a", null, 12, 5, a.historialLinea[0].copy(fuenteId = 2L, urlManga = "/n/a", capUrl = "/d/5")))
        assertEquals(listOf("/d/5"), a.historialLinea.map { it.capUrl }); assertEquals("Nota", prefs("notas").getString("2|/n/a", null))
        assertFalse(prefs("notas").contains("$f|/m/a"))
    }
}
