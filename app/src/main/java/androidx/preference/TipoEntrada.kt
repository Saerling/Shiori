package androidx.preference

import android.content.Context
import android.widget.EditText

/**
 * Qué se escribe en este ajuste (contraseña, número, dirección…), en los tipos de android.text.InputType. Las extensiones lo dicen al
 * preparar el campo de Android, que aquí se dibuja con Compose; el aviso solo es visible desde este paquete.
 */
fun EditTextPreference.tipoEntrada(ctx: Context): Int =
    runCatching { EditText(ctx).also { getOnBindEditTextListener()?.onBindEditText(it) }.inputType }.getOrDefault(0)
