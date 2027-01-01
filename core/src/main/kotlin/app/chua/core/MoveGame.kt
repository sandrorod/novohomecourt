package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class Mode { SINGLE, DOUBLE, CONTROL, CROSS, HESITATE, MIX, RHYTHM, REACT, SLIDE, SPLIT, HURDLE, JUMP, MATH, SPELL, CATCH, SURVIVE, RAIN, COLORS, SLICE, DODGE, BOUNCE, SUMS,
    JACKS, KNEES, QUICK, SQUATJUMP, BURPEE, SHUTTLE, SHADOW, FOUR, LASER, SKATER, REBOUND, CORNERS, CIRCUIT, BURST, LEVELS, HEIGHTS,
    SITUP, BICYCLE, VUP, CLIMBER, PLANK, CORE, PUSHUP,
    PARITY, COUNT, SEQUENCE, STROOP, MEMORY, BRAIN, STARTER, BASIC, SHOW }
/** Um trecho de "Ritmo em três alturas": a mão, a altura (0 baixo, 1 cintura, 2 acima), se é descanso e quantos segundos faltam. */
data class Part(val hand: Hand, val height: Int, val rest: Boolean, val left: Int) {
    val name get() = (if (hand == Hand.R) "Mão direita, " else "Mão esquerda, ") + listOf("baixo", "na cintura", "acima da cintura")[height] }
/** O que foi feito num exercício. Num circuito, um para cada exercício. */
class Lap(val mode: Mode) { var hits = 0; internal set
    var wrong = 0; internal set
    var score = 0f; internal set
    /** Mais certas seguidas. */ var best = 0; internal set
    /** Quanto durou, em ms. */ var ms = 0L; internal set
    val faults = LinkedHashMap<Fix, Int>()
    /** O que mais atrapalhou. */ val tip get() = faults.maxByOrNull { it.value }?.key
    var run = 0; internal set }
/** O que é o objeto: alvo parado, bola, estrela que vale mais, bomba que não se toca, bloco de que o corpo desvia. */
enum class Thing { DOT, BALL, STAR, BOMB, BLOCK }
enum class Tint { LIME, CYAN, RED, AMBER, GREEN, WHITE }

/** Alvo na tela. [hand] = só vale com essa mão; [tube] = barra vertical na lateral. */
class Target(val id: Int, at: Pt, val r: Float, val born: Long, val life: Long, var tint: Tint, val hand: Hand? = null, val label: String = "", right: Boolean = true, val tube: Boolean = false,
             val thing: Thing = Thing.DOT, v: Pt = Pt(0f, 0f), /** Peso: quanto a velocidade para baixo cresce por segundo. */ private val g: Float = 0f) {
    internal var inside = -1L; internal var beats = 0; internal var hurt = false
    /** A resposta certa do momento; na memória, muda a cada toque. */ var right = right; internal set
    var at = at; internal set
    internal var v = v; private var last = born
    val moving = v.x != 0f || v.y != 0f || g != 0f
    /** Lugar num instante qualquer, para a tela desenhar liso entre um quadro e outro da câmera. */
    fun pos(t: Long): Pt { if (!moving) return at; val s = ((t - last) / 1000f).coerceIn(-.3f, .5f); return Pt(at.x + v.x * s, at.y + v.y * s + g * s * s / 2) }
    internal fun advance(t: Long) { if (!moving) return; val p = pos(t); val s = (t - last) / 1000f; at = p; v = Pt(v.x, v.y + g * s); last = t }
    fun age(t: Long) = ((t - born).toFloat() / life).coerceIn(0f, 1f)
}
sealed interface Ev {
    class Hit(val at: Pt, val points: Int, val tint: Tint, /** Nome do movimento, quando ele tem um. */ val name: String = "") : Ev
    class Bad(val at: Pt, val points: Int) : Ev
    class Gone(val at: Pt) : Ev
    /** Tentou e não valeu: [fix] é o que corrigir. */
    class Miss(val at: Pt, val fix: Fix) : Ev
    class Bounce(val hand: Hand) : Ev
    class Level(val n: Int) : Ev
    class Jump(val cm: Float) : Ev
    class Say(val text: String) : Ev
    /** Só para a voz: o ritmo do movimento (sobe, desce, salta) e as correções de postura. */
    class Cue(val text: String) : Ev
}

/**
 * Regras dos desafios de corpo. Só recebe o corpo e o relógio e devolve o que aconteceu,
 * então dá para testar sem câmera. Driblar mais rápido faz aparecer mais alvos e tocar
 * mais rápido vale mais; sem drible os alvos ainda vêm, devagar e valendo pouco.
 */
class MoveGame(val mode: Mode, /** Largura / altura da imagem; muda se o celular girar. */ ratio: Float, private val heightCm: Int = 170, seed: Int = Random.nextInt(), /** Show de drible: o rosto de quem olha para a frente, medido na contagem. */ level: Float? = null, /** Tempo do Show de drible, em segundos. */ seconds: Int = 30) {
    /** As regras do Show de drible, só nesse modo. */ val show = if (mode == Mode.SHOW) Show(level, seconds * 1000L) else null
    var ratio = ratio; set(v) { if (kotlin.math.abs(v - field) > .05f) { field = v; targets.clear(); hurdles = listOf(); floor = 0f; arms.values.forEach { it.clear() }; lastAt = null; legs.reset(); ground.reset(); beam = null; zone = -1; passed = null
        spots = emptyList(); order = emptyList(); flash = null; held = null; if (current == Mode.MEMORY) prompt = "" } }
    val legs: Legs = Legs(); val ground = Floor(); var beam: Beam? = null; private set
    /** Ordem do momento nos treinos de corpo inteiro. */ var cue: Cue? = null; private set
    /** Lugar da sombra que se persegue, em x, e se o corpo está sobre ela. */ var guide: Float? = null; private set
    var onGuide = false; private set
    private val rnd = Random(seed); private val drib = DribbleCounter(if (mode == Mode.HEIGHTS) .2f else .45f)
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
    val current get() = when (mode) { Mode.MIX -> MIXED[turn % MIXED.size]; Mode.CIRCUIT -> ROUND[turn % ROUND.size]; Mode.CORE -> ABS[turn % ABS.size]; Mode.BRAIN -> MINDS[turn % MINDS.size]; Mode.STARTER -> EASY[turn % EASY.size]; Mode.BASIC -> BASICS[turn % BASICS.size]; else -> mode }
    private val reactions = ArrayList<Long>()
    val reaction: Int? get() = if (reactions.isEmpty()) null else reactions.average().toInt()

    /** Um resultado por exercício, na ordem em que apareceram. */
    val laps = ArrayList<Lap>()
    val lap get() = laps.firstOrNull { it.mode == current } ?: Lap(current).also { laps += it }
    /** O que corrigir agora, para a tela; nulo quando está certo. */ var fix: Fix? = null; private set
    private var fixedAt = -9_000L; private var missedAt = -9_000L; private var lastT = -1L
    /** Conferem o movimento inteiro: só contam o exercício pedido. */ private var moves: Moves? = null

    private val ev = ArrayList<Ev>(); private var ids = 0; private var t0 = -1L; private var turn = 0
    private var beats = 0; private var nextAt = 0L; private var lastCross: Hand? = null; private var boostEnd = 0L
    private var answer = 0; private var word = ""; private var letter = 0; private var go = 0; private var lastSide = 0

    val usesBall get() = mode !in NO_BALL

    fun step(t: Long, b: Pose?, ball: Boolean): List<Ev> { val h = hits; val p = score; val l = advance(t, b, ball); val q = lap; val wrong = l.count { it is Ev.Bad || it is Ev.Miss }
        if (lastT >= 0) q.ms += (t - lastT).coerceIn(0, 1_000); lastT = t
        if (wrong > 0) { q.wrong += wrong; q.run = 0 }; if (hits > h) { q.hits += hits - h; q.run += hits - h; q.best = max(q.best, q.run) }; q.score += score - p
        for (e in l) if (e is Ev.Miss) { q.faults[e.fix] = (q.faults[e.fix] ?: 0) + 1; fix = e.fix; fixedAt = t }
        if (hits > h || t - fixedAt > 1_800) fix = null; return l }
    private fun advance(t: Long, b: Pose?, ball: Boolean): List<Ev> {
        ev.clear(); if (t0 < 0) { t0 = t; nextAt = t + 400 }
        if (mode in SPAN) { if (t == t0) ev += Ev.Say(NAMES.getValue(current)); val n = ((t - t0) / SPAN.getValue(mode)).toInt(); if (n != turn) { turn = n; targets.clear(); boost = false; fresh(); nextAt = t + 900; beats = 0; ev += Ev.Say(NAMES.getValue(current)) } }
        if (mode == Mode.HEIGHTS) clockwork(t)
        targets.forEach { it.advance(t) }
        if (b == null || !b.ok || !same(t, b)) { if (t - goodAt > away) half(); expire(t); return ev.toList() }
        if (t - goodAt > away) half(); goodAt = t
        watch(t, b); legs.step(t, b); if (current in FLOOR) ground.step(b)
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
            Mode.JUMP -> jump(t, b)
            Mode.MATH -> math(t, b)
            Mode.SPELL -> spell(t, b)
            Mode.CATCH, Mode.SURVIVE -> { grab(t, b); rain(t, b) }
            Mode.RAIN -> { grab(t, b, drib.hand?.other); rain(t, b) }
            Mode.COLORS -> { grab(t, b); rain(t, b) }
            Mode.SLICE -> { grab(t, b); toss(t, b) }
            Mode.DODGE -> { grab(t, b); dodge(t, b) }
            Mode.BOUNCE -> { grab(t, b); bounce(t, b) }
            Mode.SUMS -> sums(t, b)
            Mode.JACKS, Mode.KNEES, Mode.QUICK -> strict(t, b)
            Mode.SQUATJUMP -> squatJump(t, b)
            Mode.BURPEE -> burpee(t, b)
            Mode.SHUTTLE -> shuttle(t, b)
            Mode.CORNERS -> corners(t, b)
            Mode.SHADOW -> shadow(t, b)
            Mode.FOUR -> four(t, b)
            Mode.LASER -> laser(t, b)
            Mode.SKATER -> skater(t, b)
            Mode.REBOUND -> rebound(t, b)
            Mode.BURST -> burst(t, b, beat)
            Mode.LEVELS -> levels(t, b, beat)
            Mode.HEIGHTS -> heights(t, b, beat)
            Mode.SITUP -> situp(t, b)
            Mode.VUP -> vup(t, b)
            Mode.BICYCLE -> if (ground.down && ground.rise < .8f) pedal(t, b) else prompt = "DEITE"
            Mode.CLIMBER -> if (ground.plank) pedal(t, b) else prompt = "APOIE AS MÃOS"
            Mode.PLANK -> plank(t, b)
            Mode.PUSHUP -> pushup(t, b)
            Mode.PARITY -> parity(t, b)
            Mode.COUNT -> count(t, b, beat)
            Mode.SEQUENCE -> sequence(t, b)
            Mode.STROOP -> stroop(t, b)
            Mode.MEMORY -> memory(t, b)
            Mode.SHOW -> show(t, b, beat)
            Mode.MIX, Mode.CIRCUIT, Mode.CORE, Mode.BRAIN, Mode.STARTER, Mode.BASIC -> Unit
        }
        talk(t); expire(t); return ev.toList()
    }

    // ---------------------------------------------------------------- é o mesmo jogador?

    /** Com as mãos no chão, de frente, o tronco some da imagem por um instante: no burpee isso não é sair de cena. */ private val away get() = if (current == Mode.BURPEE) 2_500L else 900L
    private var goodAt = 0L; private var who: Pose? = null; private var oddAt = -1L
    /** O detector às vezes pula para outra pessoa ou erra o corpo todo num quadro: isso não é movimento e não pode contar.
     *  Se o corpo novo ficar, em meio segundo ele passa a ser o jogador, sem herdar o movimento que estava pela metade. */
    private fun same(t: Long, b: Pose): Boolean {
        val o = who; val gap = t - goodAt
        if (o != null && gap < 900) { val h = o.hips!!.to(b.hips!!); val k = b.shoulders!!.to(o.shoulders!!); val s = max(o.torso, b.torso)
            // Gente correndo passa longe de 9 troncos por segundo; o tronco também não dobra de tamanho num quadro.
            val far = min(h, k) > s * (.7f + 9f * min(gap, 200) / 1000f); val grew = current != Mode.BURPEE && b.torso > o.torso * 1.9f
            if (far || grew) { if (oddAt < 0) oddAt = t; if (t - oddAt < 500) return false; half(); legs.reset(); ground.reset(); arms.values.forEach { it.clear() } } }
        oddAt = -1L; who = b; return true }
    /** Perdeu o jogador no meio de um movimento: o que ficou pela metade não vale. */
    private fun half() { if (current in REPS) { phase = 0; lifted = false; deep = 0f; dir = if (current == Mode.SHUTTLE) dir else 0; tip = 0f }; if (mode == Mode.JUMP) { flying = false; still = 0 }; side = if (current == Mode.SLIDE) 0 else side; liftL = -10_000L; liftR = -10_000L; passed = null }

    // ---------------------------------------------------------------- voz que acompanha o movimento

    private var spoken = ""; private var spokeAt = -9_999L
    /** A cada mudança de fase, a ordem do próximo movimento; correção de postura, no máximo a cada 2,5 s. */
    private fun talk(t: Long) {
        val word = when (current) { Mode.JACKS -> if (lap.hits < 3) (if (legs.handsUp) "fecha" else "abre") else ""; else -> VOICE[prompt] } ?: run { spoken = ""; return }
        if (word.isEmpty()) return
        val fix = word in FIXES; if (word == spoken && !(fix && t - spokeAt > 2500)) return
        if (t - spokeAt < if (fix) 2500 else 450) return
        spoken = word; spokeAt = t; ev += Ev.Cue(word) }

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
            // Longe do braço parado: pede um passo, um agachamento ou um salto. Sem a bola, mais ainda.
            val far = if (usesBall) 1.1f + rnd.nextFloat() * 1.2f else 1.6f + rnd.nextFloat() * 1.9f
            p = Pt((s.x + g * b.torso * far).coerceIn(.06f, ratio - .06f), (s.y + b.torso * if (usesBall) -.8f + rnd.nextFloat() * 1.9f else -1.6f + rnd.nextFloat() * 3.6f).coerceIn(.07f, .9f))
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
    // Só sai por baixo o que está descendo: o que é jogado de baixo para cima nasce abaixo da borda.
    private fun expire(t: Long) { for (g in targets.filter { it.moving && (it.at.y > 1f + it.r && it.v.y >= 0f || it.at.x < -.2f || it.at.x > ratio + .2f) }) fallen(t, g)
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
    /** Três respostas: uma em cada ponta da imagem, para correr até ela, e uma embaixo, para agachar. */
    private fun choices(t: Long, b: Pose, l: List<Pair<String, Boolean>>, life: Long) { val s = b.shoulders!!; val d = b.torso
        val side = min(ratio / 2 - .07f, d * 3.2f); val spots = listOf(Pt(ratio / 2 - side, s.y + d * .1f), Pt(s.x.coerceIn(ratio / 2 - side * .35f, ratio / 2 + side * .35f), s.y + d * 2.1f), Pt(ratio / 2 + side, s.y + d * .1f))
        l.forEachIndexed { i, (txt, ok) -> val p = spots[if (l.size == 2) i * 2 else i]; targets += Target(ids++, Pt(p.x.coerceIn(.1f, ratio - .1f), p.y.coerceIn(.2f, .88f)), max(.06f, d * .3f), t, life, if (i == 0) Tint.CYAN else if (i == 1) Tint.WHITE else Tint.LIME, label = txt, right = ok) } }
    /** Resposta só vale se a mão ficar um instante, para não contar quando passa por cima. */
    private fun press(t: Long, b: Pose): Target? { for (g in targets) { val h = reach(b, g); if (h == null) g.inside = -1 else if (g.inside < 0) { if (active(h, b)) g.inside = t } else if (t - g.inside > 130) return g }; return null }

    // ---------------------------------------------------------------- objetos em movimento

    private var wave = 0; private var lastGrab = -5000L
    private fun hurry() = 1f + .13f * min(level - 1, 9)
    /** Um lugar que dá para alcançar com um passo, dentro da imagem. */
    private fun column(b: Pose, wide: Float = 3.2f): Float { var x = b.shoulders!!.x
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
        val x = if (hand != null) (b.shoulders!!.x + hand.sign * b.torso * (.5f + rnd.nextFloat() * 1.9f)).coerceIn(.09f, ratio - .09f) else column(b, if (easy) 2.4f else 4f)
        val r = bulk(b) * if (star) .85f else 1f
        targets += Target(ids++, Pt(x, -r), r, t, 30_000, if (hand == Hand.L) Tint.CYAN else if (hand == Hand.R) Tint.LIME else if (star) Tint.AMBER else Tint.WHITE, thing = if (bomb) Thing.BOMB else if (star) Thing.STAR else if (hand != null) Thing.DOT else Thing.BALL, v = Pt(0f, speed), g = .1f * hurry(), label = hand?.let { if (it == Hand.L) "E" else "D" }.orEmpty())
        nextAt = t + ((if (easy) 1500 else 950) / hurry() * (.7f + .6f * rnd.nextFloat())).toLong()
    }

    /** Sobe de baixo em arco, em grupos, para cortar no ar. */
    private fun toss(t: Long, b: Pose) {
        if (t < nextAt || targets.size >= 7) return
        wave++; val n = 1 + rnd.nextInt(min(4, 1 + level)); val r = bulk(b) * 1.05f; val g = 1.05f * hurry()
        for (i in 0 until n) { val bomb = n > 1 && i == 0 && rnd.nextFloat() < danger() * 1.6f; val star = !bomb && rnd.nextFloat() < .12f
            val x = column(b, 4f); val top = .62f + .28f * rnd.nextFloat(); val away = if (x < b.shoulders!!.x) 1 else -1
            targets += Target(ids++, Pt(x, 1f + r * (.2f + .7f * i)), r, t, 30_000, if (star) Tint.AMBER else Tint.WHITE, thing = if (bomb) Thing.BOMB else if (star) Thing.STAR else Thing.BALL, v = Pt(away * .12f * rnd.nextFloat(), -kotlin.math.sqrt(2 * g * top)), g = g) }
        nextAt = t + (2100 / hurry()).toLong()
    }

    /** Blocos caem em cima do jogador: o corpo sai de baixo e a mão pega as estrelas. */
    private fun dodge(t: Long, b: Pose) {
        val parts = listOfNotNull(b[0], b.shoulders, b.hips, b[11], b[12])
        for (g in targets) if (g.thing == Thing.BLOCK && !g.hurt && parts.any { it.to(g.at) < g.r + b.torso * .12f }) { g.hurt = true; lose(g.at, 5) }
        if (t < nextAt || targets.size >= 5) return
        val star = rnd.nextInt(3) == 0; val r = if (star) bulk(b) * .9f else b.torso * .36f
        val x = if (star) column(b, 3.3f) else (b.hips!!.x + (rnd.nextFloat() - .5f) * .5f * b.torso).coerceIn(r, ratio - r)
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
            o.forEachIndexed { i, v -> targets += Target(ids++, Pt((s.x + (i - 1) * b.torso * 1.9f).coerceIn(.1f + i * .02f, ratio - .1f - (2 - i) * .02f), -.1f - rnd.nextFloat() * .12f), max(.058f, b.torso * .28f), t, 30_000, listOf(Tint.CYAN, Tint.WHITE, Tint.LIME)[i], label = "$v", right = v == answer, v = Pt(0f, (.17f + .05f * rnd.nextFloat()) * hurry()), g = .02f) }; return }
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

    /** Base baixa durante a travessia e sem cruzar os pés: correr em pé de um lado ao outro não conta. */
    private fun slide(b: Pose) { if (!legs.seen) return; val low = legs.depth > .08f; prompt = if (low) "" else "ABAIXE"
        val l = b[27]!!; val r = b[28]!!; way++; if (low) bent++; if (l.x > r.x + .12f * legs.size) crossed = true
        val x = b.hips!!.x / ratio; val s = if (x < .3f) -1 else if (x > .7f) 1 else 0
        if (s != 0 && s != side) { val ok = bent > way * .6f && !crossed; way = 0; bent = 0; crossed = false; if (side != 0 && !ok) { streak = 0; ev += Ev.Bad(b.hips, 0) } else if (side != 0) { hits++; streak++; best = max(best, streak); score++; ev += Ev.Hit(Pt(b.hips.x, b.hips.y), 1, Tint.LIME) }; side = s } }

    private var way = 0; private var bent = 0; private var crossed = false

    private fun split(t: Long, b: Pose) { val x = b.hips!!.x / ratio
        if (go == 0) { if (abs(x - .5f) < .13f) { if (nextAt < t - 5000 || prompt != "") { nextAt = t + 600 + rnd.nextInt(1400); prompt = "" } else if (t >= nextAt) { go = if (rnd.nextInt(4) == 0) lastSide.let { if (it == 0) 1 else it } else if (lastSide >= 0) -1 else 1; lastSide = go; side = go; born = t } } else { prompt = "CENTRO"; side = 0 }; return }
        if ((go < 0 && x < .32f) || (go > 0 && x > .68f)) { val ms = t - born; val pts = if (ms < 700) 10 else if (ms < 1000) 8 else if (ms < 1500) 6 else 4
            hits++; streak++; best = max(best, streak); reactions += ms; score += pts; ev += Ev.Hit(b.hips, pts, Tint.LIME); grow(8); go = 0; side = 0; prompt = "CENTRO" }
        else if ((go > 0 && x < .32f) || (go < 0 && x > .68f) || t - born > 3000) { lose(b.hips, 2); go = 0; side = 0; prompt = "CENTRO" } }
    private var born = 0L

    private var liftL = -10_000L; private var liftR = -10_000L; private var zone = -1; private var passed: Pair<Long, Pt>? = null
    private fun hurdle(t: Long, b: Pose) {
        val l = b[27] ?: return; val r = b[28] ?: return; val low = max(l.y, r.y)
        if (floor == 0f) { floor = low; hurdles = listOf(.36f * ratio, .64f * ratio) } else if (low > floor) floor += .3f * (low - floor) else if (floor - low < b.torso * .08f) floor += .05f * (low - floor)
        val up = b.torso * .26f; if (floor - l.y > up) liftL = t; if (floor - r.y > up) liftR = t
        val z = hurdles.count { b.hips!!.x > it }
        if (zone < 0) zone = z
        if (z != zone) { val at = Pt(hurdles[max(z, zone) - 1], floor - b.torso * .2f); zone = z
            passed?.let { lose(it.second, 2) }; passed = t to at }
        // Uma perna passa antes e a outra depois: a barreira só vale quando as duas subiram.
        passed?.let { (z0, at) -> if (min(liftL, liftR) > z0 - 700) { passed = null; hits++; streak++; best = max(best, streak); score += 5; ev += Ev.Hit(at, 5, Tint.LIME); grow(10) } else if (t - z0 > 600) { passed = null; lose(at, 2) } }
    }

    private var base = 0f; private var tall = 0f; private var still = 0; private var crown = 0f; private var top = 0f; private var air = 0f; private var flying = false; private var upAt = 0L
    private fun jump(t: Long, b: Pose) {
        val l = b[27]?.y ?: return; val r = b[28]?.y ?: return; val foot = max(l, r); val head = b[0]?.y ?: return
        // Recuar ou subir num degrau levanta os pés na imagem; no salto a cabeça sobe junto.
        if (!flying) { if (abs(foot - base) < .012f) still++ else still = 0; base += .2f * (foot - base); crown += .2f * (head - crown); if (still > 8) tall = foot - head }
        if (tall <= 0f) return
        // Do tornozelo ao nariz vai cerca de 87% da altura da pessoa.
        val cm = (base - foot) / tall * heightCm * .87f
        if (!flying && cm > 8f && still == 0) { flying = true; air = cm; upAt = t; top = head }
        // Ninguém fica 1,5 s no ar: deu um passo ou chegou perto da câmera. Recomeça a medir o chão.
        else if (flying && t - upAt > 1500) { flying = false; still = 0; base = foot }
        else if (flying) { air = max(air, cm); top = min(top, head); if (cm < 4f) { flying = false; still = 0; val rose = (crown - top) / tall * heightCm * .87f
            // O tempo no ar também tem que combinar com a altura.
            val sec = (t - upAt) / 1000f; val due = 2 * kotlin.math.sqrt(2 * air / 981f); if (air in 10f..120f && rose > .5f * air && sec in .35f * due - .05f..1.7f * due + .15f) { jumps = jumps + air; hits++; score = max(score, air); ev += Ev.Jump(air) } } }
    }

    // ---------------------------------------------------------------- corpo inteiro

    private var phase = 0; private var since = 0L; private var lastRep = -9000L; private var tip = 0f; private var dir = 0; private var lifted = false; private var deep = 0f
    private fun fresh() { phase = 0; since = 0; tip = 0f; dir = 0; lifted = false; deep = 0f; cue = null; beam = null; guide = null; prompt = ""; moves = null; fix = null; fell = 0f; zone = -1; side = 0; ink = null; flash = null; spots = emptyList(); order = emptyList(); need = 0 }
    private fun rep(t: Long, at: Pt, pts: Int, every: Int = 8, tint: Tint = Tint.LIME) { hits++; if (t - lastRep > 4000) streak = 0; streak++; best = max(best, streak); lastRep = t
        val more = if (streak >= 20) 2 else if (streak >= 10) 1 else 0; score += pts + more; ev += Ev.Hit(at, pts + more, tint); grow(every) }
    private fun fast(ms: Long) = if (ms < 900) 10 else if (ms < 1400) 8 else if (ms < 2100) 6 else 4
    private fun over(b: Pose) = Pt(b.shoulders!!.x, b.shoulders.y - .9f * b.torso)
    /** Meia largura que o corpo percorre de um lado ao outro, sem sair da imagem. */
    private fun reachX(d: Float) = min(ratio / 2 - .07f, d * 3.2f)

    /** Não valeu: avisa o motivo, no máximo uma vez a cada 1,2 s. */
    private fun miss(t: Long, at: Pt, f: Fix) { if (t - missedAt < 1_200) return; missedAt = t; streak = 0; ev += Ev.Miss(at, f) }
    private var fell = 0f

    /** Polichinelo, joelhos altos e pés rápidos: as regras de [Moves], que não aceitam um no lugar do outro. */
    private fun strict(t: Long, b: Pose) { val id = when (current) { Mode.JACKS -> "polichinelo"; Mode.KNEES -> "joelhos"; else -> "pes_rapidos" }
        val m = moves?.takeIf { it.id == id } ?: Moves(id).also { moves = it }; val was = m.bad; val n = m.step(t, b)
        repeat(n) { when (current) { Mode.JACKS -> rep(t, over(b), if (m.lastMs < 900) 5 else if (m.lastMs < 1300) 4 else 3)
            Mode.KNEES -> rep(t, b.hips!!, if (m.lastMs < 380) 3 else 2, 24); else -> rep(t, b.hips!!, if (m.lastMs < 380) 2 else 1, 24) } }
        if (m.bad > was) m.fix?.let { streak = 0; ev += Ev.Miss(over(b), it) }; prompt = m.fix?.text ?: "" }

    /** Agacha, salta com os dois pés e pousa: conta na hora em que os pés voltam ao chão. */
    /** Pôs a mão no chão e ainda não ficou em pé: isso é burpee. */ private var onFloor = false
    private fun squatJump(t: Long, b: Pose) { if (!legs.seen) return
        if (legs.flying) { if (phase == 1) phase = 2 } else { if (phase == 2) { if (legs.landed) rep(t, over(b), if (deep > .42f) 8 else 6); phase = 0; deep = 0f; missedAt = t }
            if (legs.hand < .28f) onFloor = true else if (legs.depth < .1f) onFloor = false
            if (onFloor) { phase = 0; deep = 0f; missedAt = t } else if (legs.depth > .28f) { phase = 1; deep = max(deep, legs.depth); since = t } else if (phase == 1 && t - since > 1200) { phase = 0; deep = 0f; if (legs.depth < .1f) miss(t, over(b), Fix.JUMP) } else if (phase == 0 && legs.landed) miss(t, over(b), Fix.DEEPER) }
        prompt = if (phase == 1) "SALTE" else "AGACHE" }

    /** Desce com as mãos no chão e termina saltando com os braços para cima. */
    private fun burpee(t: Long, b: Pose) { if (!legs.seen) return
        // Quadril baixo junto: encostar a mão no pé com as pernas esticadas não é burpee.
        if (phase == 0 && legs.hand < .5f && legs.chest < 1.4f && legs.seat < 1.15f) { if (!lifted) { lifted = true; since = t } else if (t - since >= 100) { phase = 1; lifted = false; since = t } }
        else if (phase == 0) lifted = false
        else if (phase == 1 && legs.air && legs.handsUp) { phase = 2; deep = (t - since).toFloat() }
        else if (phase == 2 && !legs.flying) { if (legs.landed) rep(t, over(b), if (deep < 1800) 14 else if (deep < 2600) 12 else 10, 4); phase = 3; deep = 0f }
        else if (phase == 3 && !legs.handsUp) phase = 0
        else if (phase == 1 && t - since > 7000) { phase = 0; miss(t, over(b), Fix.JUMP) }
        else if (phase == 0 && legs.landed) miss(t, over(b), Fix.FLOOR)
        prompt = if (phase == 1 || phase == 2) "SALTE" else "MÃOS NO CHÃO" }

    /** Corre de uma ponta à outra e toca no chão. */
    private fun shuttle(t: Long, b: Pose) { if (!legs.seen) return; val d = legs.size
        val g = targets.firstOrNull() ?: run { if (t >= nextAt) { dir = if (dir > 0) -1 else 1; targets += Target(ids++, Pt(ratio / 2 + dir * reachX(d), (legs.ground - .22f * d).coerceAtMost(.93f)), d * .32f, t, life(6500), if (dir < 0) Tint.CYAN else Tint.LIME, label = "") }; return }
        if (Hand.entries.any { h -> b.hand(h)?.let { b.handSure(h) && abs(it.x - g.at.x) < .6f * d && it.y > legs.ground - .6f * d } == true } && legs.chest < 2.2f) { targets.remove(g); reactions += t - g.born; rep(t, g.at, fast(t - g.born - 500), 6, g.tint); nextAt = t + 60 } }

    /** Quatro cantos: embaixo de um lado, no alto do outro. */
    private fun corners(t: Long, b: Pose) { if (!legs.seen) return; val d = legs.size
        val n = hits; touch(t, b); if (hits > n) nextAt = t + 60
        if (targets.isEmpty() && t >= nextAt) { val k = wave++ % 4; val low = k % 2 == 0; val q = if (k == 0 || k == 3) -1 else 1
            targets += Target(ids++, Pt(ratio / 2 + q * min(ratio / 2 - .09f, d * 1.9f), (if (low) legs.ground - .4f * d else legs.ground - legs.stand - 1.75f * d).coerceIn(.07f, .92f)), d * .32f, t, life(5000), if (low) Tint.CYAN else Tint.LIME) } }

    /** Acompanhar a sombra de lado a lado, sem levantar da base de defesa. */
    private fun shadow(t: Long, b: Pose) { if (!legs.seen) return; val x = b.hips!!.x; val wide = reachX(legs.size)
        if (since == 0L) { since = t; tip = ratio / 2; lastRep = t; dir = 1; nextAt = t + 1200 }
        val dt = (t - since) / 1000f; since = t
        if (t >= nextAt) { dir = -dir; nextAt = t + (900 + rnd.nextInt(1500)) }
        tip += dir * dt * legs.size * (.9f + .12f * min(level, 8)); if (tip < ratio / 2 - wide) { tip = ratio / 2 - wide; dir = 1 }; if (tip > ratio / 2 + wide) { tip = ratio / 2 + wide; dir = -1 }
        guide = tip; val low = legs.depth > .1f; onGuide = low && abs(x - tip) < .62f * legs.size; prompt = if (low) "" else "ABAIXE"
        if (!onGuide) { if (t - lastRep > 900) { streak = 0; lastRep = t - 500 } } else if (t - lastRep >= 500) { rep(t, b.hips, 2, 16) } }

    /** Uma ordem de cada vez: salte, agache, esquerda, direita. */
    private fun four(t: Long, b: Pose) { if (!legs.seen) return; val x = b.hips!!.x - ratio / 2; val side = min(ratio * .2f, legs.size * 1.1f)
        val c = cue ?: run { if (t >= nextAt && !legs.air && legs.depth < .14f) { val open = Cue.entries.filter { it.ordinal != phase && !(it == Cue.LEFT && x < -side * .7f) && !(it == Cue.RIGHT && x > side * .7f) }; cue = open[rnd.nextInt(open.size)].also { phase = it.ordinal; ev += Ev.Say(it.text.lowercase()) }; since = t }; return }
        val ok = when (c) { Cue.UP -> legs.landed; Cue.DOWN -> legs.depth > .27f; Cue.LEFT -> x < -side; Cue.RIGHT -> x > side }
        if (c == Cue.UP && legs.air && !lifted) { lifted = true; leap = t }
        val ms = (if (c == Cue.UP && lifted) leap else t) - since; if (!legs.air && !ok) lifted = false
        if (ok) { lifted = false; reactions += ms; rep(t, over(b), fast(ms)); cue = null; nextAt = t + 350 }
        else if (ms > max(1500, 3000 - 150 * level)) { lose(b.hips, 2); cue = null; nextAt = t + 500 } }

    private var leap = 0L

    private fun laser(t: Long, b: Pose) { if (!legs.seen) return; val d = legs.size; val m = beam
        if (m == null || m.hit != null && t > m.fire + 450) { beam = null; if (t < nextAt || legs.air) return
            val c = listOf(Cue.UP, Cue.DOWN, Cue.LEFT, Cue.UP, Cue.LEFT)[rnd.nextInt(5)]; val fire = t + (1700 / hurry()).toLong().coerceAtLeast(850)
            beam = when (c) { Cue.UP -> Beam(c, legs.ground - .1f * d, 0f, t, fire); Cue.DOWN -> Beam(c, legs.ground - legs.stand - 1.1f * d, 0f, t, fire); else -> Beam(c, b.hips!!.x, .7f * d, t, fire) }; return }
        if (m.hit != null) return
        val clear = when (m.cue) { Cue.UP -> legs.air; Cue.DOWN -> legs.depth > .22f; else -> abs(b.hips!!.x - m.at) > m.wide + .12f * d }
        if (t >= m.fire - 120 && clear) m.ok = true
        if (t >= m.fire + 160) { m.hit = !m.ok; if (m.ok) rep(t, over(b), 6) else lose(b.hips!!, 4); nextAt = t + (900 / hurry()).toLong() } }

    /** Saltos laterais largos, de um pé para o outro. */
    private fun skater(t: Long, b: Pose) { if (!legs.seen) return; val x = b.hips!!.x; val d = legs.size
        if (dir == 0) { if (tip == 0f) tip = x; if (abs(x - tip) > .3f * d) { dir = if (x > tip) 1 else -1; since = t }; deep = tip }
        // Pousou num pé só, com a perna de trás no ar (ou voou de um lado ao outro).
        val drop = (b[28]!!.y - b[27]!!.y) / d; if (abs(x - deep) > .4f * d && dir != 0 && (legs.air || dir * drop > .31f)) lifted = true
        // Correr até o outro lado dá vários passos; o patinador, um salto só.
        val foot = if (drop > .22f) 1 else if (drop < -.22f) -1 else 0; if (foot != 0 && foot != phase) { phase = foot; need++ }; if (legs.hand < .28f) need = 9
        if (dir * (x - tip) > 0) tip = x
        // Virou para o outro lado: o salto que terminou vale se foi largo e saiu do chão.
        else if (dir != 0 && dir * (tip - x) > .25f * d) { val w = abs(tip - deep) / d; if (w > .5f && need > 3) miss(t, over(b), Fix.SIDE_HOP) else if (w > .8f && lifted && t - since < 1500) rep(t, Pt(tip, b.hips.y), if (w > 1.5f) 5 else if (w > 1.1f) 4 else 3, 12) else if (w > .5f) miss(t, over(b), if (w <= .8f) Fix.FAR else Fix.JUMP); deep = tip; dir = -dir; tip = x; lifted = false; since = t; need = 0 } }

    /** Bolas no alto: só valem com os dois pés fora do chão. */
    private fun rebound(t: Long, b: Pose) { if (!legs.seen) return; val d = legs.size
        targets.firstOrNull { g -> Hand.entries.any { b.handSure(it) && b.hand(it)?.let { p -> p.to(g.at) < g.r + .2f * d } == true } }?.let { g -> if (legs.air) { targets.remove(g); reactions += t - g.born; rep(t, g.at, fast(t - g.born - 400), 6); nextAt = t + 300 } }
        if (targets.isEmpty() && t >= nextAt) targets += Target(ids++, Pt((b.hips!!.x + (if (rnd.nextBoolean()) 1 else -1) * d * (.5f + 1.5f * rnd.nextFloat())).coerceIn(.09f, ratio - .09f), (legs.ground - legs.stand - d * (2.2f + .03f * min(level, 6))).coerceAtLeast(.06f)), d * .27f, t, life(4500), Tint.WHITE, thing = Thing.BALL) }

    /** Conduzir a bola correndo de uma ponta à outra. */
    private fun burst(t: Long, b: Pose, beat: Hand?) { val d = b.torso; val g = targets.firstOrNull()
        if (g == null) { if (t >= nextAt) { dir = if (dir > 0) -1 else 1; phase = 0; targets += Target(ids++, Pt(ratio / 2 + dir * reachX(d), b.hips!!.y), d * .22f, t, life(7000), Tint.CYAN, tube = true) }; return }
        if (beat != null) phase++
        val here = abs(b.hips!!.x - g.at.x) < .75f * d; prompt = if (here && phase < 2) "DRIBLE" else ""
        if (here && phase >= 2) { targets.remove(g); reactions += t - g.born; rep(t, g.at, fast(t - g.born - 600), 6, Tint.CYAN); nextAt = t + 80 } }

    /** Drible alto em pé e baixo agachado, trocando a cada quatro dribles. */
    private fun levels(t: Long, b: Pose, beat: Hand?) { if (!legs.seen) return
        val c = cue ?: Cue.UP.also { cue = it }; val ok = if (c == Cue.DOWN) legs.depth > .18f else legs.depth < .13f
        prompt = if (c == Cue.DOWN) "DRIBLE BAIXO" else "DRIBLE ALTO"
        if (beat == null) return; if (!ok) { streak = 0; return }
        rep(t, b.hand(beat) ?: b.hips!!, 2, 20); if (++phase >= 4) { phase = 0; cue = if (c == Cue.UP) Cue.DOWN else Cue.UP } }

    /** A parte do momento em "Ritmo em três alturas"; nula nos outros exercícios. */
    var part: Part? = null; private set
    /**
     * 20 s de drible e 10 s de descanso em cada altura: baixo, na cintura e acima dela, com a direita e depois com a esquerda.
     * Só conta o drible da mão pedida, na altura pedida e com os joelhos dobrados. O relógio corre mesmo sem ver o jogador.
     */
    private fun clockwork(t: Long) { val s = t - t0; val i = (s / (WORK + REST)).toInt() % 6; val q = s % (WORK + REST); val rest = q >= WORK
        val p = Part(if (i < 3) Hand.R else Hand.L, i % 3, rest, (((if (rest) WORK + REST else WORK) - q + 999) / 1000).toInt()); val was = part; part = p
        if (was != null && was.rest == rest && was.hand == p.hand && was.height == p.height) return
        streak = 0; prompt = ""; missAt = t
        ev += Ev.Say(if (!rest) "${p.name}. Joelhos dobrados. Vai!" else { val n = (i + 1) % 6; "Descanse. Depois, ${Part(if (n < 3) Hand.R else Hand.L, n % 3, false, 0).name.lowercase()}" }) }
    private var missAt = 0L
    private fun heights(t: Long, b: Pose, beat: Hand?) { val p = part ?: return; if (p.rest) { prompt = ""; return }; if (!legs.seen) return
        val low = legs.depth > .08f; if (t - missAt > 1500 && low) prompt = ""
        fun fix(s: String) { prompt = s; missAt = t; streak = 0 }
        if (!low) { fix("DOBRE OS JOELHOS"); return }
        if (beat == null) return
        if (beat != p.hand) { fix(if (p.hand == Hand.R) "MÃO DIREITA" else "MÃO ESQUERDA"); return }
        val y = drib.peak // as faixas se encostam com folga: na dúvida, conta
        if (when (p.height) { 0 -> y < .20f; 1 -> y < -.28f; else -> false }) { fix("MAIS BAIXO"); return }
        if (when (p.height) { 1 -> y > .42f; 2 -> y > -.08f; else -> false }) { fix("MAIS ALTO"); return }
        prompt = ""; hits++; streak++; best = max(best, streak); score++; grow(60) }

    /** Drible livre: cada movimento aparece na mão que empurrou a bola. */
    private fun show(t: Long, b: Pose, beat: Hand?) { val s = show!!; val old = s.ask; val paid = s.done; val was = s.times; val got = s.step(t, b, beat, legs); pace = s.pace(t)
        if (got != null) { hits++; streak = s.chain; best = s.bestChain; val at = s.hand?.let(b::hand) ?: b.hips!!
            ev += Ev.Hit(at, got.points, when (got.move) { Show.Move.PLAIN -> Tint.WHITE; Show.Move.FAST -> Tint.AMBER; Show.Move.SWAP -> Tint.LIME; Show.Move.DOUBLE -> Tint.CYAN }, got.move.text) } else streak = s.chain
        if (s.done > paid) ev += Ev.Hit(over(b), s.bonus, Tint.LIME, "Isso")
        if (s.times > was) ev += Ev.Level(s.times)
        s.ask?.let { if (it != old) ev += Ev.Cue(it.voice) }
        score = s.points.toFloat() }

    // ---------------------------------------------------------------- abdominais

    /** Deita e senta. Meia subida não conta. */
    private fun situp(t: Long, b: Pose) { val g = ground; if (!g.down) { phase = 0; prompt = "DEITE"; return }
        if (phase == 0 && g.rise < .38f) { phase = 1; since = t } else if (phase == 1 && g.rise > .72f) { phase = 0; if (tip > .42f) miss(t, over(b), Fix.LEGS_DOWN) else rep(t, over(b), if (t - since < 1300) 8 else if (t - since < 2200) 7 else 6, 6) }
        tip = if (phase == 1) max(tip, g.legs) else 0f
        // Subiu até a metade e deitou de novo.
        if (phase == 1) { if (g.rise > .52f) fell = max(fell, g.rise) else if (fell > 0f && g.rise < .36f) { fell = 0f; miss(t, over(b), Fix.RISE) } } else fell = 0f
        prompt = if (phase == 1) "SUBA" else "DESÇA" }

    /** Tronco e pernas sobem ao mesmo tempo. */
    private fun vup(t: Long, b: Pose) { val g = ground; if (!g.down) { phase = 0; prompt = "DEITE"; return }
        if (phase == 0 && g.rise < .32f && g.legs < .25f) { phase = 1; since = t } else if (phase == 1 && g.rise > .45f && g.legs > .45f) { phase = 0; rep(t, over(b), if (t - since < 1500) 10 else 8, 5) }
        if (phase == 1) { if (g.rise > .42f || g.legs > .4f) fell = 1f else if (fell > 0f && g.rise < .3f && g.legs < .22f) { fell = 0f; miss(t, over(b), if (g.legs > g.rise) Fix.RISE else Fix.LEGS_UP) } } else fell = 0f
        prompt = if (phase == 1) "SUBA" else "ESTIQUE" }

    /** Um joelho de cada vez perto do peito. Repetir o mesmo não conta. */
    private fun pedal(t: Long, b: Pose) { val k = ground.knee; prompt = ""; if (k == 0 || k == dir) return
        val first = dir == 0; dir = k; if (!first) rep(t, b[if (k < 0) 25 else 26] ?: b.hips!!, if (t - since < 600) 4 else 3, 16); since = t }

    /** Flexão: desce até o cotovelo dobrar bem e sobe até esticar. Meia descida não conta; quadril caído avisa e não conta. */
    private fun pushup(t: Long, b: Pose) { val g = ground; if (!g.pushup || g.elbow == 0f) { if (!g.pushup) { phase = 0; prompt = "MÃOS NO CHÃO" }; return }
        val straight = g.sag in -.40f..(SAG + .08f)
        if (phase == 0 && g.elbow < 100f) { phase = 1; since = t } else if (phase == 1 && g.elbow > 150f) { phase = 0; if (straight) rep(t, b.shoulders ?: b.hips!!, if (t - since < 1400) 8 else 7, 6) else miss(t, b.shoulders ?: b.hips!!, Fix.LINE) }
        // Desceu só um pouco e já esticou.
        if (phase == 0) { if (g.elbow < 132f) fell = 1f else if (fell > 0f && g.elbow > 155f) { fell = 0f; miss(t, b.shoulders ?: b.hips!!, Fix.DEEPER) } } else fell = 0f
        prompt = if (!straight) "CORPO RETO" else if (phase == 1) "SUBA" else "DESÇA" }

    /** Prancha: pontos a cada meio segundo com o corpo reto. */
    private fun plank(t: Long, b: Pose) { val g = ground; val ok = g.plank && g.sag in -.34f..SAG; onGuide = ok
        prompt = if (!g.plank) "APOIE OS ANTEBRAÇOS" else if (g.sag > SAG) "SUBA O QUADRIL" else if (g.sag < -.34f) "DESÇA O QUADRIL" else ""
        if (!ok) { if (t - lastRep > 900) { streak = 0; lastRep = t - 500 } } else if (t - lastRep >= 500) rep(t, b.hips!!, 2, 12) }


    // ---------------------------------------------------------------- mente rápida com bola

    /** Cor da letra do texto do momento, no "Cor certa". */
    var ink: Tint? = null; private set
    /** Memória: os lugares que podem acender e o que está aceso agora. */
    var spots = listOf<Pt>(); private set
    var flash: Pt? = null; private set
    private var order = listOf<Int>(); private var need = 0; private var held: Target? = null

    /** Resposta certa: rápida e driblando vale mais; parado, vale pouco. */
    private fun smart(ms: Long, t: Long) = (if (ms < 1800) 10 else if (ms < 3200) 8 else 5).let { if (dribbling(t)) it else 3 }
    /** Toque numa das respostas e o que acontece depois. */
    private fun reply(t: Long, b: Pose, wrong: Int = 3) { press(t, b)?.let { g -> if (g.right) win(t, g, smart(t - g.born, t)) else lose(g.at, wrong); targets.clear(); prompt = ""; ink = null; nextAt = t + 450 }
        if (targets.isNotEmpty() && t - targets[0].born >= targets[0].life) { prompt = ""; ink = null } }

    /** Par ou ímpar: as duas respostas nas pontas, trocando de lado. */
    private fun parity(t: Long, b: Pose) {
        if (targets.isEmpty()) { if (t < nextAt) return; val n = 1 + rnd.nextInt(if (level < 3) 20 else 99); val even = n % 2 == 0; prompt = "$n"
            val l = listOf("PAR" to even, "ÍMPAR" to !even).shuffled(rnd); choices(t, b, l, life(6000)); return }
        reply(t, b) }

    /** Drible o número pedido e só então toque no alvo. Um drible a mais na hora de esticar o braço ainda vale. */
    private fun count(t: Long, b: Pose, beat: Hand?) {
        val g = targets.firstOrNull()
        if (g == null) { if (t < nextAt) return; need = 2 + rnd.nextInt(min(level + 1, 5)); phase = 0; aim(t, b, free(), life(9000) + need * 600L, Tint.AMBER); targets.last().right = false; prompt = "DRIBLE $need"; return }
        if (beat != null) { phase++; if (phase >= need) { g.tint = Tint.LIME; g.right = true; prompt = "TOQUE" } else prompt = "DRIBLE ${need - phase}"
            if (phase > need + 1) { targets.clear(); lose(g.at, 2); prompt = ""; nextAt = t + 600; return } }
        val h = reach(b, g) ?: return; if (!active(h, b)) return
        if (phase >= need) win(t, g, if (phase == need) 10 else 8) else { targets.clear(); lose(g.at, 2) }
        prompt = ""; nextAt = t + 500 }

    /** Qual é o próximo número? */
    private fun sequence(t: Long, b: Pose) {
        if (targets.isEmpty()) { if (t < nextAt) return; val l = series(); prompt = "${l[0]}, ${l[1]}, ${l[2]}, ?"; answer = l[3]
            val o = HashSet<Int>(); val step = abs(l[3] - l[2]).coerceAtLeast(1); while (o.size < 2) { val z = answer + (if (rnd.nextBoolean()) 1 else -1) * (1 + rnd.nextInt(step + 1)); if (z >= 0 && z != answer) o += z }
            choices(t, b, (o + answer).shuffled(rnd).map { "$it" to (it == answer) }, life(10_000)); return }
        reply(t, b) }
    private fun series(): List<Int> { val a = 1 + rnd.nextInt(9); val s = 2 + rnd.nextInt(4)
        return when (rnd.nextInt(if (level >= 3) 4 else if (level >= 2) 3 else 2)) {
            0 -> List(4) { a + s * it }
            1 -> List(4) { a + s * (3 - it) + s }
            2 -> List(4) { (1 + a % 5) shl it }
            else -> { val l = arrayListOf(a % 5 + 1, a % 5 + 2); while (l.size < 4) l += l[l.size - 1] + l[l.size - 2]; l } } }

    /** Cor certa: vale a cor da tinta, não a palavra. A cor da palavra está sempre entre as respostas, como armadilha. */
    private fun stroop(t: Long, b: Pose) {
        if (targets.isEmpty()) { if (t < nextAt) return; val c = COLORS.shuffled(rnd); val word = c[0]; val paint = if (rnd.nextInt(4) == 0) word else c[1]
            prompt = word.first; ink = paint.second
            val opts = (listOf(paint, word) + c.filter { it != paint && it != word }).distinct().take(3).shuffled(rnd); choices(t, b, opts.map { "" to (it == paint) }, life(6000))
            targets.takeLast(opts.size).forEachIndexed { i, g -> g.tint = opts[i].second }; return }
        reply(t, b) }

    /** Memória: as luzes acendem uma de cada vez e depois é a sua vez de tocar na mesma ordem. */
    private fun memory(t: Long, b: Pose) { val s = b.shoulders!!; val d = b.torso
        if (spots.isEmpty() || order.isEmpty()) { if (t < nextAt) return
            val side = min(ratio / 2 - .07f, d * 2.9f); spots = listOf(Pt(ratio / 2 - side, s.y - d * .1f), Pt(ratio / 2 + side, s.y - d * .1f), Pt(ratio / 2 - side * .8f, s.y + d * 2.15f), Pt(ratio / 2 + side * .8f, s.y + d * 2.15f)).map { Pt(it.x.coerceIn(.1f, ratio - .1f), it.y.coerceIn(.15f, .88f)) }
            val n = 2 + min(level, 4); val l = ArrayList<Int>(); while (l.size < n) { val k = rnd.nextInt(4); if (l.lastOrNull() != k) l += k }; order = l; phase = 0; since = t; prompt = "OLHE"; targets.clear(); held = null; return }
        val show = 750L
        if (targets.isEmpty() && prompt == "OLHE") { val i = ((t - since) / show).toInt(); flash = if (i < order.size && (t - since) % show < 520) spots[order[i]] else null
            if (i >= order.size + 1) { flash = null; prompt = "SUA VEZ"; spots.forEachIndexed { k, p -> targets += Target(ids++, p, max(.06f, d * .3f), t, life(4000) + order.size * 1500L, Tint.CYAN, label = "", right = k == order[0]) } }
            return }
        if (targets.isEmpty()) { order = emptyList(); return }
        held?.let { if (reach(b, it) == null) held = null }
        val g = press(t, b) ?: return; if (g === held) return; held = g; g.inside = -1
        if (!g.right) { lose(g.at, 3); targets.clear(); order = emptyList(); prompt = ""; nextAt = t + 900; return }
        phase++; hits++; streak++; best = max(best, streak); val pts = if (dribbling(t)) 4 else 2; score += pts; ev += Ev.Hit(g.at, pts, Tint.CYAN)
        if (phase >= order.size) { score += 4 * order.size; ev += Ev.Hit(Pt(ratio / 2, s.y - d), 4 * order.size, Tint.LIME); reactions += t - g.born; grow(12); targets.clear(); order = emptyList(); prompt = ""; nextAt = t + 900 }
        else targets.forEachIndexed { k, x -> x.right = k == order[phase] } }

    companion object {
        private const val SAG = .24f
        /** Treinos que juntam vários e quanto dura cada parte. */
        val SPAN = mapOf(Mode.MIX to 12_000L, Mode.CIRCUIT to 15_000L, Mode.CORE to 20_000L, Mode.BRAIN to 15_000L, Mode.STARTER to 20_000L, Mode.BASIC to 15_000L)
        val MINDS = listOf(Mode.PARITY, Mode.COUNT, Mode.SEQUENCE, Mode.STROOP)
        /** O que a voz diz para cada aviso da tela. */
        val VOICE = mapOf("SUBA" to "sobe", "DESÇA" to "desce", "ESTIQUE" to "estica", "SALTE" to "salta", "AGACHE" to "agacha", "MÃOS NO CHÃO" to "mãos no chão",
            "DEITE" to "deite", "SUBA O QUADRIL" to "suba o quadril", "DESÇA O QUADRIL" to "desça o quadril", "APOIE OS ANTEBRAÇOS" to "apoie os antebraços", "APOIE AS MÃOS" to "apoie as mãos", "CORPO RETO" to "corpo reto",
            "DOBRE OS JOELHOS" to "dobre os joelhos", "MÃO DIREITA" to "mão direita", "MÃO ESQUERDA" to "mão esquerda", "MAIS BAIXO" to "mais baixo", "MAIS ALTO" to "mais alto")
        private const val WORK = 20_000L; private const val REST = 10_000L
        private val FIXES = setOf("deite", "suba o quadril", "desça o quadril", "apoie os antebraços", "apoie as mãos", "dobre os joelhos", "mão direita", "mão esquerda", "mais baixo", "mais alto")
        val EASY = listOf(Mode.JACKS, Mode.QUICK, Mode.KNEES)
        val BASICS = listOf(Mode.RHYTHM, Mode.SINGLE, Mode.CONTROL, Mode.DOUBLE)
        /** Treinos que pedem uma resposta escrita no alto da tela. */
        val ASK = setOf(Mode.MATH, Mode.SUMS, Mode.SPELL, Mode.PARITY, Mode.COUNT, Mode.SEQUENCE, Mode.STROOP, Mode.MEMORY)
        private val COLORS = listOf("AZUL" to Tint.CYAN, "VERDE" to Tint.LIME, "VERMELHO" to Tint.RED, "AMARELO" to Tint.AMBER)
        /** Feitos no chão, de lado para a câmera. */
        val FLOOR = setOf(Mode.SITUP, Mode.BICYCLE, Mode.VUP, Mode.CLIMBER, Mode.PLANK, Mode.CORE, Mode.PUSHUP)
        val ABS = listOf(Mode.SITUP, Mode.CLIMBER, Mode.BICYCLE, Mode.VUP, Mode.PLANK)
        val ROUND = listOf(Mode.JACKS, Mode.SKATER, Mode.SQUATJUMP, Mode.KNEES, Mode.SHUTTLE, Mode.BURPEE)
        val MIXED = listOf(Mode.SINGLE, Mode.CONTROL, Mode.DOUBLE, Mode.HESITATE, Mode.CROSS)
        val NO_BALL = setOf(Mode.REACT, Mode.SLIDE, Mode.SPLIT, Mode.HURDLE, Mode.JUMP, Mode.MATH, Mode.SPELL, Mode.CATCH, Mode.SURVIVE, Mode.COLORS, Mode.SLICE, Mode.DODGE, Mode.BOUNCE, Mode.SUMS,
            Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SHUTTLE, Mode.SHADOW, Mode.FOUR, Mode.LASER, Mode.SKATER, Mode.REBOUND, Mode.CORNERS, Mode.CIRCUIT, Mode.STARTER) + FLOOR
        /** Contam movimentos inteiros. */
        private val REPS = setOf(Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SKATER, Mode.SITUP, Mode.VUP, Mode.BICYCLE, Mode.CLIMBER, Mode.PUSHUP)
        /** Precisam dos pés na imagem. */
        val FEET = setOf(Mode.SLIDE, Mode.JUMP, Mode.HURDLE, Mode.JACKS, Mode.KNEES, Mode.QUICK, Mode.SQUATJUMP, Mode.BURPEE, Mode.SHUTTLE, Mode.SHADOW, Mode.FOUR, Mode.LASER, Mode.SKATER, Mode.REBOUND, Mode.CORNERS, Mode.CIRCUIT, Mode.LEVELS, Mode.HEIGHTS, Mode.STARTER, Mode.SHOW) + FLOOR
        val NAMES = mapOf(Mode.SINGLE to "Alvo único", Mode.DOUBLE to "Alvo duplo", Mode.CONTROL to "Controle de bola", Mode.CROSS to "Crossover", Mode.HESITATE to "Hesitação",
            Mode.JACKS to "Polichinelo", Mode.SKATER to "Patinador", Mode.SQUATJUMP to "Agacha e salta", Mode.KNEES to "Joelhos altos", Mode.SHUTTLE to "Vai e volta", Mode.BURPEE to "Burpee",
            Mode.RHYTHM to "Ritmo", Mode.QUICK to "Pés rápidos", Mode.PARITY to "Par ou ímpar", Mode.COUNT to "Conte e toque", Mode.SEQUENCE to "Sequência", Mode.STROOP to "Cor certa",
            Mode.SITUP to "Abdominal", Mode.BICYCLE to "Bicicleta", Mode.VUP to "Canivete", Mode.CLIMBER to "Escalador", Mode.PLANK to "Prancha", Mode.PUSHUP to "Flexão")
        /** As palavras de soletrar. */ val WORDS = listOf("BOLA", "ARO", "CESTA", "PASSE", "DRIBLE", "TIME", "JOGO", "QUADRA", "REDE", "ATAQUE", "DEFESA", "TREINO"); private const val LETTERS = "ABCDEFGIJLMNOPQRSTUV"
    }
}
