package com.example.lector.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Tarjeta plana con borde fino. */
@Composable
fun TarjetaPerfil(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, tint: Color = LectorColors.Text, content: @Composable BoxScope.() -> Unit) {
    val forma = SuaveShape(14.dp)
    Box(
        modifier.fillMaxWidth().clip(forma).background(LectorColors.Card).border(0.6.dp, if (tint == LectorColors.Text) LectorColors.Linea else tint.copy(alpha = 0.5f), forma)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(14.dp),
        content = content,
    )
}
