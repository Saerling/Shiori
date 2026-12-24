package com.example.lector.ui

import androidx.compose.foundation.border

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lector.TareaCopia
import kotlinx.coroutines.delay

private val Verde get() = legibleSobreLuz(Color(0xFF5DD39E))
private val Ambar get() = legibleSobreLuz(Color(0xFFF2C14E))
private val Rojo get() = legibleSobreLuz(Color(0xFFEE5A52))


/** Panel con el informe de la última copia: lo que salió bien, avisos y errores. */
@Composable
fun InformeCopia() {
    val informe = TareaCopia.informe ?: return
    if (!TareaCopia.verInforme) return
    HojaLector({ TareaCopia.verInforme = false }, centrado = true) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
            LText(informe.titulo, LectorType.Hero)
            LText(
                (if (informe.conErrores) "Terminó con errores" else "Terminó bien") + " · " + TareaCopia.duracion(informe.duracionMs),
                LectorType.Label, color = LectorColors.Muted,
            )
            Spacer(Modifier.height(16.dp))
            Seccion("Correcto", informe.bien, Verde, Icons.Rounded.Check)
            Seccion("Avisos", informe.avisos, Ambar, Icons.Rounded.Warning)
            Seccion("Errores", informe.errores, Rojo, Icons.Rounded.Close)
        }
    }
}

@Composable
private fun Seccion(titulo: String, lineas: List<String>, color: Color, icono: androidx.compose.ui.graphics.vector.ImageVector) {
    if (lineas.isEmpty()) return
    LText(titulo, LectorType.Label, Modifier.padding(top = 8.dp, bottom = 8.dp), color = LectorColors.Muted)
    Column(Modifier.fillMaxWidth().clip(SuaveShape(20.dp)).background(LectorColors.HojaFila).padding(vertical = 6.dp)) {
        lineas.forEach { l ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 1.dp).size(20.dp).clip(CircleShape).background(color.copy(alpha = 0.2f)), Alignment.Center) {
                    Icon(icono, null, tint = color, modifier = Modifier.size(13.dp))
                }
                Spacer(Modifier.width(12.dp))
                LText(l, LectorType.Body, Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}
