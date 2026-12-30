package com.example.lector.ext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class NombresFuenteTest {
    @get:Rule val carpeta = TemporaryFolder()
    private val tabla = File("src/main/assets/${NombresFuente.TABLA}")

    @Test
    fun `la fuente retirada sale con su nombre`() {
        val faltan = hashSetOf(1713178126840476467L, -5L)
        val m = HashMap<Long, NombresFuente.Nombre>()
        tabla.bufferedReader().use { NombresFuente.buscar(it, faltan, m::put) }
        assertEquals("E-Hentai", m[1713178126840476467L]?.nombre)
        assertEquals("all", m[1713178126840476467L]?.lang)
        assertEquals(setOf(-5L), faltan)
    }

    @Test
    fun `la tabla no tiene lineas rotas ni ids repetidos`() {
        val lineas = tabla.readLines()
        val ids = lineas.map { l -> l.split('|').also { assertEquals(l, 3, it.size); assertTrue(l, it[2].isNotBlank()) }[0].toLong() }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `una linea cortada no estropea las demas`() {
        val m = HashMap<Long, NombresFuente.Nombre>()
        val texto = "12|e\n\nbasura\n" + NombresFuente.linea(7, NombresFuente.Nombre("Una|con\nbarra", ""))
        NombresFuente.buscar(texto.reader().buffered(), hashSetOf(7L, 12L), m::put)
        assertEquals(setOf(7L), m.keys)
        assertEquals("Una|con barra", m[7L]?.nombre)
    }

    private fun ext(version: Long) = ExtInstalada("X", "x", "1", version, "es", false, true, "f", null, null)
    private fun fuente(id: Long) = FuenteInfo(id, "F$id", "es", "", "x")

    @Test
    fun `al quitar una extension o perder una fuente se avisa de las que faltan`() {
        val perdidas = ArrayList<Long>()
        val g = FuentesGuardadas(File(carpeta.root, "f.json"), "1") { l -> perdidas += l.map { it.id } }
        g.poner(ext(1), listOf(fuente(1), fuente(2)))
        g.poner(ext(2), listOf(fuente(2), fuente(3)))
        assertEquals(listOf(1L), perdidas)
        g.limpiar(listOf(ext(2).copy(pkg = "otra")))
        assertEquals(listOf(1L, 2L, 3L), perdidas)
    }
}
