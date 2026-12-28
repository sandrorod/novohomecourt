package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chua.core.Check
import app.chua.core.Phase
import kotlin.math.cos
import kotlin.math.sin

// A análise por parte do corpo: cada medida é o desenho da articulação sobre a faixa ideal, um número e uma dica.

/** Ponto a [deg] graus de [o], como num relógio: 0 é para cima e cresce para a direita. */
private fun polar(o: Offset, deg: Float, r: Float): Offset { val a = Math.toRadians(deg - 90.0); return o + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()) }
private fun DrawScope.sector(o: Offset, r: Float, from: Float, to: Float, fill: Color, edge: Color, w: Float) { val a = Offset(o.x - r, o.y - r); val s = Size(2 * r, 2 * r)
    drawArc(fill, minOf(from, to) - 90, kotlin.math.abs(to - from), true, a, s); drawArc(edge, minOf(from, to) - 90, kotlin.math.abs(to - from), false, a, s, style = Stroke(w)) }

/** O desenho de uma medida: a faixa ideal acesa e como ficou o corpo. [shots]: cada arremesso na borda, certo cheio e errado vazado. */
@Composable fun Gauge(c: Check, hue: Color, modifier: Modifier, shots: List<Pair<Float, Boolean>> = emptyList()) { val ink = Ink; val soft = Soft; val rule = Rule; val good = Make; val miss = Miss; val card = Card
    Canvas(modifier.semantics { contentDescription = "${c.name}: ${c.text}" + if (c.weight > 0) ". Ideal ${c.ideal}" else "" }) {
        val s = size.minDimension; val bone = 5.dp.toPx(); val thin = 1.5.dp.toPx(); val fill = good.copy(alpha = .2f); val lane = 6.dp.toPx(); val rim = if (shots.isEmpty()) 2.dp.toPx() else 2 * lane + 2.dp.toPx()
        fun dot(p: Offset, made: Boolean) { val r = 2.5.dp.toPx(); if (made) drawCircle(good, r, p) else { drawCircle(card, r, p); drawCircle(miss, r - .6.dp.toPx(), p, style = Stroke(1.3.dp.toPx())) } }
        fun limb(a: Offset, b: Offset, k: Color) = drawLine(k, a, b, bone, StrokeCap.Round)
        fun joint(o: Offset) { drawCircle(card, bone * 1.1f, o); drawCircle(ink, bone * 1.1f, o, style = Stroke(thin * 1.3f)) }
        /** Um transferidor: [at] diz para onde aponta cada valor. */
        fun dial(o: Offset, r: Float, a: Float, b: Float, step: Float, lo: Float, hi: Float, at: (Float) -> Float) {
            var v = a; while (v <= b + .01f) { val d = at(v); drawLine(rule, polar(o, d, r - 5.dp.toPx()), polar(o, d, r), thin); v += step }
            sector(o, r, at(lo), at(hi), fill, good, thin * 1.3f)
            for ((x, made) in shots) dot(polar(o, at(x.coerceIn(a, b)), r + lane * if (made) 1f else 2f), made) }
        when (c.id) {
            "joelho", "cotovelo", "cotovelo_base" -> {
                // O osso de cima fica parado e o outro abre: coxa e canela, ou braço e antebraço, com o jogador virado para a direita.
                val still = if (c.id == "joelho") 0f else if (c.id == "cotovelo") 180f else 270f; val turn = if (c.id == "joelho") -1f else 1f; val low = c.id == "cotovelo_base"
                val r = if (low) (s / 2 - rim) else (s / 2 - rim); val o = if (low) Offset(s / 2, s * .74f) else Offset(s * .74f, s / 2); val at = { v: Float -> still + turn * v }
                dial(o, r, 0f, 180f, 15f, c.lo, c.hi, at); limb(o, polar(o, still, r * .86f), soft); limb(o, polar(o, at(c.value), r * .86f), hue); joint(o) }
            "inclinacao" -> { val r = s * .92f - rim; val o = Offset(s * .3f, s * .94f); dial(o, r, 0f, 45f, 5f, c.lo, c.hi) { it }
                drawLine(soft, o, polar(o, 0f, r), thin, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val neck = polar(o, c.value, r * .64f); limb(o, neck, hue); drawCircle(hue, r * .1f, polar(o, c.value, r * .82f), style = Stroke(bone * .7f)); joint(o) }
            "base" -> { val w = s * .36f; val x = s / 2; val y = s * .8f; val top = s * .12f; val half = c.value.coerceAtMost(2.6f) * w / 2; val hip = Offset(x, s * .42f)
                for (k in listOf(-1f, 1f)) { drawRoundRect(good, Offset(if (k < 0) x - c.hi * w / 2 else x + c.lo * w / 2, y), Size((c.hi - c.lo) * w / 2, 5.dp.toPx()), CornerRadius(2.5.dp.toPx()), alpha = .55f)
                    drawLine(rule, Offset(x + k * w / 2, top), Offset(x + k * w / 2, y), thin, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))); limb(hip, Offset(x + k * half, y - bone), hue) }
                limb(Offset(x - w / 2, top), Offset(x + w / 2, top), soft); limb(Offset(x, top), hip, soft); joint(hip)
                for ((v, made) in shots) dot(Offset(x + v.coerceAtMost(2.6f) * w / 2, y + 5.dp.toPx() + lane * if (made) 1f else 2f), made) }
            "pes_direcao" -> { // Vistos de cima: dois pés e a abertura que cada um pode ter.
                val r = s * .62f; val y = s * .84f; for (k in listOf(-1f, 1f)) { val o = Offset(s / 2 + k * s * .16f, y); sector(o, r, 0f, k * c.hi / 2, fill, good, thin * 1.3f); val a = k * c.value.coerceAtMost(110f) / 2; val tip = polar(o, a, r * .8f); limb(o, tip, hue)
                    for (e in listOf(150f, -150f)) drawLine(hue, tip, polar(tip, a + e, s * .1f), bone * .8f, StrokeCap.Round); joint(o) }
                for ((v, made) in shots) dot(polar(Offset(s / 2 + s * .16f, y), v.coerceAtMost(110f) / 2, r + lane * if (made) 1f else 2f), made) }
            "impulso" -> { val y = s * .88f; val up = (c.value / 60f).coerceIn(.08f, 1f) * s * .5f; val x = s * .42f; drawLine(rule, Offset(s * .08f, y), Offset(s * .92f, y), thin * 1.5f, StrokeCap.Round)
                for (k in listOf(-1f, 1f)) limb(Offset(x, y - up - s * .3f), Offset(x + k * s * .1f, y - up - bone), soft); joint(Offset(x, y - up - s * .3f))
                val z = s * .74f; drawLine(ink, Offset(z, y - thin), Offset(z, y - up), thin, StrokeCap.Round); for (e in listOf(y - thin, y - up)) drawLine(ink, Offset(z - 4.dp.toPx(), e), Offset(z + 4.dp.toPx(), e), thin, StrokeCap.Round) }
            else -> { // Tempo: um cronômetro.
                val top = maxOf(if (c.hi > 5f) c.lo * 2.6f else c.hi * 1.8f, c.value * 1.1f, (shots.maxOfOrNull { it.first } ?: 0f) * 1.05f); val o = Offset(s / 2, s / 2); val r = s / 2 - rim
                dial(o, r, 0f, top, top / 12, c.lo, minOf(c.hi, top * .985f)) { 360f * it / top }; limb(o, polar(o, 360f * c.value / top, r * .72f), hue); joint(o) } } } }

/** O corpo com a parte da área acesa; o ritmo é um relógio. */
@Composable private fun AreaMark(area: String, modifier: Modifier) { val on = Ball; val off = Soft.copy(alpha = .45f)
    Canvas(modifier) { val w = 3.dp.toPx()
        if (area == "ritmo") { val r = size.width * .4f; drawCircle(off, r, center, style = Stroke(w)); drawLine(on, center, center - Offset(0f, r * .62f), w, StrokeCap.Round); drawLine(on, center, center + Offset(r * .45f, 0f), w, StrokeCap.Round); return@Canvas }
        val p = SAMPLE.photos.getValue(Phase.RELEASE).p; val k = size.height / 252f; fun at(i: Int) = p.getValue(i).let { Offset((it.x - 108f) * k + size.width / 2, (it.y - 26f) * k) }
        fun go(l: List<Int>, c: Color) = l.zipWithNext { a, b -> drawLine(c, at(a), at(b), w, StrokeCap.Round) }
        val legs = listOf(24, 26, 28); val feet = listOf(28, 32); val arm = listOf(12, 14, 16); val trunk = listOf(12, 24)
        for ((id, l) in listOf("pes" to feet, "pernas" to legs, "tronco" to trunk, "braco" to arm).sortedBy { it.first == area }) go(l, if (id == area) on else off)
        drawCircle(off, 11f * k, at(0) + Offset(-4f * k, 0f), style = Stroke(w)) } }

/** A nota num anel que se completa em 100. */
@Composable private fun Ring(n: Int) { val c = scoreTone(n); val r = Raised
    Box(Modifier.size(48.dp).clearAndSetSemantics { contentDescription = "Nota $n" }, Alignment.Center) { Canvas(Modifier.fillMaxSize().padding(4.dp)) { val w = Stroke(3.dp.toPx(), cap = StrokeCap.Round); drawCircle(r, style = Stroke(3.dp.toPx())); drawArc(c, -90f, 3.6f * n, false, style = w) }; Num("$n", 16) } }

/** Uma área do corpo: fechada mostra o que ajustar e a nota; o toque abre as medidas. */
@Composable fun AreaRow(id: String, area: String, name: String, status: String, score: Int?, last: Boolean, content: @Composable ColumnScope.() -> Unit) { val on = opened[id] == true
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Fechar $name" else "Abrir $name") { opened[id] = !on }.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            AreaMark(area, Modifier.size(32.dp, 48.dp)); Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(status, Modifier.padding(top = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }
            if (score != null) Ring(score); Glyph(Ic.DOWN, Soft, 18, Modifier.padding(start = 8.dp).rotate(if (on) 180f else 0f)) }
        if (on) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp), content = content)
        if (!last) HorizontalDivider(color = Rule) } }

/** O número da tela: um só, bem maior que o resto, e uma frase que diz o que fazer com ele. */
@Composable fun Hero(label: String, n: Int?, line: String, tone: Color = Soft, note: String? = null) = Column(Modifier.fillMaxWidth()) { Text(label, color = tone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) { Num(n?.toString() ?: "–", 64); Text("de 100", Modifier.padding(start = 8.dp, bottom = 8.dp), color = Soft, fontSize = 16.sp) }
    Text(line, Modifier.padding(top = 8.dp), fontSize = 16.sp, lineHeight = 24.sp); if (note != null) Text(note, Modifier.padding(top = 4.dp), color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }
/** Os outros números, em linhas: nome, o que é e o valor. */
@Composable fun Facts(l: List<Triple<String, String?, String>>) = Column(Modifier.fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(16.dp)).background(Card)) { l.forEachIndexed { i, (name, note, v) -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Rule)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(name, fontSize = 16.sp); if (note != null) Text(note, color = Soft, fontSize = 13.sp, lineHeight = 20.sp) }; Text(v, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) } } }

/** Uma medida pronta para a tela. [side]: o recado curto ao lado do número. */
class BodyPart(val c: Check, val hue: Color, val side: String?, val tip: String?, val shots: List<Pair<Float, Boolean>> = emptyList(), val made: String? = null, val missed: String? = null)

/** As medidas de uma área: uma embaixo da outra; deitado, duas por linha. */
@Composable fun Parts(l: List<BodyPart>, wide: Boolean) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(32.dp)) {
    for (row in l.chunked(if (wide) 2 else 1)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp)) { for (p in row) PartView(p, Modifier.weight(1f)); if (wide && row.size == 1) Spacer(Modifier.weight(1f)) } }
@Composable fun PartView(p: BodyPart, modifier: Modifier) = Column(modifier) { val c = p.c
    Row(verticalAlignment = Alignment.CenterVertically) { Gauge(c, p.hue, Modifier.size(112.dp), p.shots)
        Column(Modifier.weight(1f).padding(start = 16.dp)) { Text(c.name, color = Soft, fontSize = 13.sp, lineHeight = 20.sp)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) { Num(c.text, 28); if (p.side != null) Text(p.side, Modifier.padding(start = 8.dp, bottom = 4.dp), color = p.hue, fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold) }
            Text(if (c.weight == 0) "Quanto os pés saíram do chão. Não entra na nota" else "Ideal ${c.ideal}" + if (c.unit == "x") " da largura dos ombros" else if (c.id == "pes_direcao") " entre um pé e o outro" else "", Modifier.padding(top = 4.dp), fontSize = 13.sp, lineHeight = 20.sp)
            if (p.made != null || p.missed != null) Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(4.dp)) { for ((v, ok) in listOf(p.made to true, p.missed to false)) if (v != null) Row(verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(9.dp)) { mark(ok, center, 3.5.dp.toPx()) }; Text(if (ok) "Certos $v" else "Errados $v", Modifier.padding(start = 8.dp), color = Soft, fontSize = 13.sp) } } } }
    if (p.tip != null) Text(p.tip, Modifier.padding(top = 16.dp), fontSize = 16.sp, lineHeight = 24.sp) }
