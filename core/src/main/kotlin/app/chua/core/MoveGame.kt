package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class Mode { SINGLE, DOUBLE, CONTROL, CROSS, HESITATE, MIX, RHYTHM, REACT, SLIDE, SPLIT, HURDLE, JUMP, MATH, SPELL, CATCH, SURVIVE, RAIN, COLORS, SLICE, DODGE, BOUNCE, SUMS }
/** O que é o objeto: alvo parado, bola, estrela que vale mais, bomba que não se toca, bloco de que o corpo desvia. */
enum class Thing { DOT, BALL, STAR, BOMB, BLOCK }
enum class Tint { LIME, CYAN, RED, AMBER, GREEN, WHITE }

/** Alvo na tela. [hand] = só vale com essa mão; [tube] = barra vertical na lateral. */
class Target(val id: Int, at: Pt, val r: Float, val born: Long, val life: Long, var tint: Tint, val hand: Hand? = null, val label: String = "", val right: Boolean = true, val tube: Boolean = false,
             val thing: Thing = Thing.DOT, v: Pt = Pt(0f, 0f), /** Peso: quanto a velocidade para baixo cresce por segundo. */ private val g: Float = 0f) {
    internal var inside = -1L; internal var beats = 0; internal var hurt = false
    var at = at; internal set
    internal var v = v; private var last = born
    val moving = v.x != 0f || v.y != 0f || g != 0f
    /** Lugar num instante qualquer, para a tela desenhar liso entre um quadro e outro da câmera. */
    fun pos(t: Long): Pt { if (!moving) return at; val s = ((t - last) / 1000f).coerceIn(-.3f, .5f); return Pt(at.x + v.x * s, at.y + v.y * s + g * s * s / 2) }
    internal fun advance(t: Long) { if (!moving) return; val p = pos(t); val s = (t - last) / 1000f; at = p; v = Pt(v.x, v.y + g * s); last = t }
    fun age(t: Long) = ((t - born).toFloat() / life).coerceIn(0f, 1f)
}
sealed interface Ev {
    class Hit(val at: Pt, val points: Int, val tint: Tint) : Ev
    class Bad(val at: Pt, val points: Int) : Ev
    class Gone(val at: Pt) : Ev
    class Bounce(val hand: Hand) : Ev
    class Level(val n: Int) : Ev
    class Jump(val cm: Float) : Ev
    class Say(val text: String) : Ev
}

/**
 * Regras dos desafios de corpo. Só recebe o corpo e o relógio e devolve o que aconteceu,
 * então dá para testar sem câmera. Driblar mais rápido faz aparecer mais alvos e tocar
 * mais rápido vale mais; sem drible os alvos ainda vêm, devagar e valendo pouco.
 */
class MoveGame(val mode: Mode, /** Largura / altura da imagem; muda se o celular girar. */ ratio: Float, private val heightCm: Int = 170, seed: Int = Random.nextInt()) {
    var ratio = ratio; set(v) { if (kotlin.math.abs(v - field) > .05f) { field = v; targets.clear(); hurdles = listOf(); floor = 0f; arms.values.forEach { it.clear() }; lastAt = null } }
    private val rnd = Random(seed); private val drib = DribbleCounter()
    var score = 0f; private set
    var hits = 0; private set
    var level = 1; private set
    var streak = 0; private set
    var best = 0; private set
    val targets = ArrayList<Target>()
    val dribbles get() = drib.total
    var pace = 0; private set
    /** Texto grande do momento: a conta, a palavra, a instrução. */
    var prompt = ""; private set
    /** Letras já acertadas da palavra. */
    val spelled get() = letter
    var boost = false; private set
    /** Vidas, no modo em que elas contam; -1 nos outros. */
    var lives = if (mode == Mode.SURVIVE) 3 else -1; private set
    val done get() = lives == 0
    var missed = 0; private set
    var side = 0; private set
    var hurdles = listOf<Float>(); private set
    var floor = 0f; private set
    var jumps = listOf<Float>(); private set
    val current get() = if (mode == Mode.MIX) MIXED[turn % MIXED.size] else mode
    private val reactions = ArrayList<Long>()
    val reaction: Int? get() = if (reactions.isEmpty()) null else reactions.average().toInt()

    private val ev = ArrayList<Ev>(); private var ids = 0; private var t0 = -1L; private var turn = 0
    private var beats = 0; private var nextAt = 0L; private var lastCross: Hand? = null; private var boostEnd = 0L
    private var answer = 0; private var word = ""; private var letter = 0; private var go = 0; private var lastSide = 0

    val usesBall get() = mode !in NO_BALL

    fun step(t: Long, b: Pose?, ball: Boolean): List<Ev> {
        ev.clear(); if (t0 < 0) { t0 = t; nextAt = t + 400 }
        if (mode == Mode.MIX) { val n = ((t - t0) / 12_000).toInt(); if (n != turn) { turn = n; targets.clear(); boost = false; nextAt = t + 900; beats = 0; ev += Ev.Say(NAMES.getValue(current)) } }
        targets.forEach { it.advance(t) }
        if (b == null || !b.ok) { expire(t); return ev.toList() }
        watch(t, b)
        val beat = if (usesBall) drib.step(t, b, ball) else null; pace = drib.pace(t)
        if (beat != null) { beats++; ev += Ev.Bounce(beat) }
        when (current) {
            Mode.SINGLE -> { touch(t, b); spawn(t, 1) { aim(t, b, free(), life(4200)) } }
            Mode.DOUBLE -> { touch(t, b); if (targets.isEmpty()) spawn(t, 1) { for (h in Hand.entries) aim(t, b, h, life(5200), if (h == Hand.L) Tint.CYAN else Tint.LIME) } }
            Mode.REACT -> { touch(t, b); if (targets.isEmpty() && t >= nextAt) aim(t, b, null, life(3600)) }
            Mode.CONTROL -> { tube(t, b); if (targets.isEmpty() && t >= nextAt) { go = if (go > 0) -1 else 1; val hip = b.hips!!
                targets += Target(ids++, Pt((hip.x + go * b.torso * (1.5f + .06f * min(level, 6))).coerceIn(.06f, ratio - .06f), hip.y + b.torso * .1f), b.torso * .2f, t, life(5000), Tint.CYAN, tube = true) } }
            Mode.CROSS -> cross(t, b, beat)
            Mode.HESITATE -> hesitate(t, b, beat)
            Mode.RHYTHM -> if (beat != null) { score++; hits++; streak++; best = max(best, streak); grow(40) } else if (drib.since(t) > 900) streak = 0
            Mode.SLIDE -> slide(b)
            Mode.SPLIT -> split(t, b)
            Mode.HURDLE -> hurdle(t, b)
            Mode.JUMP -> jump(b)
            Mode.MATH -> math(t, b)
            Mode.SPELL -> spell(t, b)
            Mode.CATCH, Mode.SURVIVE -> { grab(t, b); rain(t, b) }
            Mode.RAIN -> { grab(t, b, drib.hand?.other); rain(t, b) }
            Mode.COLORS -> { grab(t, b); rain(t, b) }
            Mode.SLICE -> { grab(t, b); toss(t, b) }
            Mode.DODGE -> { grab(t, b); dodge(t, b) }
            Mode.BOUNCE -> { grab(t, b); bounce(t, b) }
            Mode.SUMS -> sums(t, b)
            Mode.MIX -> Unit
        }
        expire(t); return ev.toList()
    }

    // ---------------------------------------------------------------- alvos

    private fun free() = (drib.hand ?: Hand.R).other
    private fun life(ms: Long) = (ms * (1f - .07f * min(level - 1, 7))).toLong()
    private fun size(b: Pose) = max(.05f, b.torso * (.3f - .015f * min(level - 1, 6)))
    private fun dribbling(t: Long) = drib.since(t) < 1300

    /** Um alvo novo a cada 2 dribles; parado, só de 2,4 em 2,4 segundos. */
    private inline fun spawn(t: Long, most: Int, make: () -> Unit) {
        if (targets.size >= most || t < nextAt) return
        if (beats >= 2 || t >= nextAt + 2400) { beats = 0; make() }
    }
    private fun aim(t: Long, b: Pose, h: Hand?, life: Long, tint: Tint = Tint.LIME) { targets += Target(ids++, place(b, h), size(b), t, life, tint, h) }

    private fun place(b: Pose, h: Hand?): Pt {
        val s = b.shoulders!!; val old = lastAt; var p = s
        for (k in 0 until 24) {
            val g = h?.sign ?: if (rnd.nextBoolean()) 1f else -1f
            p = Pt((s.x + g * b.torso * (.75f + rnd.nextFloat() * .65f)).coerceIn(.08f, ratio - .08f), (s.y + b.torso * (-.5f + rnd.nextFloat() * 1.15f)).coerceIn(.14f, .86f))
            val clear = targets.none { it.at.to(p) < b.torso * .75f } && Hand.entries.none { b.hand(it)?.let { q -> q.to(p) < b.torso * .45f } == true }
            if (clear && (old == null || old.to(p) > b.torso * .4f)) break
        }
        lastAt = p; return p
    }
    private var lastAt: Pt? = null

    // Cada mão é acompanhada em relação ao corpo: tocar é levar a mão até o objeto, não andar com o braço solto por cima dele.
    private class Arm(val t: Long, val rel: Pt, val at: Pt)
    private val arms = Hand.entries.associateWith { ArrayDeque<Arm>() }
    private fun watch(t: Long, b: Pose) { for ((h, l) in arms) { val p = b.hand(h); if (p == null || !b.handSure(h)) { l.clear(); continue }
        l.addLast(Arm(t, Pt(p.x - b.shoulders!!.x, p.y - b.shoulders.y), p)); while (t - l.first().t > 550) l.removeFirst() } }
    private fun active(h: Hand, b: Pose): Boolean { val l = arms.getValue(h); val p = l.lastOrNull()?.rel ?: return false; return l.any { it.rel.to(p) > .2f * b.torso } }

    /** Mão que está encostando no objeto agora. Cotovelo, antebraço e corpo não contam. */
    private fun reach(b: Pose, g: Target): Hand? = Hand.entries.filter { g.hand == null || it == g.hand }.firstOrNull { touches(b, g, it) }
    private fun touches(b: Pose, g: Target, h: Hand): Boolean {
        if (!b.handSure(h)) return false
        val p = b.hand(h) ?: return false; val near = g.r + b.torso * .09f; val before = arms.getValue(h).let { if (it.size > 1) it[it.size - 2].at else null }
        // Mão rápida pula de um lado ao outro do objeto entre dois quadros: vale o caminho todo.
        val d = if (before != null && g.moving && before.to(p) < b.torso * 1.6f) dist(g.at, before, p) else p.to(g.at)
        if (d > near) return false
        val e = b.elbow(h); return e == null || e.to(g.at) > min(d + .05f * b.torso, p.to(g.at)) || p.to(g.at) < g.r * .6f
    }
    private fun dist(p: Pt, a: Pt, b: Pt): Float { val x = b.x - a.x; val y = b.y - a.y; val l = x * x + y * y; val k = if (l < 1e-9f) 0f else (((p.x - a.x) * x + (p.y - a.y) * y) / l).coerceIn(0f, 1f); return p.to(Pt(a.x + k * x, a.y + k * y)) }

    private fun value(ms: Long, t: Long) = (if (ms < 750) 10 else if (ms < 1200) 8 else if (ms < 1900) 6 else 4).let { if (usesBall && !dribbling(t)) 2 else it }
    private fun win(t: Long, g: Target, pts: Int = value(t - g.born, t)) {
        targets.remove(g); hits++; streak++; best = max(best, streak); reactions += t - g.born
        val more = if (streak >= 10) 2 else if (streak >= 5) 1 else 0
        score += pts + more; ev += Ev.Hit(g.at, pts + more, g.tint); nextAt = t + 120; grow(8)
    }
    private fun lose(at: Pt, pts: Int) { streak = 0; score = max(0f, score - pts); ev += Ev.Bad(at, -pts) }
    private fun grow(every: Int) { val n = 1 + hits / every; if (n > level) { level = n; ev += Ev.Level(n) } }
    private fun touch(t: Long, b: Pose) { targets.firstOrNull { g -> reach(b, g)?.let { active(it, b) } == true }?.let { win(t, it) } }
    private fun expire(t: Long) { for (g in targets.filter { it.moving && (it.at.y > 1f + it.r || it.at.x < -.2f || it.at.x > ratio + .2f) }) fallen(t, g)
        targets.filter { t - it.born > it.life }.forEach { targets.remove(it); streak = 0; ev += Ev.Gone(it.at); nextAt = t + 200 } }

    private fun tube(t: Long, b: Pose) { val g = targets.firstOrNull() ?: return; val d = if (g.at.x > b.hips!!.x) 1 else -1
        // Vale a mão com a bola: até meio tronco além da mão é a bola chegando no tubo.
        if (Hand.entries.any { h -> b.hand(h)?.let { d * (it.x + d * b.torso * .12f - g.at.x) > -g.r && it.y > b.shoulders!!.y && b.handSure(h) && active(h, b) } == true }) win(t, g) }

    private fun cross(t: Long, b: Pose, beat: Hand?) {
        if (boost) {
            if (t > boostEnd) { boost = false; nextAt = t + 300; beats = 0 }
            else if (beat != null) { if (lastCross != null && beat != lastCross) { val h = b.hand(beat) ?: b.hips!!; score += 3; streak++; best = max(best, streak); ev += Ev.Hit(h, 3, Tint.CYAN) }; lastCross = beat }
            return
        }
        val n = hits; touch(t, b)
        if (hits > n) { boost = true; boostEnd = t + 3500; lastCross = drib.hand; ev += Ev.Say("Crossover!"); return }
        spawn(t, 1) { aim(t, b, free(), life(4500), Tint.CYAN) }
    }

    private fun hesitate(t: Long, b: Pose, beat: Hand?) {
        val g = targets.firstOrNull()
        if (g == null) { spawn(t, 1) { aim(t, b, free(), 9000, Tint.RED) }; return }
        if (beat != null && ++g.beats % 2 == 0) g.tint = when (g.tint) { Tint.RED -> Tint.AMBER; Tint.AMBER -> Tint.GREEN; else -> Tint.RED }
        if (reach(b, g)?.let { g.inside >= 0 || active(it, b) } != true) { g.inside = -1; return }
        if (g.tint == Tint.GREEN) win(t, g, 10)
        else { if (g.inside < 0) g.inside = t else if (t - g.inside > 350) { targets.remove(g); nextAt = t + 500; beats = 0; lose(g.at, 2) } }
    }

    private fun math(t: Long, b: Pose) {
        if (targets.isEmpty()) { if (t < nextAt) return
            choices(t, b, question().map { "$it" to (it == answer) }, 9000); return }
        press(t, b)?.let { g -> if (g.right) { win(t, g, if (t - g.born < 1800) 10 else if (t - g.born < 3200) 8 else 5) } else lose(g.at, 3); targets.clear(); prompt = ""; nextAt = t + 450 }
        if (targets.isEmpty()) return; if (t - targets[0].born >= targets[0].life) prompt = ""
    }
    /** Sorteia uma conta e devolve a resposta certa misturada com duas erradas. */
    private fun question(): List<Int> {
            val k = if (level >= 3 && rnd.nextInt(3) == 0) 2 else rnd.nextInt(2); var p = 2 + rnd.nextInt(6 + 3 * level); var q = 1 + rnd.nextInt(5 + 2 * level)
            if (k == 2) { p = 2 + rnd.nextInt(7); q = 2 + rnd.nextInt(7) }; if (k == 1 && q > p) { val z = p; p = q; q = z }
            answer = when (k) { 0 -> p + q; 1 -> p - q; else -> p * q }; prompt = "$p ${when (k) { 0 -> "+"; 1 -> "−"; else -> "×" }} $q"
            val o = HashSet<Int>(); while (o.size < 2) { val z = answer + (if (rnd.nextBoolean()) 1 else -1) * (1 + rnd.nextInt(4)); if (z >= 0 && z != answer) o += z }
            return (o + answer).shuffled(rnd) }
    private fun spell(t: Long, b: Pose) {
        if (word.isEmpty() || letter >= word.length) { if (t < nextAt) return; word = WORDS[rnd.nextInt(WORDS.size)]; letter = 0; targets.clear() }
        prompt = word
        if (targets.isEmpty()) { if (t < nextAt) return; val c = word[letter]; val o = HashSet<Char>(); while (o.size < 2) { val z = LETTERS[rnd.nextInt(LETTERS.length)]; if (z != c) o += z }
            if (letter == 0) ev += Ev.Say(word.lowercase())
            choices(t, b, (o + c).shuffled(rnd).map { "$it" to (it == c) }, 7000); return }
        press(t, b)?.let { g -> if (g.right) { win(t, g, 5); letter++; if (letter == word.length) { score += 10; ev += Ev.Hit(b.shoulders!!, 10, Tint.CYAN); nextAt = t + 900 } else nextAt = t + 250 } else { lose(g.at, 2); nextAt = t + 400 }; targets.clear() }
    }
    /** Três respostas: uma de cada lado e uma acima da cabeça. */
    private fun choices(t: Long, b: Pose, l: List<Pair<String, Boolean>>, life: Long) { val s = b.shoulders!!; val d = b.torso
        val spots = listOf(Pt(s.x - d * 1.25f, s.y + d * .1f), Pt(s.x, s.y - d * 1.2f), Pt(s.x + d * 1.25f, s.y + d * .1f))
        l.forEachIndexed { i, (txt, ok) -> val p = spots[i]; targets += Target(ids++, Pt(p.x.coerceIn(.1f, ratio - .1f), p.y.coerceIn(.2f, .85f)), max(.06f, d * .3f), t, life, if (i == 0) Tint.CYAN else if (i == 1) Tint.WHITE else Tint.LIME, label = txt, right = ok) } }
    /** Resposta só vale se a mão ficar um instante, para não contar quando passa por cima. */
    private fun press(t: Long, b: Pose): Target? { for (g in targets) { val h = reach(b, g); if (h == null) g.inside = -1 else if (g.inside < 0) { if (active(h, b)) g.inside = t } else if (t - g.inside > 130) return g }; return null }

    // ---------------------------------------------------------------- objetos em movimento

    private var wave = 0; private var lastGrab = -5000L
    private fun hurry() = 1f + .13f * min(level - 1, 9)
    /** Um lugar que dá para alcançar com um passo, dentro da imagem. */
    private fun column(b: Pose, wide: Float = 2.2f): Float { var x = b.shoulders!!.x
        for (k in 0 until 12) { x = (b.shoulders.x + (rnd.nextFloat() * 2 - 1) * wide * b.torso).coerceIn(.09f, ratio - .09f); if (targets.none { abs(it.at.x - x) < b.torso * .5f && it.at.y < .35f }) break }; return x }
    private fun bulk(b: Pose) = max(.048f, b.torso * .24f)
    private fun danger() = if (level >= 2) .1f + .02f * min(level, 6) else 0f

    /** Cai do alto, cada um com a sua velocidade. */
    private fun rain(t: Long, b: Pose) {
        if (t < nextAt || targets.size >= 7) return
        val easy = mode == Mode.RAIN; val k = rnd.nextFloat(); val star = k > .9f; val bomb = !star && k < danger() && !easy
        val speed = (.24f + .24f * rnd.nextFloat()) * hurry() * (if (star) 1.5f else if (easy) .8f else 1f)
        val hand = if (mode == Mode.COLORS && !bomb) Hand.entries[rnd.nextInt(2)] else null
        // Na cor da mão, o objeto cai do lado dela para o braço não cruzar o corpo.
        val x = if (hand != null) (b.shoulders!!.x + hand.sign * b.torso * (.35f + rnd.nextFloat() * 1.3f)).coerceIn(.09f, ratio - .09f) else column(b, if (easy) 1.5f else 2.2f)
        val r = bulk(b) * if (star) .85f else 1f
        targets += Target(ids++, Pt(x, -r), r, t, 30_000, if (hand == Hand.L) Tint.CYAN else if (hand == Hand.R) Tint.LIME else if (star) Tint.AMBER else Tint.WHITE, thing = if (bomb) Thing.BOMB else if (star) Thing.STAR else if (hand != null) Thing.DOT else Thing.BALL, v = Pt(0f, speed), g = .1f * hurry(), label = hand?.let { if (it == Hand.L) "E" else "D" }.orEmpty())
        nextAt = t + ((if (easy) 1500 else 950) / hurry() * (.7f + .6f * rnd.nextFloat())).toLong()
    }

    /** Sobe de baixo em arco, em grupos, para cortar no ar. */
    private fun toss(t: Long, b: Pose) {
        if (t < nextAt || targets.size >= 7) return
        wave++; val n = 1 + rnd.nextInt(min(4, 1 + level)); val r = bulk(b) * 1.05f; val g = 1.05f * hurry()
        for (i in 0 until n) { val bomb = n > 1 && i == 0 && rnd.nextFloat() < danger() * 1.6f; val star = !bomb && rnd.nextFloat() < .12f
            val x = column(b, 2.4f); val top = .62f + .28f * rnd.nextFloat(); val away = if (x < b.shoulders!!.x) 1 else -1
            targets += Target(ids++, Pt(x, 1f + r * (.2f + .7f * i)), r, t, 30_000, if (star) Tint.AMBER else Tint.WHITE, thing = if (bomb) Thing.BOMB else if (star) Thing.STAR else Thing.BALL, v = Pt(away * .12f * rnd.nextFloat(), -kotlin.math.sqrt(2 * g * top)), g = g) }
        nextAt = t + (2100 / hurry()).toLong()
    }

    /** Blocos caem em cima do jogador: o corpo sai de baixo e a mão pega as estrelas. */
    private fun dodge(t: Long, b: Pose) {
        val parts = listOfNotNull(b[0], b.shoulders, b.hips, b[11], b[12])
        for (g in targets) if (g.thing == Thing.BLOCK && !g.hurt && parts.any { it.to(g.at) < g.r + b.torso * .12f }) { g.hurt = true; lose(g.at, 5) }
        if (t < nextAt || targets.size >= 5) return
        val star = rnd.nextInt(3) == 0; val r = if (star) bulk(b) * .9f else b.torso * .36f
        val x = if (star) column(b, 1.6f) else (b.hips!!.x + (rnd.nextFloat() - .5f) * .5f * b.torso).coerceIn(r, ratio - r)
        targets += Target(ids++, Pt(x, -r), r, t, 30_000, if (star) Tint.AMBER else Tint.RED, thing = if (star) Thing.STAR else Thing.BLOCK, v = Pt(0f, (.34f + .14f * rnd.nextFloat()) * hurry()), g = .12f)
        nextAt = t + (1500 / hurry()).toLong()
    }

    /** Bolas que quicam nas bordas e fogem. */
    private fun bounce(t: Long, b: Pose) {
        for (g in targets) { if (g.at.x < g.r && g.v.x < 0 || g.at.x > ratio - g.r && g.v.x > 0) g.v = Pt(-g.v.x, g.v.y); if (g.at.y < g.r && g.v.y < 0 || g.at.y > .84f && g.v.y > 0) g.v = Pt(g.v.x, -g.v.y) }
        if (targets.size >= min(4, 1 + (level + 1) / 2) || t < nextAt) return
        val a = rnd.nextFloat() * 6.28f; val s = (.2f + .1f * rnd.nextFloat()) * hurry(); val r = bulk(b)
        targets += Target(ids++, Pt(if (b.shoulders!!.x > ratio / 2) r * 1.2f else ratio - r * 1.2f, .2f + .3f * rnd.nextFloat()), r, t, 9000, Tint.CYAN, thing = if (rnd.nextInt(7) == 0) Thing.STAR else Thing.BALL, v = Pt(s * kotlin.math.cos(a), s * kotlin.math.sin(a)))
        nextAt = t + 500
    }

    /** A resposta certa cai junto com duas erradas. */
    private fun sums(t: Long, b: Pose) {
        if (targets.isEmpty()) { prompt = ""; if (t < nextAt) return; val o = question(); val s = b.shoulders!!
            o.forEachIndexed { i, v -> targets += Target(ids++, Pt((s.x + (i - 1) * b.torso * 1.15f).coerceIn(.1f + i * .02f, ratio - .1f - (2 - i) * .02f), -.1f - rnd.nextFloat() * .12f), max(.058f, b.torso * .28f), t, 30_000, listOf(Tint.CYAN, Tint.WHITE, Tint.LIME)[i], label = "$v", right = v == answer, v = Pt(0f, (.17f + .05f * rnd.nextFloat()) * hurry()), g = .02f) }; return }
        val g = targets.firstOrNull { x -> x.at.y > .04f && reach(b, x)?.let { active(it, b) } == true } ?: return
        if (g.right) { win(t, g, if (g.at.y < .4f) 10 else if (g.at.y < .65f) 8 else 5) } else lose(g.at, 3)
        targets.clear(); prompt = ""; nextAt = t + 500
    }

    private fun grab(t: Long, b: Pose, only: Hand? = null) {
        for (g in targets.toList()) { if (g.thing == Thing.BLOCK || g.at.y < 0f) continue
            val h = Hand.entries.firstOrNull { (only == null || it == only) && touches(b, g, it) && active(it, b) } ?: continue
            if (g.thing == Thing.BOMB) { targets.remove(g); lose(g.at, 5); if (lives > 0) lives--; continue }
            if (mode == Mode.COLORS && g.label.isNotEmpty() && (g.label == "E") != (h == Hand.L)) { targets.remove(g); lose(g.at, 3); continue }
            // Pegar no alto e em sequência vale mais.
            var pts = if (g.thing == Thing.STAR) 15 else if (g.at.y < .35f) 8 else if (g.at.y < .65f) 6 else 4
            if (mode == Mode.SLICE && t - lastGrab < 450) pts += 4; if (mode == Mode.RAIN && !dribbling(t)) pts = 2
            lastGrab = t; val n = nextAt; win(t, g, pts); nextAt = n }
    }
    private fun fallen(t: Long, g: Target) {
        targets.remove(g)
        when (g.thing) { Thing.BOMB, Thing.STAR -> Unit
            Thing.BLOCK -> if (!g.hurt) { hits++; streak++; best = max(best, streak); score += 3; ev += Ev.Hit(Pt(g.at.x, .93f), 3, Tint.LIME); grow(8) }
            else -> if (g.right) { missed++; streak = 0; ev += Ev.Gone(Pt(g.at.x, .93f)); if (lives > 0) lives--; if (mode == Mode.SUMS) { targets.clear(); nextAt = t + 500 } } }
    }

    // ---------------------------------------------------------------- pernas

    private fun slide(b: Pose) { val x = b.hips!!.x / ratio; val s = if (x < .3f) -1 else if (x > .7f) 1 else 0
        if (s != 0 && s != side) { if (side != 0) { hits++; streak++; best = max(best, streak); score++; ev += Ev.Hit(Pt(b.hips.x, b.hips.y), 1, Tint.LIME) }; side = s } }

    private fun split(t: Long, b: Pose) { val x = b.hips!!.x / ratio
        if (go == 0) { if (abs(x - .5f) < .13f) { if (nextAt < t - 5000 || prompt != "") { nextAt = t + 600 + rnd.nextInt(1400); prompt = "" } else if (t >= nextAt) { go = if (rnd.nextInt(4) == 0) lastSide.let { if (it == 0) 1 else it } else if (lastSide >= 0) -1 else 1; lastSide = go; side = go; born = t } } else { prompt = "CENTRO"; side = 0 }; return }
        if ((go < 0 && x < .32f) || (go > 0 && x > .68f)) { val ms = t - born; val pts = if (ms < 700) 10 else if (ms < 1000) 8 else if (ms < 1500) 6 else 4
            hits++; streak++; best = max(best, streak); reactions += ms; score += pts; ev += Ev.Hit(b.hips, pts, Tint.LIME); grow(8); go = 0; side = 0; prompt = "CENTRO" }
        else if ((go > 0 && x < .32f) || (go < 0 && x > .68f) || t - born > 3000) { lose(b.hips, 2); go = 0; side = 0; prompt = "CENTRO" } }
    private var born = 0L

    private var liftL = -10_000L; private var liftR = -10_000L; private var zone = -1
    private fun hurdle(t: Long, b: Pose) {
        val l = b[27] ?: return; val r = b[28] ?: return; val low = max(l.y, r.y)
        if (floor == 0f) { floor = low; hurdles = listOf(.36f * ratio, .64f * ratio) } else if (low > floor) floor += .3f * (low - floor) else if (floor - low < b.torso * .08f) floor += .05f * (low - floor)
        val up = b.torso * .22f; if (floor - l.y > up) liftL = t; if (floor - r.y > up) liftR = t
        val z = hurdles.count { b.hips!!.x > it }
        if (zone < 0) zone = z
        if (z != zone) { val at = Pt(hurdles[max(z, zone) - 1], floor - b.torso * .2f); zone = z
            if (t - max(liftL, liftR) < 500) { hits++; streak++; best = max(best, streak); score += 5; ev += Ev.Hit(at, 5, Tint.LIME); grow(10) } else lose(at, 2) }
    }

    private var ground = 0f; private var tall = 0f; private var still = 0; private var air = 0f; private var flying = false
    private fun jump(b: Pose) {
        val foot = b.feet?.y ?: return; val head = b[0]?.y ?: return
        if (!flying) { if (abs(foot - ground) < .012f) still++ else still = 0; ground += .2f * (foot - ground); if (still > 8) tall = foot - head }
        if (tall <= 0f) return
        // Do tornozelo ao nariz vai cerca de 87% da altura da pessoa.
        val cm = (ground - foot) / tall * heightCm * .87f
        if (!flying && cm > 8f && still == 0) { flying = true; air = cm }
        else if (flying) { air = max(air, cm); if (cm < 4f) { flying = false; still = 0; if (air in 10f..120f) { jumps = jumps + air; hits++; score = max(score, air); ev += Ev.Jump(air) } } }
    }

    companion object {
        private val MIXED = listOf(Mode.SINGLE, Mode.CONTROL, Mode.DOUBLE, Mode.HESITATE, Mode.CROSS)
        val NO_BALL = setOf(Mode.REACT, Mode.SLIDE, Mode.SPLIT, Mode.HURDLE, Mode.JUMP, Mode.MATH, Mode.SPELL, Mode.CATCH, Mode.SURVIVE, Mode.COLORS, Mode.SLICE, Mode.DODGE, Mode.BOUNCE, Mode.SUMS)
        val NAMES = mapOf(Mode.SINGLE to "Alvo único", Mode.DOUBLE to "Alvo duplo", Mode.CONTROL to "Controle de bola", Mode.CROSS to "Crossover", Mode.HESITATE to "Hesitação")
        private val WORDS = listOf("BOLA", "ARO", "CESTA", "PASSE", "DRIBLE", "TIME", "JOGO", "QUADRA", "REDE", "ATAQUE", "DEFESA", "TREINO"); private const val LETTERS = "ABCDEFGIJLMNOPQRSTUV"
    }
}
