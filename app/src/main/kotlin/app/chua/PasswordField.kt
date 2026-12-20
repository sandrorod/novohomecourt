package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Campo de senha com o olho que mostra ou esconde o que foi digitado. Começa sempre escondido. */
@Composable fun PasswordField(value: String, change: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null, /** Tecla de concluir do teclado. */ done: (() -> Unit)? = null) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(value, { change(it.take(64)) }, modifier, label = { Text(label) }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (done != null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default), keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = done?.let { { it() } }),
        trailingIcon = { IconButton({ show = !show }, Modifier.semantics { contentDescription = if (show) "Esconder senha" else "Mostrar senha" }) { Eye(crossed = show) } },
        supportingText = hint?.let { { Text(it) } })
}

/** Olho aberto: toque para ver. Riscado: toque para esconder. */
@Composable private fun Eye(crossed: Boolean) { val color = Soft; Canvas(Modifier.size(24.dp)) {
    val w = size.width; val h = size.height; val line = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
    drawPath(Path().apply { moveTo(w * .08f, h * .5f); quadraticBezierTo(w * .5f, -h * .02f, w * .92f, h * .5f); quadraticBezierTo(w * .5f, h * 1.02f, w * .08f, h * .5f); close() }, color, style = line)
    drawCircle(color, w * .13f, center, style = line)
    if (crossed) drawLine(color, Offset(w * .16f, h * .12f), Offset(w * .84f, h * .88f), 1.8.dp.toPx(), StrokeCap.Round)
} }
