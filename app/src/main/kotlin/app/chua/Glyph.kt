package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.dp

/** Os ícones do app, todos no mesmo traço e numa grade de 24. */
enum class Ic { BELL, HISTORY, EDIT, TRASH, POWER, PLUS, PEOPLE, LIST, TUNE, CAMERA, THEME, CARD, USER, SHIELD, HELP, INFO, GRIP, NEXT, DOWN, RESEND, CLOSE, CHECK, FILE, OUT, KEY, SEND }

fun DrawScope.glyph(i: Ic, c: Color) {
    val u = size.minDimension / 24f; val st = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun l(vararg p: Float, close: Boolean = false) = drawPath(Path().apply { moveTo(p[0] * u, p[1] * u); for (k in 2 until p.size step 2) lineTo(p[k] * u, p[k + 1] * u); if (close) close() }, c, style = st)
    fun o(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u), style = st)
    fun dot(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u))
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float) = drawArc(c, from, sweep, false, Offset((x - r) * u, (y - r) * u), Size(2 * r * u, 2 * r * u), style = st)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) = drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = st)
    when (i) {
        Ic.BELL -> { drawPath(Path().apply { moveTo(5 * u, 17 * u); lineTo(19 * u, 17 * u); cubicTo(17.2f * u, 15 * u, 17.2f * u, 13 * u, 17.2f * u, 10.4f * u); cubicTo(17.2f * u, 3.4f * u, 6.8f * u, 3.4f * u, 6.8f * u, 10.4f * u); cubicTo(6.8f * u, 13 * u, 6.8f * u, 15 * u, 5 * u, 17 * u); close() }, c, style = st); arc(12f, 18.4f, 2.2f, 10f, 160f) }
        Ic.HISTORY -> { arc(12.5f, 12f, 8f, -150f, 300f); l(4.6f, 4.6f, 5.2f, 8.4f, 9f, 7.8f); l(12.5f, 7.6f, 12.5f, 12.4f, 15.8f, 14.2f) }
        Ic.EDIT -> { l(4.5f, 19.5f, 5.6f, 15.2f, 16.4f, 4.4f, 19.6f, 7.6f, 8.8f, 18.4f, close = true); l(14f, 6.8f, 17.2f, 10f) }
        Ic.TRASH -> { l(4.5f, 7f, 19.5f, 7f); l(9.2f, 6.6f, 9.8f, 4.2f, 14.2f, 4.2f, 14.8f, 6.6f); l(6.2f, 7.4f, 7.2f, 20f, 16.8f, 20f, 17.8f, 7.4f); l(10.2f, 11f, 10.5f, 16.4f); l(13.8f, 11f, 13.5f, 16.4f) }
        Ic.POWER -> { arc(12f, 12.8f, 7.4f, -52f, 284f); l(12f, 3.8f, 12f, 11.4f) }
        Ic.PLUS -> { l(12f, 5.5f, 12f, 18.5f); l(5.5f, 12f, 18.5f, 12f) }
        Ic.PEOPLE -> { o(9f, 8.4f, 3.3f); arc(9f, 19.6f, 6f, 190f, 160f); arc(15.6f, 8.4f, 3.1f, -90f, 180f); arc(15.4f, 19.6f, 5.8f, -72f, 62f) }
        Ic.LIST -> { box(5f, 4.6f, 14f, 16f, 2.4f); l(9f, 3.4f, 15f, 3.4f, 15f, 6.2f, 9f, 6.2f, close = true); l(8.6f, 11f, 15.4f, 11f); l(8.6f, 15.4f, 13.4f, 15.4f) }
        Ic.TUNE -> { l(3.5f, 8f, 5.6f, 8f); o(8.2f, 8f, 2.6f); l(10.8f, 8f, 20.5f, 8f); l(3.5f, 16f, 13.2f, 16f); o(15.8f, 16f, 2.6f); l(18.4f, 16f, 20.5f, 16f) }
        Ic.CAMERA -> { box(3f, 6.4f, 12.6f, 11.2f, 2.4f); l(15.8f, 11f, 21f, 7.8f, 21f, 16.2f, 15.8f, 13f) }
        Ic.THEME -> { o(12f, 12f, 8f); drawArc(c, -90f, 180f, true, Offset(4 * u, 4 * u), Size(16 * u, 16 * u)) }
        Ic.CARD -> { box(3f, 5.4f, 18f, 13.2f, 2.4f); l(3.4f, 10f, 20.6f, 10f); l(6.6f, 14.8f, 10f, 14.8f) }
        Ic.USER -> { o(12f, 8.2f, 3.9f); arc(12f, 20.8f, 7.6f, 196f, 148f) }
        Ic.SHIELD -> { drawPath(Path().apply { moveTo(12 * u, 3.4f * u); lineTo(19 * u, 6 * u); lineTo(19 * u, 11.4f * u); cubicTo(19 * u, 16.2f * u, 15.8f * u, 19.2f * u, 12 * u, 20.8f * u); cubicTo(8.2f * u, 19.2f * u, 5 * u, 16.2f * u, 5 * u, 11.4f * u); lineTo(5 * u, 6 * u); close() }, c, style = st); l(8.8f, 12f, 11.2f, 14.4f, 15.4f, 9.8f) }
        Ic.HELP -> { box(7f, 3f, 10f, 18f, 2.2f); l(10.6f, 18f, 13.4f, 18f); l(3.6f, 8f, 3.6f, 16f); l(20.4f, 8f, 20.4f, 16f) }
        Ic.INFO -> { o(12f, 12f, 8.4f); dot(12f, 8f, 1.2f); l(12f, 11.4f, 12f, 16.4f) }
        Ic.GRIP -> for (y in 0..2) for (x in 0..1) dot(9f + 6 * x, 6.5f + 5.5f * y, 1.5f)
        Ic.NEXT -> l(9.6f, 6.4f, 15.2f, 12f, 9.6f, 17.6f)
        Ic.DOWN -> l(6.4f, 9.6f, 12f, 15.2f, 17.6f, 9.6f)
        Ic.RESEND -> { arc(12f, 12f, 7.8f, -60f, 300f); l(16.4f, 8.4f, 16.2f, 5f, 19.6f, 4.6f) }
        Ic.CLOSE -> { l(6.4f, 6.4f, 17.6f, 17.6f); l(17.6f, 6.4f, 6.4f, 17.6f) }
        Ic.CHECK -> l(5.6f, 12.6f, 10f, 17f, 18.6f, 7.4f)
        Ic.FILE -> { l(6f, 3.6f, 13.6f, 3.6f, 18.4f, 8.4f, 18.4f, 20.4f, 6f, 20.4f, close = true); l(13.4f, 3.8f, 13.4f, 8.6f, 18.2f, 8.6f) }
        Ic.OUT -> { l(13.4f, 4f, 5f, 4f, 5f, 20f, 13.4f, 20f); l(10f, 12f, 20f, 12f); l(16.4f, 8.2f, 20.2f, 12f, 16.4f, 15.8f) }
        Ic.KEY -> { o(8f, 15.6f, 3.9f); l(10.8f, 12.8f, 19.4f, 4.2f); l(16f, 7.6f, 18.8f, 10.4f) }
        Ic.SEND -> { l(4f, 11.6f, 20.4f, 4f, 14.4f, 20.4f, 11f, 13.4f, close = true); l(11f, 13.4f, 20.4f, 4f) }
    }
}
@Composable fun Glyph(i: Ic, color: Color = Ink, size: Int = 24, modifier: Modifier = Modifier) = Canvas(modifier.size(size.dp)) { glyph(i, color) }
/** Botão só de ícone; [label] é lido por quem usa leitor de tela. */
@Composable fun IconBtn(i: Ic, label: String, modifier: Modifier = Modifier, color: Color = Ink, fill: Color = Raised, box: Int = 40, click: () -> Unit) =
    RoundIcon(label, click, modifier.size(box.dp), fill) { val p = size.minDimension * .25f; inset(p, p, p, p) { glyph(i, color) } }
