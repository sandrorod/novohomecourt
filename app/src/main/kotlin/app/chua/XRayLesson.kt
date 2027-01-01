package app.chua

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Aims
import app.chua.core.Check
import app.chua.core.FormReader
import app.chua.core.Phase
import app.chua.core.Pt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// A análise contada em cenas: uma parte do corpo por vez, a foto chega perto dela e o ideal aparece tracejado ao lado do que a pessoa fez.

/** Um arremesso na análise. */
class Take(val name: String, /** Nulo: só o movimento, sem cesta na imagem. */ val made: Boolean?, val x: XShot)

/** Cada cena olha uma coisa só. [ids]: as medidas que ela pode mostrar, a primeira que existir. */
private enum class Scene(val tab: String, val title: String, val ids: List<String>) {
    FEET("Pés", "Olhe os pés", listOf("pes_direcao", "base")), KNEE("Joelho", "Quanto o joelho dobra", listOf("joelho")), LOAD("Bola", "Braço antes de subir", listOf("cotovelo_base")),
    TRUNK("Tronco", "Repare no tronco", listOf("inclinacao")), JUMP("Salto", "Altura do salto", listOf("impulso")), ARM("Braço", "Braço na soltura", listOf("cotovelo")), HAND("Mão", "Mão depois da soltura", listOf("segura")), END("Final", "O arremesso inteiro", emptyList()) }

/** O nome curto de cada medida: cabe em uma linha até com dois arremessos lado a lado. */
internal fun brief(c: Check) = when (c.id) { "pes_direcao" -> "Diferença entre os pés"; "base" -> "Abertura dos pés"; "joelho" -> "Dobra do joelho"; "cotovelo_base" -> "Cotovelo dobrado"; "cotovelo" -> "Cotovelo na soltura"; "inclinacao" -> "Inclinação do tronco"; "segura" -> "Braço no alto"; "impulso" -> "Altura do salto"; else -> c.name }
/** Como os pés ficaram: um torto em relação ao outro conta mais do que os dois virados juntos. */
private fun way(x: XShot): Aims.Way? { val c = x["pes_direcao"]; if (c != null && c.gap != 0f) return Aims.Way.APART; val a = x.aims ?: return null; return if (a.way != Aims.Way.APART) a.way else if (abs(a.mean) <= Aims.STRAIGHT) Aims.Way.STRAIGHT else Aims.Way.SAME }
private fun side(v: Float) = if (v < 0) "esquerda" else "direita"
/** Para onde um pé aponta, para quem arremessa. */
private fun toward(v: Float) = if (abs(v) <= Aims.STRAIGHT) "Reto" else "${Aims.round(v)}° ${side(v)}"

/** O veredito em uma ou duas palavras, para ler de longe. */
private fun verdict(c: Check, x: XShot): String { if (c.id == "impulso") return c.text
    if (c.id == "pes_direcao" || c.id == "base" && c.gap == 0f) when (way(x)) { Aims.Way.STRAIGHT -> return if (x.aims!!.let { maxOf(abs(it.left), abs(it.right)) } > Aims.STRAIGHT + 2.5f) "Quase retos" else "Retos"; Aims.Way.SAME -> return "À ${side(x.aims!!.mean)}"; Aims.Way.FAR -> return "Muito virados"; Aims.Way.APART -> return if (c.gap != 0f && c.points >= .8f) "Quase alinhados" else "Desalinhados"; else -> {} }
    if (c.gap != 0f && c.points >= .8f) return "Quase lá"
    // Dentro da faixa, mas com cada pé para um lado: "alinhados" desmentiria as setas.
    if (c.id == "pes_direcao" && c.gap == 0f && c.value > 12f) return "Abertos na medida"
    val i = if (c.gap == 0f) 0 else if (c.gap < 0) 1 else 2; return when (c.id) {
    "pes_direcao" -> listOf("Paralelos", "Paralelos", "Desalinhados"); "base" -> listOf("Boa abertura", "Muito juntos", "Muito abertos"); "joelho" -> listOf("Dobrou bem", "Agachou demais", "Dobrou pouco")
    "inclinacao" -> listOf("Reto", "Reto", "Inclinado"); "cotovelo_base" -> listOf("Dobrou bem", "Muito fechado", "Muito aberto"); "cotovelo" -> listOf("Esticado", "Faltou esticar", "Esticado"); "segura" -> listOf("Mão no alto", "Baixou cedo", "Mão no alto"); else -> listOf("Bom", "Faltou", "Passou") }[i] }
/** Como ler o desenho, quando ele não se explica sozinho; e, embaixo, por que aquilo importa, quando já está certo. */
private fun hint(c: Check, x: XShot) = if (c.id == "joelho" && x.photos[Phase.SET]?.let { FormReader.facing(it.p) } == true) "A linha pontilhada é o quadril com a pessoa em pé. A faixa verde é até onde ele deve descer." else null
private fun praise(c: Check) = when (c.id) { "pes_direcao" -> if (c.value > 12f) "Os pés abrem um pouco para fora, dentro do normal. O corpo sobe equilibrado." else "Os pés estão paralelos. O corpo sobe equilibrado."; "base" -> "Pés na largura dos ombros: base firme para subir."; "joelho" -> "A força vem das pernas e o braço só guia a bola."
    "inclinacao" -> "O corpo subiu reto, sem tombar para nenhum lado."; "cotovelo" -> "O braço terminou esticado e a bola ganhou altura."; "segura" -> "Você manteve a mão no alto até a bola chegar perto do aro."; else -> "Continue assim." }

/** O quadro que a cena mostra e o arquivo da foto. */
private class Still(val f: XFrame, val file: File)
private fun still(c: android.content.Context, x: XShot, s: Scene): Still? { fun of(p: Phase) = x.photos[p]?.let { Still(it, XRays.photo(c, x.id, p)) }
    return when (s) { Scene.KNEE, Scene.LOAD -> of(Phase.SET); Scene.TRUNK, Scene.ARM, Scene.END -> of(Phase.RELEASE); Scene.HAND -> of(Phase.FINISH)
        Scene.JUMP -> { val at = x.peak ?: 40; val k = x.frames.indices.filter { x.frames[it].p.size >= 10 && abs(x.frames[it].t - at) < 90 && XRays.move(c, x.id, it).exists() }.minByOrNull { abs(x.frames[it].t - at) }; if (k != null) Still(x.frames[k], XRays.move(c, x.id, k)) else of(Phase.RELEASE) }
        Scene.FEET -> { val out = x.photos[Phase.RELEASE]?.t; val k = if (out == null) null else x.frames.indices.filter { x.frames[it].t in out - 450..out - 80 && FormReader.planted(x.frames[it].p) && (27..32).count { j -> j in x.frames[it].p } >= 5 && XRays.move(c, x.id, it).exists() }.minByOrNull { abs(x.frames[it].t - (out - 250)) }
            if (k != null) Still(x.frames[k], XRays.move(c, x.id, k)) else of(Phase.SET) } } }
private fun check(x: XShot, s: Scene, /** Lado a lado, a mesma medida nos dois: só vale a que ambos têm, se houver uma. */ other: XShot? = null): Check? {
    // Um passo não é base, e um braço encolhido não mostra nada: melhor dizer que não apareceu do que elogiar a foto errada.
    val out = x.photos[Phase.RELEASE]?.t; if (s == Scene.FEET && out != null) { val l = x.frames.filter { it.t in out - 450..out - 80 }; if (l.isNotEmpty() && l.none { FormReader.planted(it.p) }) return null }
    if (s == Scene.ARM) x.photos[Phase.RELEASE]?.let { if (!FormReader.shows(it.p, x.right)) return null }
    // Entre as medidas da cena, a que mais precisa de atenção em qualquer um dos dois.
    // Um erro que só um dos dois mostra vem antes de uma medida boa nos dois: senão a comparação diria que está tudo certo.
    fun worth(id: String) = listOfNotNull(x[id], other?.get(id)).minOfOrNull { c -> if (c.gap == 0f) 1f else c.points - .01f } ?: 2f
    val both = s.ids.filter { x[it] != null && other?.get(it) != null }; val any = s.ids.filter { worth(it) < 2f }
    return (if (other == null) any.minByOrNull(::worth) else both.minByOrNull(::worth)?.takeIf { worth(it) < 1f } ?: any.filter { worth(it) < 1f }.minByOrNull(::worth) ?: both.firstOrNull() ?: any.firstOrNull())?.let { x[it] } }

/** Quanto os pés estão acima do chão nesta foto, em pontos dela. */
private fun rise(x: XShot): Float { val cm = x["impulso"]?.value ?: return 0f; val stand = x.frames.mapNotNull { f -> val n = f.p[0]; val a = f.p[27]; val b = f.p[28]; if (n == null || a == null || b == null) null else (a.y + b.y) / 2 - n.y }.maxOrNull() ?: return 0f; return cm / x.tall * stand / .9f }
/** Para onde a foto se aproxima: a parte do corpo, com folga em volta e no formato do quadro. */
private fun focus(f: XFrame, s: Scene, right: Boolean, ratio: Float, /** O chão, abaixo dos pés no salto. */ rise: Float = 0f): FloatArray { val whole = frameOf(f, ratio); if (s == Scene.END) return whole
    val keys = when (s) { Scene.FEET -> listOf(25, 26, 27, 28, 29, 30, 31, 32); Scene.KNEE -> listOf(23, 24, 25, 26, 27, 28); Scene.JUMP -> (23..32).toList(); Scene.TRUNK -> listOf(0, 11, 12, 23, 24, 25, 26); else -> if (right) listOf(0, 12, 14, 16, 24) else listOf(0, 11, 13, 15, 23) }
    val l = keys.mapNotNull { f.p[it] }; if (l.size < 3) return whole; val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.x }; val y0 = l.minOf { it.y }; val y1 = l.maxOf { it.y } + (if (s == Scene.JUMP) rise else 0f); val pad = if (s == Scene.FEET) 1.5f else if (s == Scene.KNEE && FormReader.facing(f.p)) 1.75f /* cabe a linha do quadril em pé */ else 1.42f
    // Perto demais, uma foto pequena vira borrão: nunca menos que um terço da altura dela.
    val h = maxOf((y1 - y0) * pad, (x1 - x0) * pad / ratio, f.h * .34f).coerceAtMost(minOf(f.h.toFloat(), f.w / ratio)); val w = h * ratio
    return floatArrayOf(((x0 + x1) / 2 - w / 2).coerceIn(0f, (f.w - w).coerceAtLeast(0f)), ((y0 + y1) / 2 - h * (if (s == Scene.FEET) .7f else .5f)).coerceIn(0f, (if (s == Scene.FEET) f.h - h * .86f else if (s == Scene.JUMP) maxOf(f.h - h, y1 - h * .96f) /* o chão precisa aparecer */ else f.h - h).coerceAtLeast(0f)), w, h) }

private fun DrawScope.bold(a: Offset, b: Offset, c: Color, w: Float, alpha: Float) { drawLine(Color.Black, a, b, w * 1.7f, StrokeCap.Round, alpha = .4f * alpha); drawLine(c, a, b, w, StrokeCap.Round, alpha = alpha) }
private fun DrawScope.dash(a: Offset, b: Offset, w: Float, alpha: Float) { val e = PathEffect.dashPathEffect(floatArrayOf(w * 3.2f, w * 2.6f)); drawLine(Color.Black, a, b, w * 2f, pathEffect = e, alpha = .35f * alpha); drawLine(Color.White, a, b, w, pathEffect = e, alpha = alpha) }
private fun DrawScope.knot(o: Offset, r: Float, c: Color, alpha: Float) { drawCircle(Color.Black, r * 1.25f, o, alpha = .35f * alpha); drawCircle(Color.White, r, o, alpha = alpha); drawCircle(c, r * .55f, o, alpha = alpha) }

/** A faixa ideal da dobra em [k]: onde a ponta [f] estaria, com a outra parte ([h]) parada. */
private fun DrawScope.fan(k: Offset, h: Offset, f: Offset, c: Check, r: Float, thin: Float, a: Float) { val up = Math.toDegrees(atan2(h.y - k.y, h.x - k.x).toDouble()).toFloat(); val down = Math.toDegrees(atan2(f.y - k.y, f.x - k.x).toDouble()).toFloat(); val side = if (((down - up) % 360 + 540) % 360 - 180 >= 0) 1f else -1f
    drawArc(Make, up + side * c.lo, side * (c.hi - c.lo), true, k - Offset(r, r), Size(2 * r, 2 * r), alpha = .3f * a); for (v in listOf(c.lo, c.hi)) { val z = Math.toRadians((up + side * v).toDouble()); dash(k, k + Offset((r * cos(z)).toFloat(), (r * sin(z)).toFloat()), thin, a) } }

/** O corpo inteiro em linhas finas e, por cima, só o que a cena conta. [a]: de 0 a 1, enquanto o desenho entra. */
private fun DrawScope.story(s: Scene, p: Map<Int, Offset>, right: Boolean, c: Check?, hue: Color, a: Float, /** Para onde cada pé aponta. */ aims: Aims? = null, rise: Float = 0f) {
    fun mid(i: Int, j: Int): Offset? { val u = p[i]; val v = p[j]; return if (u != null && v != null) (u + v) / 2f else u ?: v }
    val thin = 1.5.dp.toPx(); val w = 4.dp.toPx(); val arm = if (right) listOf(12, 14, 16) else listOf(11, 13, 15); val near = if (p[if (right) 26 else 25] != null) right else !right; val leg = if (near) listOf(24, 26, 28) else listOf(23, 25, 27)
    for ((i, j) in BONES) { val u = p[i] ?: continue; val v = p[j] ?: continue; if (s == Scene.END) bold(u, v, hue, w * .8f, a) else drawLine(Color.White, u, v, thin, StrokeCap.Round, alpha = .55f) }
    if (s != Scene.END) for ((k, o) in p) if (k in 11..16 || k in 23..28) drawCircle(Color.White, thin * 1.4f, o, alpha = .8f)
    when (s) {
        Scene.FEET -> { val soles = listOf(29 to 31, 30 to 32).mapNotNull { (h, t) -> p[h]?.let { u -> p[t]?.let { v -> u to v } } }; if (soles.size < 2) return
            val size = soles.maxOf { (u, v) -> (v - u).getDistance() }.coerceAtLeast(16.dp.toPx())
            dash(soles[0].first, soles[1].first, thin * 1.4f, a)
            for ((u, v) in soles) { val o = (u + v) / 2f; val rx = size * .72f; drawOval(hue, Offset(o.x - rx, o.y - rx * .42f), Size(rx * 2, rx * .84f), alpha = .18f * a); drawOval(hue, Offset(o.x - rx, o.y - rx * .42f), Size(rx * 2, rx * .84f), style = Stroke(thin * 1.4f), alpha = a)
                // A seta diz só para que lado o pé vira. Reto não tem seta: para cima ou para baixo é a câmera, não o pé.
                val turn = aims?.let { if (u == p[29]) it.left else it.right } ?: continue; if (abs(turn) <= Aims.STRAIGHT) continue
                // De frente para a câmera, a direita de quem arremessa é a esquerda da imagem.
                val e = Offset(if ((turn > 0) != ((p[11]?.x ?: 0f) > (p[12]?.x ?: 0f))) 1f else -1f, 0f); val n = size * (.9f + abs(turn).coerceAtMost(60f) / 60f); val tip = o + e * n * a.coerceAtLeast(.1f); bold(o, tip, hue, w, a); for (k in listOf(1f, -1f)) bold(tip, tip - e * size * .3f + Offset(0f, size * .24f * k), hue, w, a) } }
        // O chão, a sola na altura máxima e a distância entre os dois.
        Scene.JUMP -> { val feet = (27..32).mapNotNull { p[it] }; if (feet.isEmpty()) return; val y = feet.maxOf { it.y }; val x = feet.map { it.x }.average().toFloat(); val half = ((mid(23, 24) ?: return) - (mid(27, 28) ?: return)).getDistance() * .8f; val floor = y + rise
            for (l in listOf(listOf(23, 25, 27), listOf(24, 26, 28))) l.zipWithNext { i, j -> p[i]?.let { u -> p[j]?.let { v -> bold(u, v, Color.White, w * .8f, a) } } }
            bold(Offset(x - half, floor), Offset(x + half, floor), Color.White, w * .8f, a); if (c == null || rise < w * 2) return
            dash(Offset(x - half, y), Offset(x + half, y), thin, a); val z = (x + half * .8f).coerceAtMost(size.width - w * 4f); val top = floor - rise * a; bold(Offset(z, floor), Offset(z, top), Ball, w, a); val h = minOf(w * 2f, rise * .4f); for (k in listOf(1f, -1f)) { bold(Offset(z, top), Offset(z + h * k, top + h), Ball, w, a); bold(Offset(z, floor), Offset(z + h * k, floor - h), Ball, w, a) } }
        // De costas, a dobra aparece na altura do quadril: a faixa verde é onde ele estaria com o joelho no ideal.
        Scene.KNEE -> if (c != null && FormReader.facing(p.mapValues { Pt(it.value.x, it.value.y) })) { val hip = mid(23, 24) ?: return; val foot = mid(27, 28) ?: return; fun up(v: Float) = sin(Math.toRadians(v / 2.0)).toFloat()
                val full = (foot.y - hip.y) / up(c.value); val y0 = foot.y - full * up(c.hi); val y1 = foot.y - full * up(c.lo); val x0 = minOf(hip.x, foot.x) - full * .42f; val x1 = maxOf(hip.x, foot.x) + full * .42f; val tall = foot.y - full * .998f
                drawRect(Make, Offset(x0, y0), Size(x1 - x0, y1 - y0), alpha = .3f * a); dash(Offset(x0, tall), Offset(x1, tall), thin, a)
                for (l in listOf(listOf(23, 25, 27), listOf(24, 26, 28))) { val q = l.map { p[it] ?: return }; bold(q[0], q[1], hue, w, a); bold(q[1], q[2], hue, w, a) }
                val y = tall + (hip.y - tall) * a; bold(Offset(x0, y), Offset(x1, y), hue, w * 1.2f, a); knot(Offset(hip.x, y), w * 1.3f, hue, a) }
            else { val (h, k, f) = leg.map { p[it] ?: return }; val r = minOf((h - k).getDistance(), (f - k).getDistance())
            // A coxa fica parada: a faixa verde é onde a canela estaria com a dobra ideal.
            if (c != null) fan(k, h, f, c, r, thin, a)
            bold(h, k, Color.White, w, a); bold(k, f, hue, w * 1.3f, a); knot(k, w * 1.3f, hue, a) }
        Scene.TRUNK -> { val hip = mid(23, 24) ?: return; val sh = mid(11, 12) ?: return; val t = (hip - sh).getDistance(); val top = hip - Offset(0f, t * 1.75f); val u = (sh - hip) / t; val end = hip + u * t * (1f + .7f * a)
            if (c != null && c.gap != 0f) drawPath(Path().apply { moveTo(hip.x, hip.y); lineTo(hip.x, hip.y - t * 1.7f); lineTo(end.x, end.y); close() }, hue, alpha = .28f * a)
            dash(hip + Offset(0f, t * .35f), top, thin * 1.5f, a); bold(hip, end, hue, w * 1.4f, a); for (o in listOf(hip, sh)) { drawCircle(hue, w * 2.4f, o, style = Stroke(thin * 1.6f), alpha = a); drawCircle(Color.White, w * .8f, o, alpha = a) } }
        Scene.LOAD -> { val (q, e, h) = arm.map { p[it] ?: return }
            if (c != null) fan(e, q, h, c, minOf((q - e).getDistance(), (h - e).getDistance()), thin, a); bold(q, e, Color.White, w, a); bold(e, h, hue, w * 1.3f, a); knot(e, w * 1.3f, hue, a) }
        Scene.ARM, Scene.HAND -> { val (q, e, h) = arm.map { p[it] ?: return }; val u = e - q; val n = u.getDistance(); val f = (h - e).getDistance()
            // O braço reto seria a continuação dele mesmo.
            if (s == Scene.ARM && n > 1f && c != null && c.gap != 0f) dash(e, e + u / n * f * 1.15f, thin * 1.5f, a)
            // Braço encolhido pela leitura: marca só a mão, que é o que esta cena mede.
            if (s == Scene.HAND && !FormReader.reaches(p.mapValues { Pt(it.value.x, it.value.y) }, right)) knot(h, w * 1.8f, hue, a) else { bold(q, e, hue, w * 1.3f, a); bold(e, e + (h - e) * a.coerceAtLeast(.05f), hue, w * 1.3f, a); knot(e, w * 1.3f, hue, a) }
            if (s == Scene.HAND) { val y = q.y; dash(Offset(q.x - n * 1.6f, y), Offset(q.x + n * 1.6f, y), thin * 1.2f, a) } }
        Scene.END -> p[0]?.let { o -> val t = mid(11, 12)?.let { m -> mid(23, 24)?.let { (it - m).getDistance() } } ?: return@let; drawCircle(hue, t * .2f, mid(7, 8)?.let { (it + o) / 2f } ?: o, style = Stroke(w * .8f), alpha = a) } } }

/** Os pés vistos de cima, com a cesta em cima do desenho: cada sola vira o quanto o pé virou. */
@Composable internal fun Soles(x: XShot, hue: Color, modifier: Modifier) { val a = x.aims
    if (a == null) { Box(modifier.padding(horizontal = 12.dp), Alignment.CenterStart) { Text(if (x.owner != null) "Sem a cesta na imagem, dá para medir a abertura entre os pés, mas não para onde eles apontam." else "A direção dos pés não apareceu bem neste arremesso.", color = Color.White.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 18.sp) }; return }
    Column(modifier.padding(vertical = 8.dp).semantics(mergeDescendants = true) { contentDescription = "Vistos de cima. Pé esquerdo: ${toward(a.left)}. Pé direito: ${toward(a.right)}" }) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) { val thin = 1.5.dp.toPx(); val long = size.height * .74f; val wide = long * .4f; val y = size.height
            // A cesta: o traço da tabela e o aro.
            val m = size.width / 2; drawLine(Color.White, Offset(m - 9.dp.toPx(), thin), Offset(m + 9.dp.toPx(), thin), thin * 1.3f, StrokeCap.Round, alpha = .7f); drawCircle(Ball, 3.5.dp.toPx(), Offset(m, thin * 2 + 4.dp.toPx()), style = Stroke(thin))
            for ((k, v) in listOf(.25f to a.left, .75f to a.right)) { val heel = Offset(size.width * k, y); val e = PathEffect.dashPathEffect(floatArrayOf(thin * 2.5f, thin * 2.5f)); drawLine(Color.White, heel, Offset(heel.x, 0f), thin, pathEffect = e, alpha = .5f)
                rotate(v.coerceIn(-80f, 80f), heel - Offset(0f, wide * .4f)) { val x0 = heel.x; val foot = Path().apply { moveTo(x0, y); cubicTo(x0 - wide * .42f, y, x0 - wide * .36f, y - long * .3f, x0 - wide * .36f, y - long * .45f); cubicTo(x0 - wide * .6f, y - long * .75f, x0 - wide * .4f, y - long, x0, y - long); cubicTo(x0 + wide * .4f, y - long, x0 + wide * .6f, y - long * .75f, x0 + wide * .36f, y - long * .45f); cubicTo(x0 + wide * .36f, y - long * .3f, x0 + wide * .42f, y, x0, y); close() }
                    drawPath(foot, hue, alpha = .3f); drawPath(foot, hue, style = Stroke(thin * 1.2f)) } } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}) { for (v in listOf(a.left, a.right)) Fit(toward(v), 13f, Modifier.weight(1f).padding(horizontal = 2.dp), color = Color.White, weight = FontWeight.SemiBold, min = 9f, align = TextAlign.Center) } } }

/** A cor dos pés: virados demais pedem atenção mesmo alinhados um com o outro. */
private fun feetTone(x: XShot, c: Check?) = if (c?.id == "pes_direcao" && way(x) == Aims.Way.FAR) Gold else c?.let(::tone) ?: Color.White

/** A foto de um arremesso numa cena, com o veredito em cima dela. */
@Composable private fun Plate(t: Take, other: Take?, s: Scene, live: Boolean, ratio: Float, label: Boolean, modifier: Modifier, open: () -> Unit) { val ctx = LocalContext.current; val st = remember(t.x.id, s, XRays.version) { still(ctx, t.x, s) }; val c = check(t.x, s, other?.x)
    val hue = if (s == Scene.END) (if (t.made == null) scoreTone(t.x.score) else if (t.made) Make else Miss) else if (c == null || c.weight == 0) Color.White else if (s == Scene.FEET) feetTone(t.x, c) else tone(c); val word = if (s == Scene.END) (if (t.made == null) "Nota ${t.x.score}" else if (t.made) "Cesta" else "Errou") else c?.let { verdict(it, t.x) }; val up = remember(t.x.id) { rise(t.x) }
    val near = remember(t.x.id, s) { Animatable(0f) }; val ink = remember(t.x.id, s) { Animatable(0f) }
    // Mostra o corpo inteiro, chega perto da parte e só então desenha: a pessoa entende o que está sendo olhado.
    LaunchedEffect(live, t.x.id, s) { if (!live) { near.snapTo(0f); ink.snapTo(0f) } else { delay(180); launch { delay(if (s == Scene.END) 0 else 420); ink.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }; near.animateTo(1f, tween(760, easing = FastOutSlowInEasing)) } }
    Column(modifier.aspectRatio(ratio).background(Color(0xFF17191C)).clickable(onClickLabel = "Ver a foto em tela cheia", onClick = open).semantics { contentDescription = "${t.name}. ${s.title}" + (word?.let { ": $it" } ?: "") }) { Box(Modifier.fillMaxWidth().weight(1f)) {
        val img = st?.let { picture(it.file) }
        if (st == null) Text("Esta parte não apareceu bem na imagem.", Modifier.align(Alignment.Center).padding(16.dp), color = Color.White.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 20.sp)
        else Canvas(Modifier.fillMaxSize()) { val r = size.width / size.height; val from = frameOf(st.f, r); val to = focus(st.f, s, t.x.right, r, up); val box = FloatArray(4) { from[it] + (to[it] - from[it]) * near.value }
            photo(img, st.f, box) { map -> story(s, map, t.x.right, c, hue, ink.value, t.x.aims, up * size.width / box[2]) } }
        if (label) Text(t.name, Modifier.align(Alignment.TopStart).padding(8.dp).background(Glass, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        // Nos pés, o que interessa está embaixo: a etiqueta sobe.
        val high = s == Scene.FEET || s == Scene.JUMP
        if (word != null && st != null) Fit(word, if (label) 13f else 16f, Modifier.align(if (high) Alignment.TopStart else Alignment.BottomCenter).padding(if (high) PaddingValues(start = 8.dp, top = if (label) 44.dp else 8.dp) else PaddingValues(12.dp)).graphicsLayer { alpha = ink.value }.background(Color(0xE60D0E10), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp), color = if (Pal.light && hue != Color.White) bright(hue) else hue, weight = FontWeight.Bold, min = 8f) }
        /* sem a cesta não há direção para desenhar: a foto ocupa tudo */ if (s == Scene.FEET && st != null && (t.x.aims != null || t.x.owner == null)) Soles(t.x, if (Pal.light && hue != Color.White) bright(hue) else hue, Modifier.fillMaxWidth().height(if (label) 100.dp else 116.dp)) } }
/** Sobre o fundo escuro da foto, no tema claro, a cor do resultado precisa ser a clara. */
private fun bright(c: Color) = if (c == Make) Color(0xFF3DD68C) else if (c == Miss) Color(0xFFFF7A3D) else Color(0xFFE9B949)

/** Os pés em uma frase: para onde apontam e se isso pesa no arremesso. */
private fun feetSay(l: List<Take>): String? { val a = l.map { it.x.aims }; if (a.any { it == null } || l.any { it.x["pes_direcao"]?.tip != null } || l.size == 1 && way(l[0].x) == Aims.Way.APART) return null; val m = a.map { it!!.mean }
    if (l.size == 2) { /* fala de quem virou mais: dizer que o mais reto "virou para o outro lado" confunde */ val (p, q) = l.sortedBy { abs(it.x.aims!!.left) + abs(it.x.aims!!.right) }
        val x = p.x.aims!!; val y = q.x.aims!!; val d = y.mean - x.mean; val u = y.left - x.left; val v = y.right - x.right; val who = "No ${q.name.lowercase()}, "; val end = "Procure repetir sempre a mesma posição."
        return if (maxOf(abs(u), abs(v)) <= 15f) "Os pés apontaram quase igual nos dois. A diferença não está aqui." else if (u * v > 0 && minOf(abs(u), abs(v)) > 12f) who + "os dois pés viraram uns ${Aims.round(d)}° a mais para a ${side(d)}. $end" else who + "o pé ${if (abs(u) >= abs(v)) "esquerdo" else "direito"} virou uns ${Aims.round(if (abs(u) >= abs(v)) u else v)}° a mais para a ${side(if (abs(u) >= abs(v)) u else v)}. $end" }
    return when (way(l[0].x)) { Aims.Way.STRAIGHT -> "Os dois pés apontam para a cesta. Não atrapalha o arremesso."; Aims.Way.FAR -> "Os dois pés viram bastante para a ${side(m[0])}. Isso pode levar a bola para esse lado. Vire mais para a cesta."
        else -> if (abs(m[0]) > 35f) "Os dois pés viram uns ${Aims.round(m[0])}° para a ${side(m[0])}. Muita gente arremessa assim: o que importa é repetir sempre igual." else "Os dois pés viram um pouco para a ${side(m[0])}. É um jeito comum de arremessar e não atrapalha, desde que seja sempre igual." } }
private fun jumpSay(l: List<Take>): String { val v = l.map { it.x["impulso"]?.value }; if (l.size == 1) return if ((v[0] ?: 0f) < 5f) "Quase não saiu do chão. A altura do salto não entra na nota." else "Foi quanto os pés saíram do chão. Não entra na nota: o que ajuda é saltar sempre parecido."
    val (a, b) = v; if (a == null || b == null) return "No ${l[if (a == null) 0 else 1].name.lowercase()}, não deu para medir o salto."; val d = Math.round(b) - Math.round(a)
    return if (abs(d) <= 3) "Os dois saltos tiveram quase a mesma altura." else "O ${l[if (d > 0) 1 else 0].name.lowercase()} saltou ${abs(d)} cm mais alto. Saltar sempre parecido ajuda a repetir a força." }

/** O que a cena quer dizer, em uma frase. */
private fun say(s: Scene, l: List<Take>): String { if (s == Scene.JUMP) return jumpSay(l); if (s == Scene.FEET && l.all { t -> check(t.x, s, l.firstOrNull { it !== t }?.x).let { it != null && (it.id == "pes_direcao" || it.gap == 0f) } }) feetSay(l)?.let { return it }
    if (s == Scene.END) { if (l.size == 1) { val x = l[0].x; val w = x.checks.filter { it.tip != null }.maxByOrNull { (1 - it.points) * it.weight }; return if (w == null && l[0].made == false) "O corpo fez o movimento certo. O erro foi na força ou na direção da bola." else if (w == null) "Movimento dentro do ideal do começo ao fim. Repita assim." else "Para o próximo: ${w.tip!!.replaceFirstChar { it.lowercase() }}" }
        val k = FormReader.apart(l[0].x.checks, l[1].x.checks)
        return if (k == null) "O corpo fez quase o mesmo movimento nos dois." + (if (l.all { it.made == null }) " Repetir assim é o que mais ajuda." else " A diferença pode estar na força ou na direção da bola.") else "A maior diferença entre os dois: ${k.first.name.lowercase()}, ${k.first.text} e ${k.second.text}. O ideal é ${k.first.ideal}." }
    val c = l.map { t -> check(t.x, s, l.firstOrNull { it !== t }?.x) }; if (l.size == 1) { val q = c[0] ?: return ""; val t = if (q.gap == 0f) praise(q) else q.tip ?: "Quase no ideal. Falta muito pouco."; return hint(q, l[0].x)?.let { "$t $it" } ?: t }
    val (a, b) = c; if (a == null || b == null) { val i = if (a != null) 0 else 1; val q = c[i] ?: return "Esta parte não apareceu bem na imagem."; return (q.tip?.let { "${l[i].name}: ${it.replaceFirstChar { z -> z.lowercase() }}" } ?: if (q.gap == 0f) "${l[i].name}: no ideal." else "${l[i].name}: bem perto do ideal.") + " No ${l[1 - i].name.lowercase()}, não deu para medir." }; if (a.gap == 0f && b.gap == 0f) return "Os dois ficaram no ideal. A diferença não está aqui."
    // Sempre com o nome de quem precisa mudar.
    if (a.gap != 0f && b.gap != 0f && verdict(a, l[0].x) != verdict(b, l[1].x)) return "${l[0].name}: ${verdict(a, l[0].x).lowercase()}. ${l[1].name}: ${verdict(b, l[1].x).lowercase()}. O ideal é ${a.ideal}."
    val i = if (a.points <= b.points) 0 else 1; val t = c[i]!!.tip ?: return "Os dois ficaram bem perto do ideal."; return if (a.gap != 0f && b.gap != 0f) "Nos dois: ${t.replaceFirstChar { it.lowercase() }}" else "${l[i].name}: ${t.replaceFirstChar { it.lowercase() }}" }

/** A análise em cenas, de um arremesso ou de dois lado a lado. Passa com o dedo ou pela linha de baixo. */
@Composable fun Lesson(l: List<Take>, wide: Boolean, modifier: Modifier = Modifier) = key(l.map { it.x.id }) { Scenes(l, wide, modifier) }
@Composable private fun Scenes(l: List<Take>, wide: Boolean, modifier: Modifier) { val two = l.size > 1
    val scenes = remember(l.map { it.x.id }) { Scene.entries.filter { s -> if (s == Scene.END) l.all { it.x.photos[Phase.RELEASE] != null } else if (s == Scene.LOAD) l.any { check(it.x, s)?.tip != null } else l.any { check(it.x, s) != null } } }; if (scenes.isEmpty()) return
    val st = rememberPagerState { scenes.size }; val go = rememberCoroutineScope(); var big by remember { mutableStateOf<Pair<Take, Scene>?>(null) }; val s = scenes[st.currentPage.coerceIn(scenes.indices)]
    val pics = @Composable { m: Modifier -> HorizontalPager(st, m, beyondViewportPageCount = 0) { i -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) { for (t in l) Plate(t, l.firstOrNull { it !== t }, scenes[i], st.settledPage == i, if (two) .64f else if (wide) .84f else .9f, two, Modifier.weight(1f)) { big = t to scenes[i] } } } }
    val text = @Composable { m: Modifier -> Column(m) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) { for (t in l) { val c = check(t.x, s, l.firstOrNull { it !== t }?.x); Column(Modifier.weight(1f)) {
            // Título, valor e ideal: uma linha cada, sempre à mesma distância.
            Fit(if (s == Scene.END) "Nota do movimento" else if (c == null) "Sem medida" else brief(c), 13f, color = Soft, min = 9f)
            Num(if (s == Scene.END) "${t.x.score}" else c?.text ?: "–", 22, if (s == Scene.END) scoreTone(t.x.score) else if (c == null) Soft else if (c.weight == 0) Ink else tone(c), Modifier.padding(top = 2.dp))
            Fit(if (s == Scene.END) "de 100" else if (c == null) " " else if (c.weight == 0) "não entra na nota" else "Ideal ${c.ideal}" + if (c.unit == "x") " dos ombros" else "", 13f, Modifier.padding(top = 2.dp), color = Soft, min = 9f) } } }
        // Altura fixa: a tela não pula quando a frase é menor.
        Text(say(s, l), Modifier.padding(top = 12.dp), fontSize = 14.sp, lineHeight = 20.sp, minLines = 3) } }
    val steps = @Composable { m: Modifier -> Row(m.fillMaxWidth(), Arrangement.spacedBy(4.dp)) { scenes.forEachIndexed { i, z -> val on = i == st.currentPage
        Column(Modifier.weight(1f).clickable(onClickLabel = "Ver ${z.tab}") { go.launch { st.animateScrollToPage(i) } }.semantics { selected = on }.heightIn(min = 48.dp).padding(top = 12.dp)) { Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) Ball else Raised, RoundedCornerShape(2.dp))); Fit(z.tab, if (scenes.size > 7) 11.5f else 12.5f, Modifier.padding(top = 8.dp), color = if (on) Ink else Soft, weight = if (on) FontWeight.SemiBold else FontWeight.Normal, min = 9f) } } } }
    val title = @Composable { m: Modifier -> Fit(s.title, 22f, m, color = Ink, weight = FontWeight.SemiBold, min = 14f) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card)) {
        if (wide) Row(Modifier.fillMaxWidth()) { pics(Modifier.weight(if (two) 1.2f else .8f)); Column(Modifier.weight(1f).padding(16.dp)) { title(Modifier); text(Modifier.padding(top = 12.dp)); steps(Modifier) } }
        else { title(Modifier.padding(16.dp)); pics(Modifier.fillMaxWidth()); text(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)); steps(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) } }
    big?.let { (t, z) -> Album(t.x, when (z) { Scene.KNEE, Scene.FEET, Scene.LOAD -> Phase.SET; Scene.HAND -> Phase.FINISH; else -> Phase.RELEASE }, null) { big = null } } }

/** As fotos do arremesso em tela cheia: passe para o lado, aproxime com dois dedos ou toque duas vezes. Abre na foto [p] ou no quadro [i]. */
@Composable fun Album(x: XShot, p: Phase?, i: Int?, close: () -> Unit) = androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { val ctx = LocalContext.current
    val l = remember(x.id) { x.moments.takeIf { m -> m.count { it.phase != null } >= x.photos.size && m.isNotEmpty() }?.map { Triple(it.title, it.phase, it.frame) } ?: Phase.entries.filter { it in x.photos }.map { Triple(it.title, it as Phase?, -1) } }
    val st = rememberPagerState(l.indexOfFirst { if (p != null) it.second == p else it.third == i }.coerceAtLeast(0)) { l.size }; var zoomed by remember { mutableStateOf(false) }; var bones by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Color.Black)) { Column(Modifier.fillMaxSize()) {
        HorizontalPager(st, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp)), userScrollEnabled = !zoomed) { n -> val (name, ph, k) = l[n]; val f = if (ph != null) x.photos[ph] else x.frames.getOrNull(k); val img = picture(if (ph != null) XRays.photo(ctx, x.id, ph) else XRays.move(ctx, x.id, k))
            var z by remember { mutableFloatStateOf(1f) }; var o by remember { mutableStateOf(Offset.Zero) }; var box by remember { mutableStateOf(IntSize.Zero) }; val here = st.currentPage == n
            fun put(v: Float, d: Offset) { z = v.coerceIn(1f, 5f); val mx = box.width * (z - 1) / 2; val my = box.height * (z - 1) / 2; o = Offset(d.x.coerceIn(-mx, mx), d.y.coerceIn(-my, my)) }
            LaunchedEffect(here) { if (!here) { z = 1f; o = Offset.Zero } }; LaunchedEffect(z > 1f, here) { if (here) zoomed = z > 1f }
            val t = rememberTransformableState { v, pan, _ -> put(z * v, o + pan) }
            Canvas(Modifier.fillMaxSize().onSizeChanged { box = it }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (z > 1f) put(1f, Offset.Zero) else put(2.5f, (Offset(box.width / 2f, box.height / 2f) - it) * 1.5f) }) }.transformable(t, canPan = { z > 1f }).graphicsLayer { scaleX = z; scaleY = z; translationX = o.x; translationY = o.y }.semantics { contentDescription = "Foto: $name" }) {
                if (f != null) shot(img, f, frameOf(f, size.width / size.height), x.right, null, 15f, bones, tones(x, ph)) } }
        val (name, ph, k) = l[st.currentPage.coerceIn(l.indices)]; val (elbow, knee) = bends(x, ph, k)
        // Embaixo da foto, não em cima: os pés precisam aparecer.
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 44.dp)) {
            Row { Text(name, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("${st.currentPage + 1} de ${l.size}", color = Color.White.copy(alpha = .6f), fontSize = 13.sp) }
            // Só o momento em que a medida vale tem ideal e cor.
            val marks = listOfNotNull(elbow?.let { Triple("Cotovelo", it, x[if (ph == Phase.SET) "cotovelo_base" else "cotovelo"]?.takeIf { ph == Phase.SET || ph == Phase.RELEASE }) }, knee?.let { Triple("Joelho", it, x["joelho"]?.takeIf { ph == Phase.SET }) })
            if (marks.isEmpty()) Text("Daqui a câmera não mostra os ângulos", Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
            for ((n, v, c) in marks) Text("$n %.0f°".format(v) + (c?.let { ", ideal ${it.ideal}" } ?: ""), Modifier.padding(top = 4.dp), color = if (c == null) Color.White.copy(alpha = .8f) else tone(c).let { if (Pal.light) bright(it) else it }, fontSize = 13.sp) } }
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.BODY, if (bones) "Esconder o corpo desenhado" else "Mostrar o corpo desenhado", color = Color.White, fill = if (bones) Ball else Glass, box = 48) { bones = !bones }; Spacer(Modifier.weight(1f)); IconBtn(Ic.CLOSE, "Fechar", color = Color.White, fill = Glass, box = 48, click = close) }
    } }
