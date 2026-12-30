package com.example.lector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EstadosGlobalesTest {
    private val fuentes = File("src/main/java")

    @Test
    fun `todo object con estado de Compose se crea antes de pintar`() {
        val lista = File(fuentes, "com/example/lector/EstadosGlobales.kt").readText().substringAfter("listOf<Any>(").substringBefore(").size")
        val creados = Regex("\\w+").findAll(lista).map { it.value }.toSet()
        val objeto = Regex("^(?:internal |private )?object (\\w+)[^\\n]*\\{\\n(.*?)^\\}", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
        val estado = Regex("^    [^/\\n]*\\bva[lr] [^\\n]*mutable\\w*State\\w*Of", RegexOption.MULTILINE)
        val conEstado = File(fuentes, "com/example/lector").walk().filter { it.extension == "kt" }.flatMap { f ->
            objeto.findAll(f.readText()).filter { estado.containsMatchIn(it.groupValues[2]) }.map { it.groupValues[1] }
        }.toSet()
        assertTrue("no se encontró ninguno: revisa la expresión", conEstado.size > 20)
        assertEquals("faltan en crearEstadosGlobales()", emptySet<String>(), conEstado - creados)
    }
}
