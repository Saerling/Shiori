package com.example.lector.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class TareasCompartidasTest {
    private fun nuevas(margen: Long) = TareasCompartidas<Int>(CoroutineScope(SupervisorJob() + Dispatchers.Default), margen)

    @Test fun elRelevoNoVuelveAEmpezar() = runBlocking {
        val t = nuevas(150); val veces = AtomicInteger()
        val carga: suspend () -> Int = { veces.incrementAndGet(); delay(400); 7 }
        val primero = launch(Dispatchers.Default) { t.esperar("a", carga) }
        delay(100); primero.cancelAndJoin()
        assertEquals(7, async(Dispatchers.Default) { t.esperar("a", carga) }.await())
        assertEquals(1, veces.get())
    }

    @Test fun siNadieLaEsperaSeCancela() = runBlocking {
        val t = nuevas(50); val acabo = AtomicBoolean()
        val uno = launch(Dispatchers.Default) { t.esperar("a") { delay(500); acabo.set(true); 1 } }
        delay(100); uno.cancelAndJoin(); delay(700)
        assertFalse(acabo.get())
    }
}
