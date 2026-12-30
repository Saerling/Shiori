package com.example.lector.ext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParecidasTest {
    private fun p(a: String, b: String) = Parecidas.parecido(Parecidas.Clave(a), Parecidas.Clave(b))
    private fun ui(id: Long, n: String, lang: String = "es", pkg: String = "p$id") = FuenteUI(id, n, lang, false, pkg, "")
    private fun disp(n: String, vararg f: FuenteInfo) = ExtDisponible(n, f[0].pkg, "", "", "es", 1, "1", false, f.toList(), "", "")

    @Test
    fun `la misma web con el nombre retocado se reconoce`() {
        listOf("Lector Tmo" to "LectorTMO", "KaliScan" to "KaliScan.org (unoriginal)", "MangaTaro" to "MangaTaro.org")
            .forEach { (a, b) -> assertTrue("$a / $b = ${p(a, b)}", p(a, b) >= Parecidas.CASI_IGUAL) }
    }

    @Test
    fun `mismo nombre propio con otra palabra comun es posible, no segura`() {
        listOf("Asura Scans" to "Asura Toon", "Olympus Scanlation" to "Olympus Scans", "MangaTop" to "ManhuaTop").forEach { (a, b) ->
            assertTrue("$a / $b = ${p(a, b)}", p(a, b) in Parecidas.MINIMO..Parecidas.CASI_IGUAL)
        }
    }

    @Test
    fun `compartir solo palabras comunes no basta`() {
        listOf("E-Hentai" to "NHentai", "MangaFox" to "MangaPill", "Manga Online" to "Read Manga", "Flame Scans" to "Reaper Scans", "ManhwaWeb" to "ManhwaTop")
            .forEach { (a, b) -> assertTrue("$a / $b = ${p(a, b)}", p(a, b) < Parecidas.MINIMO) }
    }

    @Test
    fun `una por extension, la de tu idioma y las instaladas delante`() {
        val r = Parecidas.buscar(
            "Olympus Scanlation", "es", listOf(ui(1, "Olympus Scans")),
            listOf(disp("Olympus", FuenteInfo(2, "Olympus", "en", "", "o"), FuenteInfo(3, "Olympus", "es", "", "o"))),
        )
        assertEquals(listOf(1L, 3L), r.map { it.id })
    }

    @Test
    fun `lo que dijiste que no es no vuelve, y lo que elegiste va primero`() {
        val inst = listOf(ui(1, "Olympus Scans"), ui(2, "Otra cosa"))
        assertEquals(emptyList<Long>(), Parecidas.buscar("Olympus", "es", inst, emptyList(), setOf("p1")).map { it.id })
        assertEquals(listOf(2L, 1L), Parecidas.buscar("Olympus", "es", inst, emptyList(), elegida = 2).map { it.id })
    }
}
