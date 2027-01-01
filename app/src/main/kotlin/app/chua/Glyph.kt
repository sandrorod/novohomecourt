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
enum class Ic { BELL, HISTORY, EDIT, TRASH, POWER, PLUS, PEOPLE, LIST, TUNE, CAMERA, THEME, CARD, USER, SHIELD, HELP, INFO, GRIP, NEXT, DOWN, RESEND, CLOSE, CHECK, FILE, OUT, KEY, SEND, BACK, ARC, ARCS, BODY, VOICE, MUTE, NET, FIRE, WHISTLE, SIDE, DOWN_FILE, PHOTO, MAIL, GOOGLE, APPLE, CHIP, TRIPOD, FRAME, SUN, PLAY, BAG, ALL, SEARCH, CLOCK, SHIRT, PAUSE, EXPAND, SHRINK, SPEED }

fun DrawScope.glyph(i: Ic, c: Color) {
    val u = size.minDimension / 24f; val st = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun l(vararg p: Float, close: Boolean = false) = drawPath(Path().apply { moveTo(p[0] * u, p[1] * u); for (k in 2 until p.size step 2) lineTo(p[k] * u, p[k + 1] * u); if (close) close() }, c, style = st)
    fun o(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u), style = st)
    fun dot(x: Float, y: Float, r: Float) = drawCircle(c, r * u, Offset(x * u, y * u))
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float) = drawArc(c, from, sweep, false, Offset((x - r) * u, (y - r) * u), Size(2 * r * u, 2 * r * u), style = st)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) = drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = st)
    when (i) {
        Ic.EXPAND -> { l(14.2f, 5f, 19f, 5f, 19f, 9.8f); l(19f, 5f, 13.4f, 10.6f); l(9.8f, 19f, 5f, 19f, 5f, 14.2f); l(5f, 19f, 10.6f, 13.4f) }
        Ic.SHRINK -> { l(18.6f, 10.2f, 13.8f, 10.2f, 13.8f, 5.4f); l(13.8f, 10.2f, 19.4f, 4.6f); l(5.4f, 13.8f, 10.2f, 13.8f, 10.2f, 18.6f); l(10.2f, 13.8f, 4.6f, 19.4f) }
        Ic.SPEED -> { arc(12f, 14f, 8.2f, 160f, 220f); l(12f, 14f, 15.8f, 9.6f); dot(12f, 14f, 1.6f) }
        Ic.PAUSE -> { l(9f, 6f, 9f, 18f); l(15f, 6f, 15f, 18f) }
        Ic.BELL -> { drawPath(Path().apply { moveTo(5 * u, 17 * u); lineTo(19 * u, 17 * u); cubicTo(17.2f * u, 15 * u, 17.2f * u, 13 * u, 17.2f * u, 10.4f * u); cubicTo(17.2f * u, 3.4f * u, 6.8f * u, 3.4f * u, 6.8f * u, 10.4f * u); cubicTo(6.8f * u, 13 * u, 6.8f * u, 15 * u, 5 * u, 17 * u); close() }, c, style = st); arc(12f, 18.4f, 2.2f, 10f, 160f) }
        Ic.HISTORY -> { arc(12.5f, 12f, 8f, -150f, 300f); l(4.6f, 4.6f, 5.2f, 8.4f, 9f, 7.8f); l(12.5f, 7.6f, 12.5f, 12.4f, 15.8f, 14.2f) }
        Ic.EDIT -> { l(4.5f, 19.5f, 5.6f, 15.2f, 16.4f, 4.4f, 19.6f, 7.6f, 8.8f, 18.4f, close = true); l(14f, 6.8f, 17.2f, 10f) }
        Ic.TRASH -> { l(4.5f, 7f, 19.5f, 7f); l(9.2f, 6.6f, 9.8f, 4.2f, 14.2f, 4.2f, 14.8f, 6.6f); l(6.2f, 7.4f, 7.2f, 20f, 16.8f, 20f, 17.8f, 7.4f); l(10.2f, 11f, 10.5f, 16.4f); l(13.8f, 11f, 13.5f, 16.4f) }
        Ic.SHIRT -> { l(8.4f, 4f, 6.2f, 6f, 6.2f, 9.6f, 4.6f, 11f, 4.6f, 20f, 19.4f, 20f, 19.4f, 11f, 17.8f, 9.6f, 17.8f, 6f, 15.6f, 4f); arc(12f, 4f, 3.6f, 0f, 180f) }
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
        Ic.BACK -> l(14.4f, 6.4f, 8.8f, 12f, 14.4f, 17.6f)
        Ic.ARC -> { drawPath(Path().apply { moveTo(3.6f * u, 19 * u); cubicTo(6 * u, 4 * u, 14 * u, 2 * u, 17 * u, 12.4f * u) }, c, style = st); l(13.2f, 16f, 20.8f, 16f) }
        Ic.ARCS -> { arc(12f, 19f, 8.6f, 180f, 180f); arc(12f, 19f, 5.2f, 180f, 180f); dot(12f, 19f, 1.5f) }
        Ic.BODY -> { o(12f, 4.8f, 2.2f); l(12f, 7.4f, 12f, 13.6f); l(5.6f, 9.4f, 12f, 8.8f, 18.4f, 9.4f); l(8f, 20.6f, 12f, 13.6f, 16f, 20.6f) }
        Ic.VOICE, Ic.MUTE -> { l(3.8f, 9.6f, 7.4f, 9.6f, 11.8f, 5.6f, 11.8f, 18.4f, 7.4f, 14.4f, 3.8f, 14.4f, close = true); if (i == Ic.MUTE) { l(15.6f, 9.4f, 20.8f, 14.6f); l(20.8f, 9.4f, 15.6f, 14.6f) } else { arc(12.6f, 12f, 4f, -48f, 96f); arc(12.6f, 12f, 7.6f, -48f, 96f) } }
        Ic.NET -> { l(3.6f, 6f, 20.4f, 6f); l(5.6f, 6.4f, 8.4f, 19.4f, 15.6f, 19.4f, 18.4f, 6.4f); l(9.8f, 6.4f, 14.6f, 19f); l(14.2f, 6.4f, 9.4f, 19f) }
        Ic.FIRE -> drawPath(Path().apply { moveTo(12.6f * u, 3 * u); cubicTo(13.4f * u, 7.4f * u, 18.6f * u, 9 * u, 18.6f * u, 14.4f * u); cubicTo(18.6f * u, 18.4f * u, 15.6f * u, 21 * u, 12 * u, 21 * u); cubicTo(8.4f * u, 21 * u, 5.4f * u, 18.4f * u, 5.4f * u, 14.6f * u); cubicTo(5.4f * u, 11.8f * u, 7 * u, 10.2f * u, 8 * u, 8.8f * u); cubicTo(8.6f * u, 10.4f * u, 9.4f * u, 11.2f * u, 10.4f * u, 11.4f * u); cubicTo(9.8f * u, 8.4f * u, 10.6f * u, 5 * u, 12.6f * u, 3 * u); close() }, c, style = st)
        Ic.WHISTLE -> { o(8.6f, 14f, 5f); l(8.6f, 9f, 20.4f, 9f, 20.4f, 13f, 13.4f, 13f); l(12f, 3.6f, 12f, 5.8f); l(16f, 4.2f, 15.2f, 6f); l(8f, 4.2f, 8.8f, 6f) }
        Ic.SIDE -> { box(3.4f, 6f, 8.4f, 12f, 1.8f); l(14.6f, 12f, 20.6f, 12f); l(17.8f, 9.2f, 20.6f, 12f, 17.8f, 14.8f) }
        Ic.DOWN_FILE -> { l(12f, 4f, 12f, 14.6f); l(7.6f, 10.6f, 12f, 15f, 16.4f, 10.6f); l(4.6f, 16f, 4.6f, 20f, 19.4f, 20f, 19.4f, 16f) }
        Ic.PHOTO -> { box(3.4f, 6.4f, 17.2f, 13f, 2.6f); o(12f, 13f, 3.4f); l(8.4f, 6.2f, 9.6f, 4.2f, 14.4f, 4.2f, 15.6f, 6.2f) }
        Ic.MAIL -> { box(3.4f, 5.4f, 17.2f, 13.2f, 2.4f); l(4.2f, 7.4f, 12f, 13f, 19.8f, 7.4f) }
        Ic.GOOGLE -> { val w = Stroke(3.6f * u); fun g(k: Long, from: Float, sweep: Float) = drawArc(Color(k), from, sweep, false, Offset(4.2f * u, 4.2f * u), Size(15.6f * u, 15.6f * u), style = w)
            g(0xFFEA4335, 195f, 120f); g(0xFFFBBC05, 152f, 43f); g(0xFF34A853, 45f, 107f); g(0xFF4285F4, 0f, 45f); drawRect(Color(0xFF4285F4), Offset(12 * u, 10.2f * u), Size(9.6f * u, 3.6f * u)) }
        Ic.APPLE -> drawPath(Path().apply { moveTo(12.1f * u, 7.4f * u); cubicTo(13.6f * u, 7.2f * u, 14.6f * u, 6.2f * u, 16.4f * u, 6.4f * u); cubicTo(17.9f * u, 6.5f * u, 19 * u, 7.1f * u, 19.7f * u, 8.2f * u); cubicTo(16.6f * u, 10.2f * u, 17.2f * u, 14.2f * u, 20.3f * u, 15.4f * u); cubicTo(19.4f * u, 17.8f * u, 17.7f * u, 20.8f * u, 15.8f * u, 20.8f * u); cubicTo(14.4f * u, 20.8f * u, 14 * u, 20 * u, 12.3f * u, 20 * u); cubicTo(10.6f * u, 20 * u, 10.1f * u, 20.8f * u, 8.8f * u, 20.8f * u); cubicTo(5.7f * u, 20.8f * u, 2.6f * u, 13.6f * u, 4.4f * u, 9.8f * u); cubicTo(5.3f * u, 7.8f * u, 6.9f * u, 6.5f * u, 8.6f * u, 6.5f * u); cubicTo(10 * u, 6.5f * u, 11 * u, 7.4f * u, 12.1f * u, 7.4f * u); close()
            moveTo(12 * u, 6.2f * u); cubicTo(11.8f * u, 4 * u, 13.6f * u, 2 * u, 15.7f * u, 1.8f * u); cubicTo(16 * u, 4.2f * u, 13.9f * u, 6.2f * u, 12 * u, 6.2f * u); close() }, c)
        Ic.CHIP -> { box(6.4f, 6.4f, 11.2f, 11.2f, 2f); for (k in listOf(9.4f, 14.6f)) { l(k, 3.2f, k, 6f); l(k, 18f, k, 20.8f); l(3.2f, k, 6f, k); l(18f, k, 20.8f, k) } }
        Ic.TRIPOD -> { box(8f, 3f, 8f, 8.6f, 1.6f); l(12f, 11.8f, 12f, 14.6f); l(12f, 14.6f, 6.8f, 21f); l(12f, 14.6f, 17.2f, 21f); l(12f, 14.6f, 12f, 21f) }
        Ic.FRAME -> { l(4f, 8.6f, 4f, 4.4f, 8.2f, 4.4f); l(15.8f, 4.4f, 20f, 4.4f, 20f, 8.6f); l(20f, 15.4f, 20f, 19.6f, 15.8f, 19.6f); l(8.2f, 19.6f, 4f, 19.6f, 4f, 15.4f); o(12f, 12f, 3f) }
        Ic.SUN -> { o(12f, 12f, 4f); for (k in 0 until 8) { val a = k * Math.PI / 4; val x = kotlin.math.cos(a).toFloat(); val y = kotlin.math.sin(a).toFloat(); l(12 + 6.8f * x, 12 + 6.8f * y, 12 + 8.8f * x, 12 + 8.8f * y) } }
        Ic.CLOCK -> { o(12f, 12f, 8.2f); l(12f, 7.2f, 12f, 12.2f, 15.4f, 14.2f) }
        Ic.SEARCH -> { o(10.5f, 10.5f, 6f); l(15f, 15f, 20f, 20f) }
        Ic.BAG -> { l(4.2f, 9f, 19.8f, 9f, 18.6f, 20f, 5.4f, 20f, close = true); arc(12f, 8.6f, 3.6f, 180f, 180f); l(8.4f, 8.6f, 8.4f, 9f); l(15.6f, 8.6f, 15.6f, 9f) }
        Ic.ALL -> { box(4f, 4f, 6.5f, 6.5f, 1.6f); box(13.5f, 4f, 6.5f, 6.5f, 1.6f); box(4f, 13.5f, 6.5f, 6.5f, 1.6f); box(13.5f, 13.5f, 6.5f, 6.5f, 1.6f) }
        Ic.PLAY -> drawPath(Path().apply { moveTo(7.6f * u, 4.6f * u); lineTo(19.4f * u, 12 * u); lineTo(7.6f * u, 19.4f * u); close() }, c)
        Ic.SEND -> { l(4f, 11.6f, 20.4f, 4f, 14.4f, 20.4f, 11f, 13.4f, close = true); l(11f, 13.4f, 20.4f, 4f) }
    }
}
@Composable fun Glyph(i: Ic, color: Color = Ink, size: Int = 24, modifier: Modifier = Modifier) = Canvas(modifier.size(size.dp)) { glyph(i, color) }
/** Botão só de ícone; [label] é lido por quem usa leitor de tela. */
@Composable fun IconBtn(i: Ic, label: String, modifier: Modifier = Modifier, color: Color = Ink, fill: Color = Raised, box: Int = 40, click: () -> Unit) =
    RoundIcon(label, click, modifier.size(box.dp), fill) { val p = size.minDimension * .25f; inset(p, p, p, p) { glyph(i, color) } }
