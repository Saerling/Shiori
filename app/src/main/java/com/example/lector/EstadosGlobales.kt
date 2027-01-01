package com.example.lector

import com.example.lector.herramientas.ReplayRegistro
import com.example.lector.ui.*
import com.example.lector.ui.actualizaciones.EstadoActualizaciones
import com.example.lector.ui.actualizaciones.FiltrosActualizaciones
import com.example.lector.ui.home.SeleccionInicio
import com.example.lector.ui.migrar.HistorialMigraciones
import com.example.lector.ui.migrar.OpcionesMigrar

/**
 * Crea, en el hilo principal y antes de pintar nada, todos los `object` que guardan estado de Compose.
 *
 * Un `object` se crea la primera vez que alguien lo toca. Si lo hacía un hilo de fondo mientras se pintaba la primera
 * pantalla, su estado era más nuevo que esa pantalla y al leerlo Compose cerraba la app («Reading a state that was created
 * after the snapshot was taken»). Pasaba al volver a Shiori después de que Android la hubiera cerrado estando detrás.
 *
 * Son solo variables: no lee archivos ni arranca nada. Un `object` nuevo con estado se añade aquí (lo vigila EstadosGlobalesTest).
 */
internal fun crearEstadosGlobales(): Int = listOf<Any>(
    Descargas, ModoContenido, NuevaVersion, TareaCopia, Actualizador, ReplayRegistro,
    ArranqueRevelado, Aspecto, MovimientoApp, GestosCapitulos, FuentesOmitidas, Hojas, Duplicados, NovedadesGuardadas, Hojeo,
    BusquedasRecientes, EnInicio, HoraClara, MovimientoReducido, TemaActual, GestoAtras, BarraCompacta,
    EstadoActualizaciones, FiltrosActualizaciones, SeleccionInicio, SueloAvisos, OpcionesMigrar, HistorialMigraciones,
).size
