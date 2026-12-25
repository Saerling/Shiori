package com.example.lector.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** El número que corre en la apertura «Hojear» siempre se detiene en el de la portada. */
class HojearTest {
    @Test fun corre() = assertEquals(listOf("Cap. 1", "Cap. 39", "Cap. 80", "Cap. 113"), pasosCifra("Cap. 113"))
    @Test fun conDecimales() = assertEquals(listOf("Cap. 1", "Cap. 5", "Cap. 9", "Cap. 12.5"), pasosCifra("Cap. 12.5"))
    @Test fun conTextoDetras() = assertEquals(listOf("1 nuevos", "4 nuevos", "7 nuevos", "9 nuevos"), pasosCifra("9 nuevos"))
    @Test fun sinNumero() = assertEquals(listOf(null, null, null, "Hola"), pasosCifra("Hola"))
    @Test fun numeroCorto() = assertEquals(listOf(null, null, null, "Cap. 3"), pasosCifra("Cap. 3"))
    @Test fun numeroEnorme() = assertEquals(listOf(null, null, null, "Cap. 99999999999"), pasosCifra("Cap. 99999999999"))
}
