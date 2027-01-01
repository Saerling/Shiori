package com.example.lector.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AvisoHaciendoTest {
    @Test fun loHechoEmpiezaHaciendose() {
        mapOf(
            "Quitado de la biblioteca" to "Quitando", "Añadido a la biblioteca" to "Añadiendo", "Copiado" to "Copiando", "Enlace copiado" to "Copiando",
            "Combinadas: en la biblioteca queda una sola entrada" to "Combinando", "12 capítulos marcados como leídos" to "Marcando",
            "Marcado como leído" to "Marcando", "Caché vaciada" to "Vaciando", "Filtro y orden predeterminados guardados" to "Guardando",
        ).forEach { (t, h) -> assertEquals(t, h, haciendo(t)) }
    }

    @Test fun loQueNoEsHechoSaleDirecto() {
        listOf("No se pudo leer la portada", "Ya está descargado", "Los anteriores ya estaban leídos", "No tienes fuentes ancladas", "La ficha aún se está cargando", "Elige al menos una fuente",
            "Se aplicará al volver a abrir la app", "No hay nada en esta pestaña", "").forEach { assertEquals(it, null, haciendo(it)) }
    }
}
