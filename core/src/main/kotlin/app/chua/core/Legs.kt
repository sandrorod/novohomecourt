package app.chua.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * O que as pernas e o corpo estão fazendo: agachado, no ar, joelho alto, pés abertos, mão no chão.
 * Tudo em relação ao tamanho da própria pessoa, então não depende da distância até o celular.
 */
class Legs {
    /** Tronco de referência, altura do chão e comprimento das pernas em pé. */
    var size = 0f; private set
    var ground = 0f; private set
    var stand = 0f; private set
    /** 0 = em pé; 0,3 = agachado; perto de 0,5 = coxa paralela ao chão. */ var depth = 0f; private set
    var air = false; private set
    /** Saiu do chão e os pés ainda não voltaram: o quadril desce antes deles. */ var flying = false; private set
    /** Qual joelho está alto: -1 esquerdo, 1 direito, 0 nenhum. */ var knee = 0; private set
    /** Qual pé está fora do chão. */ var step = 0; private set
    /** Distância entre os pés, em troncos. */ var spread = 0f; private set
    var handsUp = false; private set
    var handsDown = false; private set
    /** Mão mais baixa, em troncos acima do chão. */ var hand = 9f; private set
    /** Ombros, em troncos acima do chão. */ var chest = 9f; private set
    /** Acabou de pousar de um salto de verdade: os dois pés saíram e voltaram ao chão em tempo de gente. */ var landed = false; private set
    /** Quadril acima do chão, em troncos: em pé passa de 1,6. */ var seat = 9f; private set
    var seen = false; private set
    private var upAt = -1L; private var wide = 0f
    private var high = -1L; private var tall = 0f

    /** [keep] = a mesma pessoa vai continuar: a altura dela em pé, já medida, fica. */
    fun reset(keep: Boolean = false) { size = 0f; ground = 0f; stand = 0f; if (!keep) tall = 0f; depth = 0f; air = false; flying = false; knee = 0; step = 0; seen = false; high = -1L; landed = false; upAt = -1L; wide = 0f }

    fun step(t: Long, b: Pose) {
        val l = b[27]; val r = b[28]; val hip = b.hips; val sh = b.shoulders; seen = l != null && r != null && hip != null && sh != null; landed = false; if (!seen) return
        l!!; r!!; hip!!; sh!!
        // Inclinado para a frente o tronco encolhe na imagem: vale o maior visto há pouco.
        size = if (size == 0f) b.torso else if (b.torso > size) size + .3f * (b.torso - size) else size - .003f * (size - b.torso)
        // Andou para trás: tronco e ombros encolhem juntos. Inclinado, só o tronco encolhe.
        val a11 = b[11]; val a12 = b[12]; if (a11 != null && a12 != null) { val q = a11.to(a12); wide = if (q > wide) wide + .3f * (q - wide) else wide - .003f * (wide - q)
            val f = max(b.torso / size, if (wide > 0f) q / wide else 1f); if (f < .93f) { size += .06f * (f * size - size); wide += .06f * (f * wide - wide) } }
        val low = max(l.y, r.y); if (ground == 0f) { ground = low; stand = low - hip.y }
        val lift = (ground - low) / size
        val flew = air
        air = lift > .12f && hip.y < ground - stand - .06f * size && (high < 0 || t - high < 1000)
        if (lift > .12f) { if (high < 0) high = t else if (t - high > 1000) { ground = low; high = -1 } } else { high = -1
            ground += (if (low > ground) .35f else .06f) * (low - ground) }
        if (air && !flew && !flying) { upAt = t; flying = true } else if (!air && flying && (lift <= .12f || t - upAt > 900)) { landed = lift <= .12f && t - upAt in 90..900; flying = false }
        val leg = low - hip.y; seat = (ground - hip.y) / size
        // A altura em pé só é corrigida depressa por quem está quase em pé: minutos agachado não viram "em pé".
        if (!air) { val k = leg / size; tall = if (tall == 0f) k else if (k > tall) tall + .25f * (k - tall) else tall - (if (k > .92f * tall) .0005f else .00005f) * (tall - k); stand = tall * size; depth = (1 - leg / stand).coerceIn(0f, 1f) } else depth = 0f
        val kl = b[25]; val kr = b[26]
        // Coxa erguida: o joelho chega perto da altura do quadril enquanto o outro continua embaixo.
        knee = if (kl == null || kr == null) 0 else { val a = (kl.y - hip.y) / size; val c = (kr.y - hip.y) / size; if (a < .48f && c > a + .22f) -1 else if (c < .48f && a > c + .22f) 1 else 0 }
        val d = (r.y - l.y) / size; step = if (d > .1f) -1 else if (d < -.1f) 1 else 0
        spread = abs(l.x - r.x) / size; chest = (ground - sh.y) / size
        val hl = b[15]; val hr = b[16]; val head = b[0]?.y ?: (sh.y - .4f * size)
        handsUp = hl != null && hr != null && hl.y < head && hr.y < head; handsDown = hl != null && hr != null && min(hl.y, hr.y) > sh.y + .3f * size
        hand = listOfNotNull(b.hand(Hand.L), b.hand(Hand.R)).maxOfOrNull { it.y }?.let { (ground - it) / size } ?: 9f
    }
}

/** Ordem do momento, com o corpo todo. */
enum class Cue(val text: String) { LEFT("ESQUERDA"), RIGHT("DIREITA"), UP("SALTE"), DOWN("AGACHE") }
/** Feixe que dispara em [fire]: embaixo (salte), no alto (agache) ou de cima a baixo (saia do lugar). [at] = altura ou lado na imagem. */
class Beam(val cue: Cue, val at: Float, val wide: Float, val born: Long, val fire: Long) { internal var ok = false; var hit: Boolean? = null; internal set }
