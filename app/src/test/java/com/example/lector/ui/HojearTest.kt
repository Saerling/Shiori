package com.example.lector.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** El número que corre en la apertura «Hojear» siempre se detiene en el de la portada. */
class HojearTest {
    @Test fun corre() = assertEquals(listOf("Cap. 1", "Cap. 38", "Cap. 79", "Cap. 113"), pasosCifra("Cap. 113"))
    @Test fun conDecimales() = assertEquals(listOf("Cap. 1", "Cap. 4", "Cap. 8", "Cap. 12.5"), pasosCifra("Cap. 12.5"))
    @Test fun conTextoDetras() = assertEquals(listOf("1 nuevos", "3 nuevos", "6 nuevos", "9 nuevos"), pasosCifra("9 nuevos"))
    @Test fun siempreSube() = (4..400).forEach { n -> pasosCifra("$n").map { it!!.toInt() }.zipWithNext().forEach { (a, b) -> assert(a < b) { "$n" } } }
    @Test fun sinNumero() = assertEquals(listOf(null, null, null, "Hola"), pasosCifra("Hola"))
    @Test fun numeroCorto() = assertEquals(listOf(null, null, null, "Cap. 3"), pasosCifra("Cap. 3"))
    @Test fun numeroEnorme() = assertEquals(listOf(null, null, null, "Cap. 99999999999"), pasosCifra("Cap. 99999999999"))
}
