package com.example.lector

import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.UnknownServiceException

/**
 * Solo conexiones cifradas, tampoco si una web redirige a «http://». Las fuentes pueden ir sin cifrar (xml/red.xml), pero no lo
 * que lleva tu contraseña (WebDAV, los servicios de seguimiento) ni lo que instala código (los listados de extensiones y sus archivos).
 */
fun OkHttpClient.Builder.soloCifrado(aviso: String): OkHttpClient.Builder =
    connectionSpecs(listOf(ConnectionSpec.MODERN_TLS)).addInterceptor { c ->
        if (!c.request().isHttps) throw IOException(aviso)
        try { c.proceed(c.request()) } catch (e: UnknownServiceException) { throw IOException(aviso, e) } // redirigía a http
    }
