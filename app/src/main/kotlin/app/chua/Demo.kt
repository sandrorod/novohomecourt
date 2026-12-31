package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.chua.core.Contest
import app.chua.core.Mode
import app.chua.core.MoveGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A demonstração de um exercício: o movimento do boneco e o que se conta nele.
 * [unit] = nome do que é contado e [per] = quantos acontecem a cada volta do movimento.
 */
class Demo(val clip: String, val unit: String, val per: Int)

/** Todo [Mode] precisa de uma linha aqui e de um desenho em [scene]: sem "else", um exercício novo só compila com a sua demonstração. */
fun Mode.demo(): Demo = when (this) {
    Mode.SINGLE -> Demo("toque", "toques", 2); Mode.DOUBLE -> Demo("duplo", "alvos", 2); Mode.CONTROL -> Demo("crossover", "barras", 2); Mode.CROSS -> Demo("turbo", "trocas de mão", 2)
    Mode.HESITATE -> Demo("hesita", "paradas no verde", 1); Mode.MIX -> Demo("toque", "desafios", 1); Mode.RHYTHM -> Demo("drible", "dribles", 2); Mode.RAIN -> Demo("pega_drible", "bolas pegas", 2)
    Mode.BURST -> Demo("conduz", "arranques", 2); Mode.LEVELS -> Demo("niveis", "dribles", 6); Mode.HEIGHTS -> Demo("alturas", "dribles", 7)
    Mode.REACT -> Demo("reacao", "alvos", 3); Mode.SLIDE -> Demo("defesa", "travessias", 2); Mode.SPLIT -> Demo("avanco", "arranques", 2); Mode.HURDLE -> Demo("barreiras", "barreiras", 2); Mode.JUMP -> Demo("salto", "saltos", 1)
    Mode.SHADOW -> Demo("sombra", "deslizes", 2); Mode.FOUR -> Demo("quatro", "ordens", 4); Mode.LASER -> Demo("laser", "feixes", 2)
    Mode.MATH -> Demo("conta", "contas", 1); Mode.SPELL -> Demo("soletra", "letras", 3); Mode.SUMS -> Demo("soma", "contas", 1)
    Mode.CATCH -> Demo("pegar", "bolas pegas", 2); Mode.SURVIVE -> Demo("salva", "bolas salvas", 2); Mode.COLORS -> Demo("cores", "mãos certas", 2); Mode.SLICE -> Demo("corte", "cortes", 2); Mode.DODGE -> Demo("desvio", "desvios", 2); Mode.BOUNCE -> Demo("maluca", "bolas pegas", 2)
    Mode.JACKS -> Demo("polichinelo", "polichinelos", 1); Mode.KNEES -> Demo("joelhos", "joelhos", 2); Mode.QUICK -> Demo("pes_rapidos", "passos", 2); Mode.SQUATJUMP -> Demo("agacha_salta", "saltos", 1); Mode.BURPEE -> Demo("burpee", "burpees", 1)
    Mode.SHUTTLE -> Demo("vai_volta", "toques no chão", 2); Mode.SKATER -> Demo("patinador", "saltos", 2); Mode.REBOUND -> Demo("rebote", "rebotes", 1); Mode.CORNERS -> Demo("cantos", "cantos", 4); Mode.CIRCUIT -> Demo("polichinelo", "exercícios", 1)
    Mode.SITUP -> Demo("abdominal", "abdominais", 1); Mode.BICYCLE -> Demo("bicicleta", "pedaladas", 2); Mode.VUP -> Demo("canivete", "canivetes", 1); Mode.CLIMBER -> Demo("escalador", "joelhos", 2); Mode.PLANK -> Demo("prancha", "segundos", 2); Mode.PUSHUP -> Demo("flexao", "flexões", 1); Mode.CORE -> Demo("canivete", "exercícios", 1)
    Mode.PARITY -> Demo("toque", "respostas", 2); Mode.COUNT -> Demo("drible", "dribles", 2); Mode.SEQUENCE -> Demo("conta", "sequências", 1); Mode.STROOP -> Demo("duplo", "cores certas", 2); Mode.MEMORY -> Demo("toque", "luzes", 2)
    Mode.BRAIN -> Demo("toque", "desafios", 1); Mode.STARTER -> Demo("polichinelo", "exercícios", 1); Mode.BASIC -> Demo("drible", "desafios", 1); Mode.SHOW -> Demo("crossover", "trocas", 2)
}
fun Drill.demo(): Demo = mode?.demo() ?: if (warm != null) Demo(warm.parts.first().clip, "", 1) else when (id) {
    "livre", "duelo" -> Demo("arremesso", "arremessos", 1)
    "onfire" -> Demo("arremesso", "cestas", 2)
    "um_contra_um" -> Demo("arremesso", "arremessos", 1)
    "vinte" -> Demo("arremesso", "cestas", 1)
    "minuto" -> Demo("rapido", "arremessos", 1)
    "tres_pontos" -> Demo("rack", "arremessos", 1)
    "lance_livre" -> Demo("lance_livre", "lances", 1)
    "volta" -> Demo("passo", "arremessos", 1)
    "meia" -> Demo("finta", "arremessos", 1)
    "sem_errar" -> Demo("festa", "seguidas", 1)
    else -> error("O treino $id não tem demonstração própria")
}
/** Treinos que juntam vários mostram um de cada vez. */
private fun Mode.tour(): List<Mode>? = when (this) { Mode.CIRCUIT -> MoveGame.ROUND; Mode.CORE -> MoveGame.ABS; Mode.MIX -> MoveGame.MIXED; Mode.BRAIN -> MoveGame.MINDS; Mode.STARTER -> MoveGame.EASY; Mode.BASIC -> MoveGame.BASICS; else -> null }
private const val STOP = 3.6f

private val Off = Color.White.copy(alpha = .3f); private val Red = Color(0xFFFF4D4D); private val Amber = Color(0xFFFFC23D)
private fun DrawScope.dash(a: Offset, b: Offset, c: Color, w: Float) = drawLine(c, a, b, w, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(w * 3.2f, w * 3f)))
private fun wait(t: Float, due: Float, cycle: Float) = ((due - t) % cycle + cycle) % cycle

/** Os três tamanhos de letra das cenas, em metros do boneco: a pergunta ou o placar, a ordem e o nome de uma linha. Qualquer outro cai no mais perto. */
private fun letter(big: Float) = if (big > .2f) .24f else if (big > .13f) .15f else .115f

/**
 * O que existe em volta do boneco em cada exercício. [t] = instante dentro do movimento, [run] = relógio corrido, [loop] = quantas voltas já deu.
 * As medidas de [m] são em metros a partir do meio dos pés, as mesmas em que os movimentos foram desenhados.
 */
private fun DrawScope.scene(mode: Mode, t: Float, cx: Float, scale: Float, foot: Float, run: Float, loop: Int, tm: TextMeasurer, behind: Boolean, still: Boolean = false) {
    val u = size.height * .72f * scale / 1.9f; val base = Offset(size.width * cx, size.height * foot); val k = .105f * u
    fun m(x: Float, y: Float) = base + Offset(x * u, -y * u)
    // Na miniatura parada, o alto fica livre para o selo da duração.
    fun txt(s: String, at: Offset, big: Float, c: Color, a: Float = 1f) = if (still && at.y < size.height * .22f) Unit else if (c == Dark) inside(tm, s, at, big * u / density / fontScale, most = k * 1.9f) else words(tm, s, at, letter(big) * u / density / fontScale, c, a)
    /** Alvo que espera o toque em [due] e estoura na hora. */
    fun hit(x: Float, y: Float, due: Float, cycle: Float, c: Color, lead: Float = .9f, label: String = "") { val q = wait(t, due, cycle); val p = m(x, y)
        if (q < lead) { targetAt(p, k * 1.12f, c, (q / lead).coerceIn(.06f, 1f)); if (label.isNotEmpty()) txt(label, p, .17f, Dark) } else if (cycle - q < .28f) { val z = (cycle - q) / .28f; drawCircle(c, k * (1.2f + 1.4f * z), p, 1 - z, Stroke(k * .25f * (1 - z) + 1f)) } }
    fun fall(x: Float, y: Float, due: Float, cycle: Float, lead: Float = 1.1f, speed: Float = .75f, draw: (Offset) -> Unit) { val q = wait(t, due, cycle); if (q < lead) draw(m(x, y + q * speed)) else if (cycle - q < .25f) { val z = (cycle - q) / .25f; drawCircle(Lime, k * (1.1f + 1.5f * z), m(x, y), 1 - z, Stroke(k * .25f)) } }
    fun mat(w: Float) { val a = m(-w / 2, .0f); drawRoundRect(Color(0xFF2E5E7A), a - Offset(0f, k * .35f), Size(w * u, k * 1.1f), CornerRadius(k * .5f)); drawRoundRect(Color.White.copy(alpha = .18f), a - Offset(0f, k * .35f), Size(w * u, k * .3f), CornerRadius(k * .5f)) }
    if (behind) { when (mode) { // o que fica atrás do boneco
        Mode.SITUP, Mode.BICYCLE, Mode.VUP, Mode.CLIMBER, Mode.PLANK, Mode.PUSHUP -> mat(2.1f); Mode.BURPEE -> mat(1.9f)
        Mode.QUICK -> for (i in -2..2) for (j in 0..1) { val on = (run * 4.76f).toInt() % 2 == (i + j + 8) % 2; val a = m(i * .34f - .16f, .06f - j * .13f); drawRoundRect(if (on) Lime.copy(alpha = .75f) else Off, a, Size(.31f * u, .10f * u), CornerRadius(k * .2f), style = if (on && i in -1..0) androidx.compose.ui.graphics.drawscope.Fill else Stroke(k * .14f)) }
        Mode.REBOUND -> hoopArt(m(.62f, 2.35f), .34f * u)
        Mode.KNEES -> dash(m(-.62f, .62f), m(.62f, .62f), Cyan, k * .2f)
        Mode.SKATER -> for (q in intArrayOf(1, -1)) { val on = if (q > 0) t < .35f || t > 1.75f else t in .80f..1.3f; val c = m(q * .42f, .01f); drawOval(if (on) Lime.copy(alpha = .6f) else Off, c - Offset(.2f * u, .07f * u), Size(.4f * u, .14f * u), style = if (on) androidx.compose.ui.graphics.drawscope.Fill else Stroke(k * .16f)) }
        Mode.SHADOW -> { val x = -.22f * cos(t * 2 * PI / 1.6).toFloat(); val a = m(x - .36f, 1.75f); drawRoundRect(Brush.verticalGradient(listOf(Cyan.copy(alpha = .05f), Cyan.copy(alpha = .42f)), a.y, base.y), a, Size(.72f * u, base.y - a.y), CornerRadius(.3f * u)) }
        else -> Unit }; return }
    when (mode) {
        // ---- drible
        Mode.SINGLE -> { hit(.69f, 1.68f, .5f, 2.8f, Lime); hit(.80f, .60f, 1.92f, 2.8f, Lime) }
        Mode.DOUBLE -> { hit(.55f, 1.36f, .32f, 2.8f, Lime, 1.5f); hit(-.55f, 1.36f, 1.72f, 2.8f, Cyan, 1.5f) }
        Mode.CONTROL -> { val s = cos(t * 2 * PI / 1.4).toFloat(); for (q in intArrayOf(1, -1)) tubeAt(m(q * .80f, 0f).x, m(0f, 1.35f).y, m(0f, .1f).y, k * 1.1f, if (q * s < 0) Lime else Cyan, (.5f - q * s / 2)) }
        Mode.CROSS -> { val left = 1 - (run % 3f) / 3f; val a = m(-.55f, 1.98f); drawRoundRect(Off, a, Size(1.1f * u, k * .7f), CornerRadius(k)); drawRoundRect(Cyan, a, Size(1.1f * u * left, k * .7f), CornerRadius(k)); txt("TURBO", m(0f, 2.16f), .15f, Cyan); for (q in intArrayOf(1, -1)) { val z = ((t + if (q > 0) .42f else 0f) % .84f) / .3f; if (z < 1) txt("+3", m(q * .66f, .72f + .25f * z), .17f, Color.White, 1 - z) } }
        Mode.HESITATE -> { val c = if (t < .7f) Red else if (t < 1.4f) Amber else Color(0xFF3BE37A); val p = m(.62f, 1.64f); if (t < 2.0f) targetAt(p, k * 1.2f, c, 1f) else { val z = (t - 2f) / .4f; drawCircle(c, k * (1.2f + z), p, 1 - z, Stroke(k * .25f)) }
            for (i in 0..2) drawCircle(listOf(Red, Amber, Color(0xFF3BE37A))[i], k * .42f, m(-.74f, 1.62f - i * .17f), if ((t / .7f).toInt().coerceAtMost(2) == i) 1f else .22f); if (t in 1.4f..2f) txt("PARE E TOQUE", m(0f, 2.08f), .14f, Color.White) }
        Mode.RHYTHM -> { val z = (t % .7f) / .7f; val q = ((z + .5f) % 1f); drawOval(Ball.copy(alpha = .8f * (1 - q)), m(-.40f, .02f) - Offset(.5f * q * u, .13f * q * u), Size(1f * q * u, .26f * q * u), style = Stroke(k * .25f)); for (i in 0..6) { val h = .10f + .22f * abs(sin(run * 4.5f + i * 1.1f)); drawRoundRect(if (i < 5) Lime else Amber, m(.60f + i * .075f, h + .55f), Size(.05f * u, h * u), CornerRadius(k * .2f)) } }
        Mode.RAIN -> { fall(.54f, 1.98f, .42f, 2.8f) { basketball(it, k * 1.15f, run * 90) }; fall(.20f, 2.10f, 1.86f, 2.8f) { starAt(it, k) } }
        Mode.BURST -> for (q in intArrayOf(1, -1)) { val on = (q > 0) == (t < 1.2f); tubeAt(m(q * .84f, 0f).x, m(0f, 1.33f).y, m(0f, .1f).y, k, if (on) Cyan else Off, if (on) (t % 1.2f) / 1.2f else 0f); if (on) for (i in 0..2) { val x = q * (.1f + .18f * i); arrowAt(m(x, -.07f), k * .5f, q, Cyan.copy(alpha = .3f + .25f * i)) } }
        Mode.LEVELS -> { val low = t >= 1.2f; for ((y, on, s) in listOf(Triple(.78f, !low, "ALTO"), Triple(.46f, low, "BAIXO"))) { dash(m(-.95f, y), m(.75f, y), if (on) Lime else Off, k * .2f); txt(s, m(.72f, y + .1f), .13f, if (on) Lime else Color.White, if (on) 1f else .5f) } }
        Mode.HEIGHTS -> { val now = if (t < 1.08f) 0 else if (t < 2.08f) 1 else 2; listOf(.36f to "BAIXO", .60f to "CINTURA", .86f to "ACIMA").forEachIndexed { i, (y, s) -> val on = i == now; dash(m(-.98f, y), m(-.62f, y), if (on) Lime else Off, k * .2f); dash(m(.62f, y), m(.98f, y), if (on) Lime else Off, k * .2f); txt(s, m(.82f, y + .09f), .11f, if (on) Lime else Color.White, if (on) 1f else .5f) } }
        // Cada troca vale mais do que a anterior: os pontos saem da mão e o multiplicador cresce.
        Mode.SHOW -> { val n = if (still) 3 else 1 + (loop * 2 + (if (t > .7f) 1 else 0)) % 8 / 2; for ((due, q) in listOf(.35f to 1, 1.05f to -1)) { val z = ((t - due + 1.4f) % 1.4f) / .7f; if (still && q > 0 || !still && z < 1f) { val a = if (still) 0f else z; val p = m(q * .62f, .62f + .34f * a); txt("+${2 * n}", p, .15f, Lime, 1 - a * a); if (!still) drawCircle(Lime, k * (.8f + 1.6f * a), m(q * .5f, .3f), 1 - a, Stroke(k * .22f)) } }
            txt("×$n", m(0f, 2.12f), .24f, if (n == 4) Lime else Color.White); for (i in 0..3) drawRoundRect(if (i < n) Lime else Off, m(-.36f + i * .185f, 1.93f), Size(.16f * u, .035f * u), CornerRadius(k)) }
        // ---- reação e pernas
        Mode.REACT -> { hit(.68f, 1.84f, .48f, 3f, Lime); hit(-.88f, 1.16f, 1.48f, 3f, Lime); hit(.16f, .24f, 2.48f, 3f, Lime); val ms = 300 + (loop * 37 % 160); if (t % 1f in .48f..0.95f) txt("0,${ms / 10} S", m(0f, 2.15f), .15f, Color.White) }
        Mode.CORNERS -> for ((i, p) in listOf(Offset(-.64f, .12f), Offset(.70f, 1.98f), Offset(.64f, .12f), Offset(-.70f, 1.98f)).withIndex()) hit(p.x, p.y, i * .8f + .08f, 3.2f, if (i % 2 == 0) Cyan else Lime, 1.2f, "${i + 1}")
        Mode.SLIDE -> { val s = -cos(t * 2 * PI / 1.6).toFloat(); for (q in intArrayOf(-1, 1)) { val c = m(q * .86f, 0f); drawPath(Path().apply { moveTo(c.x, c.y - k * 2.4f); lineTo(c.x + k, c.y); lineTo(c.x - k, c.y); close() }, if (s * q > 0) Lime else Off) }; dash(m(-.7f, -.08f), m(.7f, -.08f), Off, k * .18f) }
        Mode.SPLIT -> { val dir = if (t < 1f) 1 else -1; arrowAt(m(dir * .80f, 1.05f), k * 1.8f, dir, Lime); drawOval(Off, m(-.2f, .06f), Size(.4f * u, .12f * u), style = Stroke(k * .16f)) }
        Mode.HURDLE -> hurdleAt(m(0f, 0f), .32f * u, .25f * u, Lime)
        Mode.JUMP -> { for (i in 0..8) { val y = m(0f, 1.6f + i * .09f).y; drawLine(Color.White.copy(alpha = if (i % 4 == 0) .9f else .4f), Offset(m(.62f, 0f).x, y), Offset(m(if (i % 4 == 0) .80f else .72f, 0f).x, y), k * .16f) }; val y = 1.62f + .52f * (if (t in .40f..1.0f) sin((t - .40f) / .6f * PI).toFloat() else 0f); arrowAt(m(.92f, y), k * .6f, -1, Lime); if (t in .62f..1.5f) txt("42 CM", m(-.78f, 1.9f), .16f, Lime) }
        Mode.SHADOW -> Unit
        Mode.FOUR -> { val i = if (t < .8f) 0 else if (t < 1.7f) 1 else if (t < 2.6f) 2 else 3; val c = m(-.84f, 1.25f); val b = .23f * u
            for (j in 0..3) rotate(floatArrayOf(-90f, 90f, 0f, 180f)[j], c) { arrowAt(c + Offset(b, 0f), k * .75f, 1, if (i == j) Lime else Off) }; txt(listOf("SALTE", "AGACHE", "DIREITA", "ESQUERDA")[i], m(0f, 2.22f), .16f, Color.White) }
        Mode.LASER -> { val low = t < 1f || t > 2.2f; val y = if (low) .14f else 1.60f; val hot = if (low) t in .4f.. .66f else t in 1.4f..1.75f; val a = m(-.98f, y); val b = m(.98f, y); drawLine(Red.copy(alpha = .35f), a, b, k * if (hot) 1.1f else .5f, StrokeCap.Round); drawLine(if (hot) Color.White else Red, a, b, k * .22f, StrokeCap.Round); for (e in listOf(a, b)) { drawCircle(Color(0xFF2B2F35), k * .8f, e); drawCircle(Red, k * .4f, e) } }
        // ---- mente rápida: a conta e as respostas de verdade, não alvos vazios
        Mode.MATH -> { val (q, ok, e) = SUMS[loop % SUMS.size]; txt(q, m(0f, 2.14f), .26f, Color.White); hit(.88f, 1.36f, 1.5f, 2.8f, Lime, 1.45f, ok); if (t < 1.5f) { targetAt(m(-.88f, 1.36f), k * 1.12f, Cyan, .7f); txt(e.first, m(-.88f, 1.36f), .17f, Dark); targetAt(m(-.62f, .22f), k * 1.12f, Color.White, .7f); txt(e.second, m(-.62f, .22f), .17f, Dark) } }
        Mode.SPELL -> { val w = WORDS[loop % WORDS.size]; val n = if (t < .5f) 0 else if (t < 1.5f) 1 else if (t < 2.5f) 2 else 3; if (!still) words(tm, w, m(0f, 2.14f), letter(.24f) * u / density / fontScale, Color.White, lit = n)
            if (n == 0) hit(-.88f, 1.34f, .5f, 3f, Cyan, .5f, "${w[0]}"); if (n == 1) hit(.16f, .24f, 1.5f, 3f, Color.White, 1f, "${w[1]}"); if (n == 2) hit(.88f, 1.34f, 2.5f, 3f, Lime, 1f, "${w[2]}") }
        Mode.SUMS -> { val (q, ok, e) = SUMS[(loop + 2) % SUMS.size]; txt(q, m(0f, 2.5f), .24f, Color.White); fun ans(p: Offset, s: String, c: Color) { targetAt(p, k * 1.12f, c, 1f); txt(s, p, .17f, Dark) }
            fall(-.42f, 2.06f, 1.2f, 2.4f, 1.15f, .42f) { ans(it, ok, Cyan) }; if (t < 1.2f) { ans(m(.18f, 2.5f - t * .42f), e.first, Color.White); ans(m(.80f, 2.46f - t * .5f), e.second, Lime) } }
        // ---- objetos em movimento
        Mode.CATCH -> { for (q in intArrayOf(1, -1)) fall(q * .62f, 2.12f, if (q > 0) .62f else 1.82f, 2.4f, 1.1f, .6f) { basketball(it, k * 1.2f, run * 90) }; starAt(m(.98f, 2.1f - ((run * .45f + .5f) % 1f) * 2.1f), k * .85f) }
        Mode.SURVIVE -> { for (q in intArrayOf(1, -1)) fall(q * .80f, .42f, if (q > 0) .42f else 1.52f, 2.2f, 1f, 1.7f) { basketball(it, k * 1.2f, run * 120) }; for (i in 0..2) heartAt(m(-.24f + i * .24f, 2.14f), k * .85f, if (i < 2 || loop % 2 == 0) Color(0xFFFF4D6D) else Off); bombAt(m(-.98f, 2f - (run * .38f % 1f) * 1.9f), k * .9f) }
        Mode.COLORS -> { fall(.65f, 1.66f, .52f, 2f, .9f, .6f) { targetAt(it, k * 1.15f, Lime, 1f); txt("D", it, .17f, Dark) }; fall(-.65f, 1.66f, 1.52f, 2f, .9f, .6f) { targetAt(it, k * 1.15f, Cyan, 1f); txt("E", it, .17f, Dark) } }
        Mode.SLICE -> { fun up(x: Float, o: Float): Offset { val q = (run * .6f + o) % 1f; return m(x + q * .19f, .19f + 6.6f * q * (1 - q)) }; val q = t % .75f; val s = if (t < .75f) -1 else 1; if (q < .3f) for (w in 1..3) drawLine(Color.White.copy(alpha = (.55f - q * 1.8f).coerceAtLeast(0f) / w), m(s * .68f, 1.7f), m(-s * .19f, .8f), k * .35f * w, StrokeCap.Round)
            basketball(up(-.95f, .1f), k * 1.1f, run * 120); basketball(up(.68f, .45f), k * 1.05f, -run * 100); bombAt(up(.95f, .75f), k) }
        Mode.DODGE -> { val q = (t % 1.1f) / 1.1f; val dir = if (t < 1.1f) 1 else -1; val c = m(-dir * .24f, 2.4f - q * 2.2f); blockAt(c, k * 1.7f); drawOval(Red.copy(alpha = .5f * q), m(-dir * .24f, .02f) - Offset(.22f * u, .06f * u), Size(.44f * u, .12f * u)) }
        Mode.BOUNCE -> { fun ball(p: Offset) { for (i in 1..3) drawCircle(Ball, k * (1f - .22f * i), p, .16f); basketball(p, k * 1.15f, run * 200) }
            val a = wait(t, .44f, 2.4f); if (a < 1f) { val x = .82f + (if (a > .5f) (1f - a) * .36f - .36f else -a * .36f) * -1; ball(m(x, .66f + a * .9f)) }; val b = wait(t, 1.32f, 2.4f); if (b < .85f) { val v = b / .85f; ball(m(-.60f + .28f * (if (v < .5f) -v * 2 else 2 * v - 2f), 2.04f - .9f * v)) } }
        // ---- corpo inteiro
        Mode.JACKS -> { val z = .5f - .5f * cos(2 * PI * t).toFloat(); val c = m(0f, 1.18f); val r = .86f * u; for (q in intArrayOf(1, -1)) { drawArc(Off, if (q > 0) -82f else 98f, if (q > 0) 160f else 164f, false, c - Offset(r, r), Size(r * 2, r * 2), style = Stroke(k * .16f, cap = StrokeCap.Round)); val a = (78 - 160 * z) * PI / 180; val p = c + Offset((q * r * cos(a)).toFloat(), (r * sin(a)).toFloat()); drawCircle(if (z > .9f) Lime else Cyan, k * .5f, p) } }
        Mode.KNEES -> { val l = t < .35f; txt(if (l) "ESQ" else "DIR", m(if (l) .78f else -.78f, .66f), .14f, Lime) }
        Mode.QUICK -> { val z = (run * 9.5f % 1f); for (q in intArrayOf(1, -1)) for (i in 0..1) drawLine(Color.White.copy(alpha = .5f * (1 - z)), m(q * (.52f + .1f * i), .12f + .1f * i), m(q * (.62f + .1f * i + .1f * z), .15f + .12f * i), k * .18f, StrokeCap.Round) }
        Mode.SQUATJUMP -> { val down = t in .3f.. .64f; val air = t in .74f..1.22f; dash(m(-.7f, .38f), m(.7f, .38f), if (down) Lime else Off, k * .2f); rotate(if (down || t < .3f) 90f else -90f, m(.82f, 1.15f)) { arrowAt(m(.82f, 1.15f), k * 1.5f, 1, if (down || air) Lime else Off) }; txt(if (down) "FUNDO" else if (air) "EXPLODA" else "AGACHE", m(-.02f, 2.42f), .15f, Color.White) }
        Mode.BURPEE -> if (!still) { val s = if (t < .55f) 0 else if (t < 1.3f) 1 else 2; txt(listOf("CHÃO", "PERNAS", "SALTO")[s], m(0f, 2.42f), .15f, if (s == 2) Lime else Color.White) }
        Mode.SHUTTLE -> for (q in intArrayOf(1, -1)) { val on = if (q > 0) t > 1.36f || t < .16f else t in .16f..1.36f; targetAt(m(q * .78f, .08f), k * 1.05f, if (on) (if (q > 0) Lime else Cyan) else Off, if (on) .8f else .2f); if (on) for (i in 0..2) arrowAt(m(q * (.16f + .16f * i), -.09f), k * .45f, q, Color.White.copy(alpha = .25f + .2f * i)) }
        Mode.SKATER -> { val z = (t % .95f) / .95f; val q = if (t < .95f) -1 else 1; if (z in .25f.. .8f) { val p = Path().apply { val a = m(-q * .42f, .12f); val b = m(q * .42f, .12f); moveTo(a.x, a.y); quadraticTo(base.x, base.y - .5f * u, b.x, b.y) }; drawPath(p, Lime.copy(alpha = .7f), style = Stroke(k * .18f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(k * .6f, k * .5f)))) } }
        Mode.REBOUND -> if (t in .66f..1.0f) txt("NO ALTO", m(-.72f, 2.3f), .14f, Lime, 1 - (t - .66f) / .4f)
        // ---- abdominais: o ângulo, a linha e o lado que valem
        Mode.SITUP -> { val up = t in .75f..1.15f; val c = m(.0f, .22f); val r = 1.12f * u; drawArc(if (up) Lime else Off, 188f, 82f, false, c - Offset(r, r), Size(r * 2, r * 2), style = Stroke(k * .2f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(k * .6f, k * .55f)))); drawCircle(if (up) Lime else Off, k * .55f, c + Offset(0f, -r)); txt(if (t < .85f) "SUBA" else "DESÇA DEVAGAR", m(.1f, 1.62f), .15f, Color.White) }
        Mode.BICYCLE -> { val l = t !in .2f.. .95f; for (q in 0..1) { val on = (q == 0) == l; val p = m(.62f + .3f * q, 1.22f); drawCircle(if (on) Lime else Off, k * 1.1f, p); inside(tm, if (q == 0) "D" else "E", p, .15f * u / density / fontScale, if (on) Dark else Color.White) }; val c = m(.62f, .42f); drawArc(Cyan.copy(alpha = .8f), run * 240f, 250f, false, c - Offset(.3f * u, .3f * u), Size(.6f * u, .6f * u), style = Stroke(k * .18f, cap = StrokeCap.Round)) }
        Mode.VUP -> { val up = t in .72f..1.1f; val c = m(.12f, .12f); drawLine(if (up) Lime else Off, c, m(-.66f, 1.12f), k * .18f, StrokeCap.Round); drawLine(if (up) Lime else Off, c, m(.92f, 1.0f), k * .18f, StrokeCap.Round); txt(if (up) "V" else if (t < .7f) "SUBA" else "ESTIQUE", m(.12f, 1.55f), if (up) .26f else .15f, if (up) Lime else Color.White) }
        Mode.CLIMBER -> { val z = (t % .45f) / .45f; for (i in 0..2) drawLine(Color.White.copy(alpha = .5f * (1 - z)), m(-.95f - .1f * z, .2f + i * .14f), m(-.75f - .1f * z, .2f + i * .14f), k * .18f, StrokeCap.Round); arrowAt(m(-.1f, -.1f), k * .7f, 1, Lime.copy(alpha = 1 - z)) }
        Mode.PUSHUP -> { val down = t in .85f..1.15f; txt(if (down) "SUBA" else if (t in .22f..0.9f) "DESÇA" else "BRAÇOS RETOS", m(0f, 2.2f), .16f, if (down) Lime else Color.White) }
        Mode.PLANK -> { val a = m(.40f, .70f); val b = m(-.86f, .20f); drawLine(Lime.copy(alpha = .25f), a, b, k * .9f, StrokeCap.Round); drawLine(Lime, a, b, k * .2f, StrokeCap.Round); for (p in listOf(a, b)) drawCircle(Lime, k * .42f, p); txt("CORPO RETO", m(-.1f, 1.45f), .15f, Lime) }
        // ---- lógica com bola: o boneco dribla e a cena mostra a pergunta e a resposta certa
        Mode.PARITY -> { val first = t < .8f || t >= 2.1f; val n = PARITY[(loop * 2 + if (first) 0 else 1) % PARITY.size]; val odd = n % 2 == 1; txt("$n", m(0f, 2.2f), .3f, Color.White)
            val y = if (first) 1.68f else .60f; hit(if (first) .69f else .80f, y, if (first) .5f else 1.92f, 2.8f, Lime, if (first) .95f else 1.1f, if (odd) "ÍMPAR" else "PAR"); targetAt(m(-.78f, y), k * 1.12f, Cyan, .35f); txt(if (odd) "PAR" else "ÍMPAR", m(-.78f, y), .11f, Dark) }
        Mode.COUNT -> { val beats = (run * 2.86f).toInt() % 4; val on = beats == 3; txt(if (on) "TOQUE" else "DRIBLE ${3 - beats}", m(0f, 2.24f), .2f, if (on) Lime else Color.White)
            for (i in 0..2) drawCircle(if (i < beats) Ball else Off, k * .42f, m(-.2f + .2f * i, 1.95f)); targetAt(m(.78f, 1.3f), k * 1.12f, if (on) Lime else Amber, if (on) 1f else .5f) }
        Mode.SEQUENCE -> { val (q, ok, e) = SEQS[loop % SEQS.size]; txt(q, m(0f, 2.14f), .22f, Color.White); hit(.88f, 1.36f, 1.5f, 2.8f, Lime, 1.45f, ok); if (t < 1.5f) { targetAt(m(-.88f, 1.36f), k * 1.12f, Cyan, .7f); txt(e.first, m(-.88f, 1.36f), .17f, Dark); targetAt(m(-.62f, .22f), k * 1.12f, Color.White, .7f); txt(e.second, m(-.62f, .22f), .17f, Dark) } }
        Mode.STROOP -> { val first = t < .7f || t >= 2.0f; val (word, ink) = if (first) "AZUL" to Lime else "VERMELHO" to Cyan; txt(word, m(0f, 2.2f), .24f, ink)
            hit(if (first) .55f else -.55f, 1.36f, if (first) .32f else 1.72f, 2.8f, ink, if (first) .9f else 1f); targetAt(m(if (first) -.55f else .55f, 1.36f), k * 1.12f, if (first) Cyan else Red, .35f) }
        Mode.MEMORY -> { val spots = listOf(Offset(.69f, 1.68f), Offset(.80f, .60f), Offset(-.69f, 1.68f), Offset(-.80f, .60f)); val look = loop % 2 == 0
            if (look) { val i = (t / .7f).toInt(); for ((j, p) in spots.withIndex()) targetAt(m(p.x, p.y), k * 1.12f, if (j == i && i < 2 && t % .7f < .5f) Amber else Off, if (j == i && i < 2) 1f else .3f); txt("OLHE", m(0f, 2.24f), .2f, Color.White) }
            else { for (p in spots.drop(2)) targetAt(m(p.x, p.y), k * 1.12f, Off, .3f); hit(.69f, 1.68f, .5f, 2.8f, Cyan, 1.2f, "1"); hit(.80f, .60f, 1.92f, 2.8f, Cyan, 1.2f, "2"); txt("SUA VEZ", m(0f, 2.24f), .2f, Lime) } }
        Mode.MIX, Mode.CIRCUIT, Mode.CORE, Mode.BRAIN, Mode.STARTER, Mode.BASIC -> Unit // mostram a cena do exercício da vez
    }
}
private val SUMS = listOf(Triple("7 + 5", "12", "11" to "14"), Triple("9 − 3", "6", "5" to "8"), Triple("4 × 3", "12", "7" to "15"), Triple("8 + 6", "14", "12" to "16"))
private val WORDS = listOf("ARO", "MÃO", "DEZ", "PÉS")
private val PARITY = listOf(7, 12, 15, 8, 21, 4)
private val SEQS = listOf(Triple("3, 6, 9, ?", "12", "11" to "15"), Triple("2, 4, 8, ?", "16", "10" to "12"), Triple("20, 16, 12, ?", "8", "10" to "6"), Triple("1, 2, 3, 5, ?", "8", "6" to "7"))

/** Cronômetro de verdade: ponteiro que varre o tempo do treino, marcas e o número que resta. Os cinco segundos finais ficam vermelhos. */
fun DrawScope.stopwatch(c: Offset, r: Float, total: Int, gone: Float, tm: TextMeasurer) {
    val left = (total - gone).coerceAtLeast(0f); val hot = left <= 5f; val k = if (hot) Red else Lime; val shown = kotlin.math.ceil(left).toInt()
    drawRoundRect(Color(0xFFB9BEC6), c + Offset(-r * .17f, -r * 1.42f), Size(r * .34f, r * .26f), CornerRadius(r * .07f)); drawRect(Color(0xFF878D96), c + Offset(-r * .09f, -r * 1.2f), Size(r * .18f, r * .2f))
    rotate(42f, c) { drawRoundRect(Color(0xFF878D96), c + Offset(-r * .1f, -r * 1.24f), Size(r * .2f, r * .22f), CornerRadius(r * .05f)) }
    drawCircle(Brush.linearGradient(listOf(Color(0xFFE6E9ED), Color(0xFF747A83)), c - Offset(r, r), c + Offset(r, r)), r * 1.06f, c); drawCircle(Color(0xFF121417), r * .93f, c)
    val n = 12; for (i in 0 until n) { val a = 2 * PI * i / n; val d = Offset(sin(a).toFloat(), -cos(a).toFloat()); drawLine(Color.White.copy(alpha = if (i % 3 == 0) .9f else .4f), c + d * (r * .72f), c + d * (r * .84f), r * if (i % 3 == 0) .05f else .03f) }
    val sweep = 360f * left / total; drawArc(k, -90f, sweep, false, c - Offset(r * .58f, r * .58f), Size(r * 1.16f, r * 1.16f), style = Stroke(r * .11f, cap = StrokeCap.Round))
    rotate(sweep, c) { drawLine(Color.White, c + Offset(0f, -r * .40f), c + Offset(0f, -r * .84f), r * .06f, StrokeCap.Round) }
    inside(tm, if (total >= 60 && shown >= 60) "%d:%02d".format(shown / 60, shown % 60) else "$shown", c, r * (if (shown >= 60) .46f else .62f) / density / fontScale, if (hot) Red else Color.White)
}

/** Arremesso: aro à direita e a bola voando até ele. [from] = ponto de saída na tela; [k] de 0 a 1 = voo. */
private fun DrawScope.flight(foot: Float, from: Offset?, k: Float, turn: Float, miss: Boolean = false, c: Offset = rim(foot), w: Float = size.minDimension * .17f, dir: Int = 1) {
    val a = from ?: return; if (k <= 0f) return; val e = if (miss) c + Offset(-w * .5f * dir, -w * .1f) else c
    val peak = Offset((a.x + e.x) / 2, minOf(a.y, e.y) - size.height * .2f)
    fun at(q: Float) = Offset((1 - q) * (1 - q) * a.x + 2 * q * (1 - q) * peak.x + q * q * e.x, (1 - q) * (1 - q) * a.y + 2 * q * (1 - q) * peak.y + q * q * e.y)
    val go = k.coerceAtMost(1f); val n = 14
    for (i in 0 until n) { val q = go * i / n; drawCircle(Ball.copy(alpha = .12f + .35f * i / n), w * .07f, at(q)) }
    if (k < 1.5f) basketball(if (k < 1f) at(go) else if (miss) e + Offset((k - 1f) * w * -1.6f * dir, ((k - 1f) * 3f - .5f) * (k - 1f) * w * 1.4f) else c + Offset(0f, (k - 1f) * 1.6f * w), w * .27f, turn)
}
private fun DrawScope.rim(foot: Float) = Offset(size.width * .74f, size.height * .4f * foot / .9f)

/** O que é só de cada treino de arremesso. [done] = arremessos que já caíram; [m] converte metros a partir dos pés do boneco. */
private fun DrawScope.shootProps(d: Drill, done: Int, hold: Boolean, u: Float, feet: Offset, foot: Float, tm: TextMeasurer, behind: Boolean) {
    fun m(x: Float, y: Float) = feet + Offset(x * u, -y * u)
    fun txt(s: String, at: Offset, big: Float, c: Color) = words(tm, s, at, letter(big) * u / density / fontScale, c)
    val hoop = rim(foot); val under = Offset(hoop.x, hoop.y + size.minDimension * .25f)
    fun spots(n: Int) { val w = size.minDimension * .26f; val h = w / 1.25f; val o = Offset(hoop.x - w / 2, under.y); drawRoundRect(Glass, o, Size(w, h), CornerRadius(w * .06f)); drawArc(Color.White.copy(alpha = .5f), 0f, 180f, false, o + Offset(w * .08f, -h * .72f), Size(w * .84f, h * 1.5f), style = Stroke(w * .014f)); drawRect(Color.White.copy(alpha = .5f), o + Offset(w * .36f, 0f), Size(w * .28f, h * .42f), style = Stroke(w * .014f))
        d.route.forEachIndexed { i, p -> val on = i == n % d.route.size; drawCircle(if (on) Ball else if (i < n % d.route.size) Lime else Off, w * if (on) .06f else .04f, o + Offset(w * p.x.coerceIn(.07f, .93f), h * p.y.coerceIn(.08f, .92f))) } }
    if (behind) { if (d.contest) { // o carrinho, com a bola de ouro na ponta
            val left = 5 - done % 5 - if (hold) 1 else 0; val y = .66f; val x0 = .44f; val st = .215f; for (q in listOf(x0 - .06f, x0 + st * 4 + .06f)) { drawLine(Color(0xFF8C939C), m(q, .04f), m(q, y - .08f), u * .03f); drawCircle(Color(0xFF5C626B), u * .035f, m(q, .035f)) }
            drawLine(Color(0xFFB9BEC6), m(x0 - .1f, y - .1f), m(x0 + st * 4 + .1f, y - .1f), u * .035f, StrokeCap.Round); drawLine(Color(0xFF6B717A), m(x0 - .06f, .26f), m(x0 + st * 4 + .06f, .26f), u * .025f)
            for (i in 0..4) if (4 - i < left) { val p = m(x0 + st * i, y + .02f); basketball(p, u * .1f, i * 40f); if (i == 4) drawCircle(Gold.copy(alpha = .62f), u * .1f, p) } }
        if (d.id == "lance_livre") { drawLine(Color.White.copy(alpha = .8f), m(-.5f, -.06f), m(.75f, -.06f), u * .035f, StrokeCap.Round) } ; return }
    when (d.id) {
        "tres_pontos" -> { if (done % 5 == 4) txt("VALE 2", under + Offset(0f, u * .14f), .17f, Gold) }
        "volta", "meia" -> spots(done)
        "lance_livre" -> for (i in 0..9) drawCircle(if (i < done % 10) Lime else Off, u * .034f, under + Offset((i % 5 - 2) * u * .1f, (i / 5) * u * .1f + u * .05f))
        "minuto" -> txt("${done % 14}", under + Offset(0f, u * .14f), .30f, Lime)
        "vinte" -> { txt("${done % 20}/20", under + Offset(0f, u * .12f), .22f, Lime) }
        "sem_errar" -> { val n = done % 9 + 1; txt(if (n == 1) "1 SEGUIDA" else "$n SEGUIDAS", under + Offset(0f, u * .12f), .16f, if (n >= 3) Ball else Color.White) }
        "duelo" -> { val done = done % 21; txt("${(done + 1) / 2}", under + Offset(-u * .21f, u * .12f), .28f, Lime); txt("${done / 2}", under + Offset(u * .21f, u * .12f), .28f, Cyan) }
    }
}

/** O adversário do boneco: uniforme, pele e cabelo bem diferentes dos dele. O 8 se lê igual espelhado. */
private fun other(l: Look): Look { fun far(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))
    fun pick(list: IntArray, mine: Int) = list.maxBy { far(it, mine) }
    val shirt = listOf(0xF0F0EC, 0xC8202E, 0x1F4FD1).maxBy { far(it, l.shirt) }
    return Look(pick(Look.SKINS, l.skin), pick(Look.HAIRS, l.hair), shirt, listOf(0x1F4FD1, 0xF2B518, 0xF0F0EC).maxBy { far(it, shirt) + far(it, l.trim) / 2 }, pick(Look.SHOES, l.shoe), 8) }

/** OnFire: dois bonecos de uniformes diferentes arremessam ao mesmo tempo, um de cada lado da cesta, e cada um tem o seu placar. */
@Composable private fun TwoScene(modifier: Modifier, run: Boolean, scale: Float, foot: Float, full: Boolean) {
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val t = rememberClock(run); val clip = "arremesso"; val m = remember { Athlete.meta(ctx, clip) }
    val rel = m.release ?: 20; val cycle = maxOf(m.n, rel + 26); val lag = 5; val looks = Athlete.look.let { listOf(it, other(it)) }
    val frame = (t.value * m.fps).toInt()
    /** Quadro e volta de cada um: o da direita solta a bola um instante depois, e as duas ficam juntas no ar. */
    fun at(i: Int): Pair<Int, Int> = if (!run) rel + (if (i == 0) 9 else 6) to 1 else (frame - i * lag + cycle * 100).let { it % cycle to it / cycle - 100 }
    var px by remember { mutableIntStateOf(0) }; val img = remember { mutableStateListOf<ImageBitmap?>(null, null) }
    for (i in 0..1) { val cur by rememberUpdatedState(at(i).first.coerceAtMost(m.n - 1)); LaunchedEffect(px, looks[i]) { if (px > 0) snapshotFlow { cur }.conflate().collect { q -> withContext(Dispatchers.IO) { Athlete.frame(ctx, clip, q, px, looks[i]) }?.let { img[i] = it } } } }
    fun made(i: Int, loop: Int) = if (i == 0) loop % 4 != 2 else loop % 3 != 1
    val court = LocalCourt.current
    Canvas(modifier) { val fy = size.height * foot; backdrop(foot, court); val u = size.height * .60f * scale / 1.9f; val hh = u * m.ortho; val ww = hh * .8f; val top = fy - hh * m.floor
        val want = hh.toInt().coerceIn(120, 900); if (want != px && (px == 0 || abs(want - px) > 60)) px = want
        val rw = minOf(size.width * .15f, size.height * .13f); val hoop = Offset(size.width / 2, size.height * .40f * foot / .9f); hoopArt(hoop, rw)
        for (i in 0..1) { val x = size.width * if (i == 0) .17f else .83f; val left = x - ww / 2; img[i]?.let { b -> val draw = { drawImage(b, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.High) }
            if (i == 0) draw() else scale(-1f, 1f, Offset(x, 0f)) { draw() } } }
        for (i in 0..1) { val (f, loop) = at(i); val x = size.width * if (i == 0) .17f else .83f; val d = if (i == 0) 1 else -1; val k = if (f > rel) (f - rel) / 14f else 0f; val from = Offset(x + d * (m.x - .5f) * ww, top + m.y * hh)
            flight(foot, from, k, t.value * -160 * d, !made(i, loop), hoop, rw, d)
            // Placar de cada um, que recomeça a cada seis voltas.
            val first = loop - Math.floorMod(loop, 6); var n = 0; for (l in first until loop + if (k >= 1f) 1 else 0) if (made(i, l)) n++; if (!run) n = if (i == 0) 5 else 4
            val c = Offset(size.width / 2 + (if (i == 0) -1 else 1) * u * .34f, hoop.y + rw * 1.9f); words(tm, "$n", c, letter(.34f) * u / density / fontScale, if (i == 0) Lime else Cyan)
            if (run && k in 1f..1.6f && made(i, loop)) drawCircle(if (i == 0) Lime else Cyan, u * .2f * k, c, 1.6f - k, Stroke(u * .03f)) }
    }
}

/** 1 contra 1: um arremessa, o outro marca, ora longe, ora colado. O placar e o aviso dizem o que a câmera mede. */
@Composable private fun VersusScene(modifier: Modifier, run: Boolean, scale: Float, foot: Float) {
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val t = rememberClock(run); val clips = listOf("arremesso", "defensiva"); val m = remember { clips.map { Athlete.meta(ctx, it) } }
    val rel = m[0].release ?: 20; val cycle = maxOf(m[0].n, rel + 26); val looks = Athlete.look.let { listOf(it, other(it)) }; val frame = (t.value * m[0].fps).toInt()
    val f = if (run) frame % cycle else rel + 8; val loop = if (run) frame / cycle else 1
    var px by remember { mutableIntStateOf(0) }; val img = remember { mutableStateListOf<ImageBitmap?>(null, null) }
    for (i in 0..1) { val cur by rememberUpdatedState(if (i == 0) f.coerceAtMost(m[0].n - 1) else if (run) (t.value * m[1].fps).toInt() % m[1].n else m[1].still); LaunchedEffect(px, looks[i]) { if (px > 0) snapshotFlow { cur }.conflate().collect { q -> withContext(Dispatchers.IO) { Athlete.frame(ctx, clips[i], q, px, looks[i]) }?.let { img[i] = it } } } }
    /** Nas voltas pares o marcador larga; nas ímpares, chega junto. */ fun tight(l: Int) = l % 2 == 1
    fun made(l: Int) = l % 4 != 1
    val court = LocalCourt.current
    Canvas(modifier) { val fy = size.height * foot; backdrop(foot, court); val u = size.height * .62f * scale / 1.9f; val rw = minOf(size.width * .11f, size.height * .13f)
        // Num desenho estreito, a tabela inteira cabe antes da borda.
        val hoop = Offset(minOf(size.width * .84f, size.width - rw * 2f), size.height * .40f * foot / .9f); hoopArt(hoop, rw)
        val want = (u * m[0].ortho).toInt().coerceIn(120, 900); if (want != px && (px == 0 || abs(want - px) > 60)) px = want
        // Chega ou larga durante a primeira parte da volta, antes de a bola sair.
        val z = if (run) (f / (rel * .7f)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) } else 1f; fun spot(l: Int) = if (tight(l)) .40f else .60f
        val dx = if (run) spot(loop + 1) + (spot(loop) - spot(loop + 1)) * z else spot(loop)
        val at = listOf(.17f, dx); for (i in 1 downTo 0) { val hh = u * m[i].ortho; val ww = hh * .8f; val x = size.width * at[i]; val top = fy - hh * m[i].floor; img[i]?.let { b -> val draw = { drawImage(b, dstOffset = IntOffset((x - ww / 2).toInt(), top.toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.High) }
            if (i == 0) draw() else scale(-1f, 1f, Offset(x, 0f)) { draw() } }
            // A mesma marca que segue cada um durante o jogo.
            val c = if (i == 0) Lime else Cyan; val h = Offset(x, fy - 2.18f * u); val q = .075f * u; drawPath(Path().apply { moveTo(h.x - q, h.y - q * 1.1f); lineTo(h.x + q, h.y - q * 1.1f); lineTo(h.x, h.y); close() }, c) }
        val k = if (f > rel) (f - rel) / 14f else 0f; val hh = u * m[0].ortho; val ww = hh * .8f; val from = Offset(size.width * .17f + (m[0].x - .5f) * ww, fy - hh * m[0].floor + m[0].y * hh); flight(foot, from, k, t.value * -160, !made(loop), hoop, rw, 1)
        // Livre ou marcado: a linha entre os dois mede a distância.
        val gy = fy + .06f * u; val a = Offset(size.width * .17f, gy); val b = Offset(size.width * dx, gy); val hot = tight(loop); if (z > .9f) { val c = if (hot) Red else Lime; drawLine(c, a, b, u * .03f, StrokeCap.Round); for (e in listOf(a, b)) drawCircle(c, u * .045f, e)
            words(tm, if (hot) "MARCADO" else "LIVRE", Offset((a.x + b.x) / 2, gy - .16f * u), letter(.15f) * u / density / fontScale, Color.White) }
        val first = loop - loop % 6; var n = 0; for (l in first until loop + if (k >= 1f) 1 else 0) if (made(l)) n++; if (!run) n = 7
        words(tm, "$n", Offset(hoop.x - u * .2f, hoop.y + rw * 2.1f), letter(.34f) * u / density / fontScale, Lime); words(tm, "5", Offset(hoop.x + u * .2f, hoop.y + rw * 2.1f), letter(.34f) * u / density / fontScale, Cyan)
        if (run && k in 1f..1.8f && made(loop)) drawRect(Lime, style = Stroke(u * .07f), alpha = (1.8f - k).coerceIn(0f, 1f)) }
}

/** Duelo com a tela dividida: um jogador em cada metade, cada um com os seus alvos e o seu placar. O da direita é um pouco mais lento. */
@Composable private fun SplitScene(mode: Mode, modifier: Modifier, run: Boolean, scale: Float, foot: Float) {
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val t = rememberClock(run); val demo = mode.demo(); val m = remember(mode) { Athlete.meta(ctx, demo.clip) }; val looks = Athlete.look.let { listOf(it, other(it)) }
    val lap = m.n / m.fps.toFloat()
    /** Instante do movimento e volta de cada um. */
    fun at(i: Int): Pair<Float, Int> = if (!run) (m.still / m.fps.toFloat() + i * lap / demo.per) % lap to 0 else (t.value * (if (i == 0) 1f else .86f) + i * .4f).let { it % lap to (it / lap).toInt() }
    var px by remember { mutableIntStateOf(0) }; val img = remember { mutableStateListOf<ImageBitmap?>(null, null) }
    for (i in 0..1) { val cur by rememberUpdatedState((at(i).first * m.fps).toInt().coerceIn(0, m.n - 1)); LaunchedEffect(px, looks[i], mode) { if (px > 0) snapshotFlow { cur }.conflate().collect { q -> withContext(Dispatchers.IO) { Athlete.frame(ctx, demo.clip, q, px, looks[i]) }?.let { img[i] = it } } } }
    val court = LocalCourt.current
    Canvas(modifier) { val fy = size.height * foot; backdrop(foot, court)
        // Os alvos vão até 1 m para cada lado: o boneco diminui até tudo caber na metade dele.
        val k = minOf(scale, size.width / 4.3f * 1.9f / (size.height * .72f)); val u = size.height * .72f * k / 1.9f; val hh = u * m.ortho; val ww = hh * .8f; val top = fy - hh * m.floor
        val want = hh.toInt().coerceIn(120, 900); if (want != px && (px == 0 || abs(want - px) > 60)) px = want
        for (i in 0..1) { val cx = if (i == 0) .26f else .76f; val (s, loop) = at(i); val clock = if (run) t.value else 0f
            clipRect(if (i == 0) 0f else size.width / 2, 0f, if (i == 0) size.width / 2 else size.width, size.height) {
                scene(mode, s, cx, k, foot, clock, loop, tm, true)
                img[i]?.let { drawImage(it, dstOffset = IntOffset((size.width * cx - ww / 2).toInt(), top.toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.High) }
                scene(mode, s, cx, k, foot, clock, loop, tm, false, !run) }
            val n = if (!run) 5 - i else loop % 6 * demo.per + (s / lap * demo.per + .5f).toInt()
            words(tm, "$n", Offset(size.width * (if (i == 0) .25f else .75f), size.height * foot - u * 2.5f), letter(.34f) * u / density / fontScale, if (i == 0) Lime else Cyan) }
        drawLine(Color.White.copy(alpha = .75f), Offset(size.width / 2, size.height * .06f), Offset(size.width / 2, size.height), 2.dp.toPx()) }
}

/**
 * Cena de um treino: o boneco em blocos (quadros renderizados em assets/atleta) e o que é próprio do exercício.
 * [full] = na apresentação: põe também o cronômetro, nos que têm tempo, e o contador.
 */
/** Até onde vai, em metros do chão, o que a cena desenha em volta do boneco. Exercício novo fica com a altura de um boneco em pé. */
private fun Mode.top() = when (this) { Mode.REBOUND -> 2.6f; Mode.JUMP -> 2.36f; Mode.SURVIVE, Mode.CATCH, Mode.RAIN -> 2.24f; Mode.CORNERS, Mode.CROSS -> 2.12f
    Mode.PUSHUP, Mode.PLANK, Mode.CLIMBER, Mode.VUP -> 1.25f; Mode.SITUP, Mode.BICYCLE, Mode.BURPEE -> 1.4f; else -> 1.8f }
/** A escala em que [high] metros de altura e [half] metros para cada lado cabem na cena, com o boneco em [ax] da largura e [free] pontos livres em cima. */
internal fun DrawScope.fitted(high: Float, half: Float, foot: Float, free: Float, ax: Float = .5f) = minOf((size.height * foot - free) / high, size.width * ax * .97f / half).coerceAtLeast(1f) * 1.9f / (size.height * .72f)
@Composable fun Scene(d: Drill, modifier: Modifier = Modifier, run: Boolean = false, cx: Float = .5f, scale: Float = 1f, foot: Float = .9f, full: Boolean = false, /** Miniatura sobre a câmera: metade dos quadros e em tamanho menor, para não pesar. */ small: Boolean = false,
    /** Enquadrar: o boneco e o que há em volta ocupam toda a altura, sem cortar, deixando [fit] livre em cima. Ignora [scale]. */ fit: androidx.compose.ui.unit.Dp? = null) {
    if (d.versus) { VersusScene(modifier, run, if (fit != null) 1f else scale, foot); return }
    if (d.both) { TwoScene(modifier, run, if (fit != null) 1f else scale, foot, full); return }
    if (d.duel && d.mode != null) { SplitScene(d.mode, modifier, run, if (fit != null) .9f else scale, foot); return }
    if (d.warm != null) { WarmDemo(d, modifier, run, scale, foot, fit); return }
    val ctx = LocalContext.current; val tm = rememberTextMeasurer(); val t = rememberClock(run); val tour = if (run) d.mode?.tour() else null; val at = (t.value / STOP).toInt(); val now = tour?.let { it[at % it.size] } ?: d.mode
    val demo = if (tour != null) now!!.demo() else d.demo(); val clip = demo.clip; val m = remember(clip) { Athlete.meta(ctx, clip) }
    val shot = d.mode == null; val ax = if (shot) .28f else cx
    // O movimento se repete sem parar; só o arremesso espera a bola cair. Parado, mostra um quadro que diz o que se faz.
    val fly = 22; val cycle = if (shot) maxOf(m.n, (m.release ?: 0) + fly + 2) else m.n; val frame = (t.value * m.fps).toInt().let { if (small) it / 2 * 2 else it }
    val fi = if (run) frame % cycle else if (shot && m.release != null) m.release + 2 else m.still; val loop = if (run) frame / cycle else 0
    var px by remember { mutableIntStateOf(0) }; var img by remember(clip) { mutableStateOf<ImageBitmap?>(null) }; val idx = fi.coerceAtMost(m.n - 1)
    // Um quadro por vez e sempre até o fim: num celular lento o boneco pula quadros, mas não some.
    val cur by rememberUpdatedState(idx)
    val look = Athlete.look; val suit = Athlete.coach
    LaunchedEffect(clip, px, look, suit) { if (px > 0) snapshotFlow { cur }.conflate().collect { i -> withContext(Dispatchers.IO) { Athlete.frame(ctx, clip, i, px, look, suit) }?.let { img = it } } }
    val court = LocalCourt.current
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = if (fit == null) scale else if (shot) fitted((if (run) m.high else m.high0) + .3f /* a bola, que já saiu da mão */, .5f, foot, fit.toPx(), ax)
                else fitted(maxOf(if (run) maxOf(m.high, 2.35f) else m.high0, now!!.top()), maxOf(1.02f, m.wide0 / 2), foot, fit.toPx())
            val fy = size.height * foot; backdrop(foot, court); val u = size.height * .72f * scale / 1.9f
            // Escala comum a todos os movimentos: o atleta (1,9 m) ocupa 72% da altura vezes [scale].
            val hh = u * m.ortho; val ww = hh * .8f; val top = fy - hh * m.floor; val left = size.width * ax - ww / 2; val feet = Offset(size.width * ax, fy)
            val want = if (small) 120 else hh.toInt().coerceIn(120, 900); if (want != px && (px == 0 || abs(want - px) > 60)) px = want
            val rel = m.release; val k = if (rel != null && fi > rel) (fi - rel) / 14f else if (!run) .55f else 0f; val done = loop + if (k >= 1f) 1 else 0; val s = if (run) (t.value % (m.n / m.fps.toFloat())) else m.still / m.fps.toFloat()
            if (shot) { hoopArt(rim(foot), size.minDimension * .17f); shootProps(d, done, rel != null && fi in (rel / 3)..(rel + 14), u, feet, foot, tm, true) } else scene(now!!, s, cx, scale, foot, t.value, loop, tm, true)
            img?.let { drawImage(it, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.High) }
            if (shot) { flight(foot, rel?.let { Offset(left + m.x * ww, top + m.y * hh) }, k, t.value * -160); shootProps(d, done, false, u, feet, foot, tm, false) }
            else scene(now!!, s, cx, scale, foot, t.value, loop, tm, false, !run)
            // Nos treinos que juntam vários: qual é a vez e quantos faltam.
            if (tour != null) { val i = at % tour.size; val w = 14.dp.toPx(); for (j in tour.indices) drawRoundRect(if (j == i) Ball else Color.White.copy(alpha = .35f), Offset(size.width / 2 + (j - tour.size / 2f) * w, if (full) 54.dp.toPx() else 10.dp.toPx()), Size(w * .7f, 4.dp.toPx()), CornerRadius(9f))
                if (full) words(tm, MoveGame.NAMES[now].orEmpty().uppercase(), Offset(size.width / 2, 38.dp.toPx()), 18f, Color.White) }
        }
        if (full && run) Column((if (shot && d.seconds != null) Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 8.dp, start = 66.dp) else Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 20.dp, end = 16.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
            d.seconds?.let { n -> Canvas(if (shot) Modifier.size(62.dp, 70.dp) else Modifier.size(76.dp, 84.dp)) { stopwatch(Offset(size.width / 2, size.height - size.width * .44f), size.width * .40f, n, t.value % (n + 1f), tm) } }
        }
        // A contagem fica embaixo, do lado oposto ao das estrelas: perto do cronômetro ela cobria os alvos.
        if (full && run && tour == null && (!shot || d.id == "livre")) { /* Zera junto com o relógio. */ val per = ((d.seconds?.let { t.value % (it + 1f) } ?: t.value) * m.fps / cycle * demo.per).toInt(); if (per > 1) Tag("$per ${demo.unit}", Modifier.align(Alignment.BottomStart).then(if (wide()) Modifier.navigationBarsPadding().padding(start = 18.dp, bottom = 10.dp) else Modifier.padding(start = 20.dp, bottom = 20.dp))) }
    }
}
