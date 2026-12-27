package com.example.lector.ext

import android.app.Application
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicLong

/** El freno corta a la fuente que pide demasiada memoria, aunque trabaje con corrutinas en otros hilos, y solo a ella. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FrenoMemoriaTest {
    private val servidos = AtomicLong()
    private var llamada: Call? = null

    /** Respuesta de [largo] bytes de ceros (-1 = sin fin y sin decir cuánto mide). */
    private fun cliente(largo: Long, pausa: Long = 0) = OkHttpClient.Builder()
        .eventListenerFactory(EscuchaRed).addInterceptor(CorteRed)
        .addInterceptor { c ->
            llamada = c.call()
            var quedan = if (largo < 0) Long.MAX_VALUE else largo
            val fuente = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (c.call().isCanceled()) throw java.io.IOException("Canceled")
                    if (quedan <= 0) return -1
                    if (pausa > 0) Thread.sleep(pausa)
                    val n = minOf(byteCount, 8192, quedan)
                    sink.write(ByteArray(n.toInt())); quedan -= n; servidos.addAndGet(n)
                    return n
                }
                override fun timeout() = Timeout.NONE
                override fun close() {}
            }
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_2).code(200).message("")
                .body(fuente.buffer().asResponseBody("application/octet-stream".toMediaType(), largo)).build()
        }.build()

    private val pedido = Request.Builder().url("https://ejemplo.test/indice").build()
    private fun fuente(id: Long) = FuenteUI(id, "Fuente $id", "es", false, "prueba", "https://ejemplo.test")
    private suspend fun error(b: suspend () -> Unit): Throwable? = try { b(); null } catch (e: Throwable) { e }

    @Test fun `una respuesta sin fin se corta y la otra fuente sigue`() = runBlocking {
        withTimeout(60_000) {
            val otra = async(Dispatchers.IO) { FuentesEnUso.con(fuente(2)) { cliente(2_000_000).newCall(pedido).await().use { it.body.bytes().size } } }
            val e = error { withContext(Dispatchers.IO) { FuentesEnUso.con(fuente(1)) { cliente(-1).newCall(pedido).await().use { it.body.bytes() } } } }
            assertTrue("$e", e is FuenteFrenada)
            assertEquals(FuentesEnUso.SIN_MEMORIA, e!!.message)
            assertEquals(2_000_000, otra.await())
        }
    }

    @Test fun `una respuesta que no cabe ni se empieza a leer`() = runBlocking {
        servidos.set(0)
        val e = error { withContext(Dispatchers.IO) { FuentesEnUso.con(fuente(1)) { cliente(2_700_000_000).newCall(pedido).await().use { it.body.bytes() } } } }
        assertTrue("$e", e is FuenteFrenada)
        assertTrue("${servidos.get()}", servidos.get() < 100_000)
        assertTrue(FuentesEnUso.activas.isEmpty())
    }

    @Test fun `frenar corta una corrutina que cambia de hilo`() = runBlocking {
        withTimeout(10_000) {
            val t = async(Dispatchers.IO) { error { FuentesEnUso.con(fuente(1)) { while (true) withContext(Dispatchers.Default) { delay(5) } } } }
            while (FuentesEnUso.activas.isEmpty()) delay(5)
            FuentesEnUso.abortar(1, "Tardó demasiado")
            val e = t.await()
            assertTrue("$e", e is FuenteFrenada && e.message == "Tardó demasiado")
        }
    }

    @Test fun `quedarse sin memoria es un fallo de la fuente`() = runBlocking {
        val e = error { FuentesEnUso.con(fuente(1)) { throw OutOfMemoryError("prueba") } }
        assertTrue("$e", e is FuenteFrenada)
    }

    @Test fun `los errores de la fuente llegan tal cual`() = runBlocking {
        val e = error { FuentesEnUso.con(fuente(1)) { throw IllegalStateException("HTTP error 503") } }
        assertEquals("HTTP error 503", e?.message)
    }

    @Test fun `al cancelar quien pidio se corta la peticion que se esta leyendo`() = runBlocking {
        withTimeout(10_000) {
            val t = launch(Dispatchers.IO) { FuentesEnUso.con(fuente(1)) { cliente(400_000, pausa = 100).newCall(pedido).await().use { it.body.bytes() } } }
            while (servidos.get() == 0L) delay(5)
            t.cancel()
            t.join()
            assertTrue(llamada!!.isCanceled())
            assertTrue(FuentesEnUso.activas.isEmpty())
        }
    }

    @Test fun `el limite de tiempo de una extension no cancela a quien pidio`() = runBlocking {
        val e = error { FuentesEnUso.con(fuente(1)) { withTimeout(20) { delay(5_000) } } }
        assertTrue("$e", e is FuenteFrenada && e !is CancellationException)
    }
}
