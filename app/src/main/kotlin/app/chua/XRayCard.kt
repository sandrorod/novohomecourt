package app.chua

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Phase
import app.chua.core.Pt

private val PLATE = Color(0xFF15212B); private val BONE = Color(0xFFDCE8F2)
/** Quanto dura uma volta: preparar, soltar, terminar, a bola cair e um respiro. */ private const val LOOP = 3600

/** O corpo entre duas das três poses: 0 preparação, 1 soltura, 2 finalização. */
private fun pose(q: Float): Map<Int, Pt> { val l = listOf(Phase.SET, Phase.RELEASE, Phase.FINISH).map { SAMPLE.photos.getValue(it).p }; val i = q.toInt().coerceIn(0, 1); val z = (q - i).coerceIn(0f, 1f); val k = z * z * (3 - 2 * z)
    return l[i].mapNotNull { (n, a) -> l[i + 1][n]?.let { b -> n to Pt(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k) } }.toMap() }

/**
 * Entrada do Raio-X na tela inicial: uma chapa com o arremesso inteiro. O esqueleto se move, os instantes anteriores ficam
 * marcados atrás dele e o ângulo do cotovelo vai mudando.
 */
@Composable fun XRayCard(modifier: Modifier, open: () -> Unit) { val ctx = LocalContext.current; val m = rememberTextMeasurer()
    val still = remember { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val time = if (still) remember { mutableFloatStateOf(.42f) } else rememberInfiniteTransition(label = "chapa").animateFloat(0f, 1f, infiniteRepeatable(tween(LOOP, easing = LinearEasing), RepeatMode.Restart), label = "chapa")
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(PLATE).clickable(onClickLabel = "Abrir o Raio-X do arremesso", onClick = open)) {
        val text = 132.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
        Canvas(Modifier.fillMaxSize()) { plate(time.value, m, size.width - (text + 24.dp).toPx()) }
        Column(Modifier.align(Alignment.BottomEnd).padding(16.dp).width(text)) {
            Text("Raio-X do arremesso", color = Color.White, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            Text("Grave e veja\ncada ângulo", Modifier.padding(top = 4.dp), color = BONE.copy(alpha = .76f), fontSize = 14.sp, lineHeight = 18.sp) } } }

/** O corpo ocupa a altura toda da chapa, à esquerda; o aro fica no alto, à direita, por cima do nome. [free]: até onde o corpo e os ângulos podem ir sem encostar no texto. */
private fun DrawScope.plate(t: Float, m: androidx.compose.ui.text.TextMeasurer, free: Float) {
    val top = 16.dp.toPx(); val k = (size.height - 32.dp.toPx()) / 254f; val x0 = 20.dp.toPx() - 72f * k
    // O número do joelho é o que chega mais perto do texto: na última pose ele fica à direita da junta, e cresce com a letra do celular.
    val room = (free - x0 - 106f * k - 48.dp.toPx() * fontScale.coerceAtLeast(1f)) / 2; val step = room.coerceIn(16.dp.toPx(), 48.dp.toPx())
    fun put(q: Float) = pose(q).mapValues { Offset(x0 + q * step + it.value.x * k, top + (it.value.y - 12f) * k) }
    val q = if (t < .12f) 0f else if (t < .36f) (t - .12f) / .24f else if (t < .48f) 1f + (t - .36f) / .12f else 2f
    // Os três momentos do arremesso, sempre na chapa; o corpo aceso passa por eles.
    for (g in 0..2) { val p = put(g.toFloat()); for ((a, b) in BONES) { val u = p[a] ?: continue; val v = p[b] ?: continue; drawLine(BONE, u, v, 2.dp.toPx(), StrokeCap.Round, alpha = .2f) } }
    val rim = Offset(size.width - 44.dp.toPx(), 44.dp.toPx()); val rw = 16.dp.toPx(); val post = rim.x + rw + 6.dp.toPx()
    drawLine(BONE, Offset(post, 14.dp.toPx()), Offset(post, 52.dp.toPx()), 3.dp.toPx(), StrokeCap.Round, alpha = .6f); drawLine(Ball, rim - Offset(rw, 0f), rim + Offset(rw, 0f), 3.dp.toPx(), StrokeCap.Round)
    for (i in 0..3) { val u = -1f + i * 2f / 3; drawLine(BONE, rim + Offset(rw * u, 2.dp.toPx()), rim + Offset(rw * u * .6f, 18.dp.toPx()), 1.dp.toPx(), alpha = .5f) }
    fun hand(z: Float) = put(z).let { p -> ((p[15] ?: Offset.Zero) + (p[16] ?: Offset.Zero)) / 2f + Offset(3f * k, -12f * k) }
    val from = hand(1f); val lift = (minOf(from.y, rim.y) - 12.dp.toPx()).coerceAtLeast(4.dp.toPx()); fun fly(z: Float) = Offset(from.x + (rim.x - from.x) * z, from.y + (rim.y - from.y) * z - 4 * z * (1 - z) * lift)
    for (i in 1..21) drawCircle(Ball, 1.2.dp.toPx(), fly(i / 22f), alpha = .4f)
    val z = ((t - .36f) / .28f).coerceIn(0f, 1.25f); val ball = if (z <= 0) hand(q) else if (z < 1) fly(z) else rim + Offset(0f, (z - 1) * 90.dp.toPx())
    if (t < .7f) drawCircle(Ball, 6.dp.toPx(), ball)
    val fade = if (t > .94f) (1 - t) / .06f else 1f; if (fade > .05f) xbody(put(q), SAMPLE.right, m.takeIf { room >= 16.dp.toPx() } /* sem espaço, ficam só os arcos */, ground = false, sp = 13f, bone = BONE.copy(alpha = fade), tones = Lime to Lime)
}
