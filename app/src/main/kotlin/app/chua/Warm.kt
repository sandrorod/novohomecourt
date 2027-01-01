package app.chua

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** Quanto dura uma volta de cada movimento, em segundos (a mesma de ferramentas/boneco). */
private val LAP = mapOf("pontas" to 2f, "cintura" to 1.625f, "cabeca" to 1.75f, "pernas" to 1.75f, "oito" to 2.625f, "duas_juntas" to 1.25f, "duas_alternadas" to 1.25f, "drible_tras" to 1.25f, "drible_lado" to 3.25f, "entre_pernas" to 2.25f, "ziguezague" to 5.625f, "ritmo_muda" to 6f, "cone_volta" to 4f, "cone_volta_e" to 4f,
    "pescoco_inclina" to 3.2f, "pescoco_gira" to 3.2f, "ombros" to 1.6f, "bracos_pequeno" to 1f, "bracos_grande" to 1.8f, "cotovelos" to 1.5f, "punhos" to 1f, "maos" to 1.2f, "quadril_frente" to 2f, "quadril_lado" to 2f,
    "agachamento_lado" to 2.2f, "agachamento_frente" to 2.2f, "joelhos_frente" to 1.8f, "joelhos_lado" to 1.8f, "tornozelo_d" to 1.4f, "tornozelo_e" to 1.4f, "panturrilha" to 1.8f)

/**
 * Um trecho do aquecimento: um movimento do boneco, feito [reps] vezes ou durante [seconds].
 * [back]: o giro ao contrário. [show]: juntas em destaque, com a trajetória e a seta do sentido.
 */
class Part(val clip: String, val name: String, val say: String, val reps: Int = 0, val seconds: Int = 0, val back: Boolean = false, val show: List<String> = emptyList(),
    val rest: Boolean = false, /** Nome do exercício, no aquecimento completo. */ val of: String? = null, val stage: Int = 0) {
    val lap get() = LAP[clip] ?: 1f
    val length: Float get() = if (seconds > 0) seconds.toFloat() else reps * lap
    fun times(k: Float) = Part(clip, name, say, if (reps > 0) Math.round(reps * k).coerceAtLeast(1) else 0, if (seconds > 0) Math.round(seconds * k).coerceAtLeast(3) else 0, back, show, rest, of, stage)
    /** Feito [n] vezes, no lugar das repetições normais. */
    fun reps(n: Int) = if (reps > 0) Part(clip, name, say, n, 0, back, show, rest, of, stage) else this
    fun inside(d: Drill) = Part(clip, name, say, reps, seconds, back, show, rest, d.name, d.warm!!.stage)
}
/** O que um aquecimento tem a mais que um treino: a posição inicial, os cuidados e os trechos que o boneco conduz. */
class Warm(val stage: Int, val start: String, val care: List<String>, val parts: List<Part>, /** Controle de bola: o grupo e o nível; vazios no aquecimento. */ val set: String = "", val rank: String = "") { val seconds get() = parts.sumOf { it.length.toDouble() }.toInt()
    /** O mesmo aquecimento em cerca de [s] segundos: repetições e tempos crescem ou diminuem juntos; o descanso não muda. */
    fun at(s: Int): Warm { val rest = parts.filter { it.rest }.sumOf { it.seconds }; val k = (s - rest).coerceAtLeast(5) / (seconds - rest).coerceAtLeast(1).toFloat()
        return Warm(stage, start, care, parts.map { p -> if (p.rest) p else p.times(k) }, set, rank) }
    /** Cada movimento contado feito [n] vezes (os de tempo não mudam). */
    fun reps(n: Int) = Warm(stage, start, care, parts.map { it.reps(n) }, set, rank)
    /**
     * O que há para fazer, em um número e o nome dele. Por repetição: quantas. Por tempo: só quando há séries, lados ou partes;
     * um trecho só já está dito na duração, e aí vem nulo.
     */
    fun work(): Pair<String, String>? { val l = parts.filter { !it.rest }
        if (stage == 0 && set.isEmpty()) return "${l.map { it.of }.distinct().size}" to "Exercícios"
        if (l.all { it.reps > 0 }) { val each = l.map { it.reps }.distinct()
            // De frente e de lado é o mesmo movimento visto de dois lugares: as repetições se somam.
            val views = l.none { it.back } && l.all { it.clip.endsWith("_lado") || it.clip.endsWith("_frente") }
            return (if (l.size > 1 && each.size == 1 && !views) "${l.size} × ${each[0]}" else "${l.sumOf { it.reps }}") to (if (l[0].clip == "ziguezague") "Percursos" else "Repetições") }
        if (l.size == 1) return null
        val each = l.map { it.seconds }.distinct(); val s = each.singleOrNull()
        return when { s != null && l.size == 2 && l.any { it.back } -> span(s) to "Cada sentido"; s != null && l.size == 2 && l[1].clip == l[0].clip + "_e" -> span(s) to "Cada lado"
            s != null && parts.any { it.rest } -> "${l.size} × ${span(s)}" to "Séries"; s != null -> "${l.size} × ${span(s)}" to "Partes"; else -> "${l.size}" to "Partes" } } }
/** Um tempo por extenso curto: 30 s, 2 min, 1 min 20 s. */
fun span(s: Int) = if (s < 60) "$s s" else if (s % 60 == 0) "${s / 60} min" else "${s / 60} min ${s % 60} s"
val STAGES = listOf("Mobilidade superior", "Mobilidade inferior", "Preparação física", "Preparação com bola")

object Warms {
    private fun one(id: String, name: String, stage: Int, goal: String, start: String, steps: List<String>, care: List<String>, vararg parts: Part) =
        Drill(id, name, goal, Group.WARM, steps = steps, warm = Warm(stage, start, care, parts.toList()))
    private fun rest(s: Int) = Part("pescoco_inclina", "Descanso", "Descanse $s segundos.", seconds = s, rest = true)
    private val each = listOf(
        one("aq_pescoco", "Mobilidade de pescoço", 1, "Solta o pescoço com movimentos suaves.", "Em pé, pés na largura dos ombros, braços soltos e olhar para a frente.",
            listOf("Incline a cabeça devagar para a direita, levando a orelha na direção do ombro.", "Volte ao centro e faça para a esquerda.", "Depois das inclinações, gire a cabeça para olhar por cima do ombro direito.", "Volte ao centro e gire para a esquerda."),
            listOf("Não faça círculos completos com a cabeça.", "Não force o pescoço.", "Deixe os ombros baixos e parados."),
            Part("pescoco_inclina", "Inclinação", "Incline a cabeça devagar para um lado e para o outro.", 5, show = listOf("topo")),
            Part("pescoco_gira", "Rotação", "Agora gire a cabeça, olhando por cima de cada ombro.", 5, show = listOf("giro"))),
        one("aq_ombros", "Rotação dos ombros", 1, "Prepara os ombros para passes, arremessos, rebotes e disputas de bola.", "Em pé, coluna reta, braços soltos e pés na largura dos ombros.",
            listOf("Suba os ombros na direção das orelhas.", "Leve os ombros para a frente e desça, fechando o círculo.", "Faça 10 sem parar.", "Inverta: suba, leve para trás e desça, mais 10 vezes."),
            listOf("Não balance a coluna.", "Deixe os braços soltos.", "Faça devagar, com controle."),
            Part("ombros", "Para a frente", "Gire os ombros para a frente.", 10, show = listOf("ombro")), Part("ombros", "Para trás", "Agora para trás.", 10, back = true, show = listOf("ombro"))),
        one("aq_bracos", "Círculos com os braços", 1, "Prepara os ombros e os braços para os movimentos do jogo.", "Em pé, braços abertos para os lados, palmas das mãos para baixo.",
            listOf("Faça círculos pequenos com os braços abertos, 15 para a frente.", "Inverta e faça 15 para trás.", "Aumente o tamanho: 10 círculos grandes para a frente.", "Inverta e faça 10 grandes para trás."),
            listOf("Estique os cotovelos sem travar.", "Não balance o tronco.", "Não force a amplitude dos ombros."),
            Part("bracos_pequeno", "Pequenos, para a frente", "Círculos pequenos com os braços, para a frente.", 15, show = listOf("mao")), Part("bracos_pequeno", "Pequenos, para trás", "Agora para trás.", 15, back = true, show = listOf("mao")),
            Part("bracos_grande", "Grandes, para a frente", "Círculos grandes, para a frente.", 10, show = listOf("mao")), Part("bracos_grande", "Grandes, para trás", "Grandes, para trás.", 10, back = true, show = listOf("mao"))),
        one("aq_cotovelos", "Rotação dos cotovelos", 1, "Movimenta os cotovelos e prepara os braços para passes e arremessos.", "Em pé, mãos apoiadas nos ombros e cotovelos apontando para a frente.",
            listOf("Aproxime os cotovelos à frente do peito.", "Suba os cotovelos.", "Abra para os lados.", "Desça e volte ao começo. Depois de 10, inverta o sentido."),
            listOf("Não tire as mãos dos ombros.", "Evite movimentos bruscos.", "Respeite até onde o ombro vai sem dor."),
            Part("cotovelos", "Para a frente", "Mãos nos ombros. Gire os cotovelos para a frente.", 10, show = listOf("cotovelo")), Part("cotovelos", "Para trás", "Agora para trás.", 10, back = true, show = listOf("cotovelo"))),
        one("aq_punhos", "Rotação dos punhos", 1, "Prepara os punhos para driblar, passar, receber e arremessar.", "Braços à frente do corpo, cotovelos um pouco dobrados e mãos soltas.",
            listOf("Gire os punhos em círculos, 15 vezes.", "Inverta o sentido e faça mais 15.", "Abra e feche as mãos 10 vezes."),
            listOf("Não faça rápido.", "Não force a amplitude dos punhos."),
            Part("punhos", "Um sentido", "Braços à frente. Gire os punhos.", 15, show = listOf("mao")), Part("punhos", "Outro sentido", "Inverta o sentido.", 15, back = true, show = listOf("mao")),
            Part("maos", "Abrir e fechar", "Agora abra e feche as mãos.", 10)),
        one("aq_quadril", "Rotação do quadril", 2, "Solta o quadril para mudar de direção, defender e se deslocar.", "Em pé, pés na largura dos ombros, mãos na cintura e joelhos um pouco dobrados.",
            listOf("Leve o quadril para um lado.", "Passe por trás e vá para o outro lado.", "Leve para a frente, fechando um círculo.", "Depois de 10, inverta o sentido."),
            listOf("Mantenha os pés no chão.", "Mexa pouco os joelhos.", "Não force a lombar."),
            Part("quadril_frente", "Um sentido", "Mãos na cintura. Gire o quadril.", 10, show = listOf("quadril")), Part("quadril_lado", "Outro sentido, de lado", "Agora para o outro lado.", 10, back = true, show = listOf("quadril"))),
        one("aq_agachamento", "Agachamento livre", 2, "Prepara quadril, joelhos e tornozelos para saltar, aterrissar e mudar de direção.", "Em pé, pés na largura dos ombros com as pontas um pouco para fora e braços estendidos à frente.",
            listOf("Dobre os joelhos e leve o quadril para trás, como se fosse sentar numa cadeira.", "Desça até onde for confortável, com os pés inteiros no chão.", "Suba esticando quadril e joelhos."),
            listOf("O joelho segue a direção do pé.", "Não deixe os joelhos caírem para dentro.", "Não tire os calcanhares do chão."),
            Part("agachamento_lado", "De lado", "Agache levando o quadril para trás.", 6, show = listOf("quadril")), Part("agachamento_frente", "De frente", "Continue. Joelhos na direção dos pés.", 6, show = listOf("linha"))),
        one("aq_joelhos", "Mobilidade dos joelhos", 2, "Dobra e estica os joelhos de leve.", "Pés próximos, joelhos um pouco dobrados e mãos apoiadas nas coxas.",
            listOf("Dobre um pouco mais os joelhos.", "Volte até quase esticar.", "Repita devagar, com os joelhos alinhados com os pés."),
            listOf("Não faça círculos com os joelhos.", "Não torça os joelhos.", "Nesta etapa, dobre só um pouco."),
            Part("joelhos_frente", "De frente", "Mãos nas coxas. Dobre e estique os joelhos de leve.", 6, show = listOf("joelho")), Part("joelhos_lado", "De lado", "Continue devagar.", 6, show = listOf("joelho"))),
        one("aq_tornozelos", "Rotação dos tornozelos", 2, "Prepara os tornozelos para correr, saltar e mudar de direção rápido.", "Em pé, peso numa perna só, com o outro pé um pouco levantado.",
            listOf("Gire o pé levantado em círculos, 10 vezes.", "Inverta o sentido e faça mais 10.", "Troque de perna e repita."),
            listOf("Não force a articulação.", "Mexa só o tornozelo, com o joelho parado.", "Apoie-se numa parede se precisar."),
            Part("tornozelo_d", "Pé direito, um sentido", "Levante o calcanhar direito e gire o tornozelo.", 10, show = listOf("ponta_r")), Part("tornozelo_d", "Pé direito, outro sentido", "Inverta o sentido.", 10, back = true, show = listOf("ponta_r")),
            Part("tornozelo_e", "Pé esquerdo, um sentido", "Troque de pé.", 10, show = listOf("ponta_l")), Part("tornozelo_e", "Pé esquerdo, outro sentido", "Inverta o sentido.", 10, back = true, show = listOf("ponta_l"))),
        one("aq_panturrilha", "Elevação de panturrilha", 2, "Prepara a panturrilha e o tornozelo.", "Em pé, pés paralelos, mãos na cintura ou apoiadas numa parede.",
            listOf("Suba os calcanhares, com o peso na parte da frente dos pés.", "Segure um instante na ponta dos pés.", "Desça devagar até apoiar os calcanhares."),
            listOf("Não incline o corpo para a frente.", "Não deixe os tornozelos virarem para fora.", "Controle a descida."),
            Part("panturrilha", "Na ponta dos pés", "Suba na ponta dos pés, segure e desça devagar.", 15, show = listOf("calcanhar"))),
        one("aq_corrida", "Corrida leve", 3, "Sobe os batimentos aos poucos e esquenta o corpo.", "Em pé, na linha de fundo da quadra.",
            listOf("Comece caminhando.", "Aumente a velocidade aos poucos.", "Corra leve pela quadra, respirando com conforto.", "Diminua o ritmo para terminar."),
            listOf("Não comece na velocidade máxima.", "Use passadas naturais.", "Sem disputa e sem arrancada nesta etapa."),
            Part("caminhada", "Caminhada", "Comece caminhando.", seconds = 25), Part("trote", "Corrida leve", "Agora corra leve.", seconds = 80), Part("caminhada", "Diminua o ritmo", "Diminua o ritmo e caminhe.", seconds = 15)),
        one("aq_lateral", "Deslocamento lateral", 3, "Prepara o corpo para se deslocar na defesa e mudar de direção.", "Pernas afastadas, joelhos dobrados, quadril um pouco para trás e braços abertos.",
            listOf("Dê um passo para o lado.", "Aproxime a outra perna sem cruzar os pés.", "Continue deslizando e volte na direção contrária.", "Fique na posição de defesa o tempo todo."),
            listOf("Não cruze os pés.", "Não junte os joelhos.", "Quadril baixo, sem exagerar."),
            Part("lateral", "Primeira série", "Deslize de um lado ao outro, sem cruzar os pés.", seconds = 20, show = listOf("lado")), rest(15), Part("lateral", "Segunda série", "Segunda série.", seconds = 20, show = listOf("lado"))),
        one("aq_joelhos_altos", "Elevação dos joelhos", 3, "Prepara as pernas para correr e para movimentos rápidos.", "Em pé, pés na largura do quadril e braços dobrados.",
            listOf("Suba o joelho direito até uma altura confortável.", "Volte o pé ao chão e suba o esquerdo.", "Alterne, acompanhando com os braços."),
            listOf("Não incline o tronco para trás.", "Pise leve.", "Comece devagar e aumente o ritmo aos poucos."),
            Part("eleva_joelho", "Alternando", "Suba um joelho de cada vez.", seconds = 20, show = listOf("joelho"))),
        one("aq_defensiva", "Posição defensiva com passos curtos", 3, "Prepara a postura de defesa e a rapidez dos pés.", "Pés afastados, joelhos dobrados, quadril para trás e mãos à frente, com os braços abertos.",
            listOf("Fique na posição de defesa.", "Dê passos curtos e rápidos no mesmo lugar.", "Mantenha os pés perto do chão, sem perder a postura.", "Termine voltando a ficar em pé."),
            listOf("Não salte.", "Não estique os joelhos por completo.", "Não incline demais o tronco."),
            Part("defensiva", "Primeira série", "Posição de defesa. Passos curtos e rápidos.", seconds = 20, show = listOf("base")), rest(15), Part("defensiva", "Segunda série", "Segunda série.", seconds = 20, show = listOf("base"))),
        one("aq_drible", "Drible parado e em movimento", 4, "Prepara a coordenação, as mãos e o controle de bola.", "Em pé com uma bola, pés afastados, joelhos um pouco dobrados e olhar para a frente.",
            listOf("Drible parado com a mão direita, com a bola perto do corpo.", "Use as pontas dos dedos. Depois, troque para a mão esquerda.", "Caminhe devagar enquanto dribla, por alguns metros.", "Volte driblando com a outra mão."),
            listOf("Não bata na bola com a palma da mão.", "Não olhe para o chão o tempo todo.", "Mantenha o controle e a postura."),
            Part("drible", "Parado, mão direita", "Drible parado com a mão direita.", seconds = 15), Part("drible_e", "Parado, mão esquerda", "Agora com a esquerda.", seconds = 15), Part("anda_drible", "Andando, mão direita", "Caminhe driblando com a direita.", seconds = 15), Part("anda_drible_e", "Andando, mão esquerda", "Volte com a esquerda.", seconds = 15)),
    )
    private val full = Drill("aq_completo", "Aquecimento completo", "Os 15 exercícios em ordem: primeiro a mobilidade, depois o corpo, por fim a bola.", Group.WARM,
        steps = STAGES.mapIndexed { i, s -> "Etapa ${i + 1}, $s: " + each.filter { it.warm!!.stage == i + 1 }.joinToString(", ") { it.name.lowercase() } + "." },
        warm = Warm(0, "Em pé, com espaço em volta e uma bola por perto para o final.", listOf("Pare se sentir dor.", "Siga o ritmo do boneco, sem pressa."), each.flatMap { d -> d.warm!!.parts.map { it.inside(d) } }))
    val all = listOf(full) + each
}

fun clock(s: Int) = "%d:%02d".format(s / 60, s % 60)

/** O boneco num trecho do aquecimento, [t] segundos depois de começar, com as setas e os destaques nas juntas certas. */
@Composable fun WarmScene(part: Part, t: () -> Float, modifier: Modifier = Modifier, still: Boolean = false, scale: Float = .9f, foot: Float = .9f, marks: Boolean = true, fit: androidx.compose.ui.unit.Dp? = null) {
    val ctx = LocalContext.current; val m = remember(part.clip) { Athlete.meta(ctx, part.clip) }; val j = remember(part.clip) { Athlete.joints(ctx, part.clip) }
    fun at(s: Float): Int { val i = if (part.rest) 0 else if (still) m.still else (s * m.fps).toInt() % m.n; return if (part.back) (m.n - i) % m.n else i }
    var px by remember { mutableIntStateOf(0) }; var img by remember(part.clip) { mutableStateOf<ImageBitmap?>(null) }; var seen by remember(part.clip) { mutableIntStateOf(0) }; val look = Athlete.look; val suit = Athlete.coach; val now by rememberUpdatedState(t)
    val ready = px > 0; val small = px < 130
    // Só recomeça se o tamanho do quadro muda de verdade: recomeçar a cada aproximação jogava fora o que já estava quase pronto.
    LaunchedEffect(part, ready, small, look, suit) { if (ready) snapshotFlow { at(now()) }.conflate().collect { i -> withContext(Dispatchers.IO) { Athlete.frame(ctx, part.clip, i, px, look, suit) }?.let { img = it; seen = i } } }
    val court = LocalCourt.current
    Canvas(modifier.clipToBounds()) {
        // As marcas seguem o quadro que está na tela ([seen]): num celular lento elas não se adiantam ao boneco.
        // O chão fica parado e o jogador, sempre de corpo inteiro no mesmo nível: nada de aproximar nem de correr o piso.
        val i = seen; val fx = size.width / 2; val fy = size.height * foot
        // Percurso com cones: a imagem é larga e cabe inteira de um lado ao outro; na miniatura, só o meio dela.
        val tall = if (fit != null) fitted(if (still) m.high0 else maxOf(m.high, 2.05f), if (m.span != null) .5f else maxOf(m.wide0 / 2, .5f), foot, fit.toPx()) * size.height * .72f / 1.9f else size.height * .72f * scale / 1.9f; val u = m.span?.let { minOf(tall, size.width / (if (still) it * .5f else it)) } ?: tall
        backdrop(foot, court)
        val hh = u * m.ortho; val ww = m.span?.let { it * u } ?: (hh * .8f); val want = hh.toInt().coerceIn(120, 900); if (want != px && (px == 0 || kotlin.math.abs(want - px) > 160)) px = want
        fun p(k: String, n: Int = i): Offset? = j[k]?.getOrNull(n)?.let { Offset(fx + it.x * u, fy - it.y * u) }
        if (marks && img != null && "quadril" in part.show && part.clip.startsWith("quadril")) track(part, j["quadril"], i, fx, fy, u, 1.9f)
        img?.let { drawImage(it, dstOffset = IntOffset((fx - ww / 2).toInt(), (fy - hh * m.floor).toInt()), dstSize = IntSize(ww.toInt(), hh.toInt()), filterQuality = FilterQuality.High) }
        if (!marks || part.rest || img == null) return@Canvas // marcas só com o boneco já na tela
        val w = (.028f * u).coerceAtLeast(2.5f)
        for (n in part.show) when (n) {
            "bola" -> track(part, j["bola"], i, fx, fy, u, 1f)
            "topo" -> track(part, j["topo"], i, fx, fy, u, 1f, Offset(0f, .12f))
            // A cabeça gira: a seta anda por cima, no sentido do olhar.
            "giro" -> { val x = (j["nariz"]?.getOrNull(i)?.x ?: 0f) / .173f; val c = Offset(fx, fy - 1.92f * u); val r = Size(.40f * u, .10f * u); drawArc(Cyan.copy(alpha = .55f), 20f, 140f, false, c - Offset(r.width, r.height), Size(r.width * 2, r.height * 2), style = Stroke(w, cap = StrokeCap.Round))
                val a = (90 - 70 * x) * Math.PI / 180; val q = c + Offset((r.width * kotlin.math.cos(a)).toFloat(), (r.height * kotlin.math.sin(a)).toFloat()); drawCircle(Lime, w * 2.2f, q) }
            "quadril" -> if (!part.clip.startsWith("quadril")) track(part, j["quadril"], i, fx, fy, u, 1f, Offset(-.42f, 0f))
            // Joelho na linha do pé.
            "linha" -> for (q in listOf("_l", "_r")) { val a = p("joelho$q"); val b = p("ponta$q"); if (a != null && b != null) { drawLine(Lime, a, b, w, StrokeCap.Round); for (e in listOf(a, b)) { drawCircle(Dark.copy(alpha = .5f), w * 2.3f, e); drawCircle(Lime, w * 1.7f, e) } } }
            "lado" -> { val h = j["quadril"]; if (h != null) { val dx = h[(i + 1) % h.size].x - h[(i - 1 + h.size) % h.size].x; val d = if (dx >= 0) 1 else -1; for (q in 0..2) { val c = Offset(fx + d * (.45f + .2f * q) * u, fy + .1f * u); arrowAt(c, .07f * u, d, Lime.copy(alpha = .35f + .3f * q)) } } }
            // Quadril baixo: a linha que não se passa.
            "base" -> p("quadril")?.let { c -> drawLine(Lime.copy(alpha = .8f), c + Offset(-.85f * u, 0f), c + Offset(-.40f * u, 0f), w, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 3))); drawLine(Lime.copy(alpha = .8f), c + Offset(.40f * u, 0f), c + Offset(.85f * u, 0f), w, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 3))) }
            else -> for (q in if (n.endsWith("_l") || n.endsWith("_r")) listOf("") else listOf("_l", "_r")) track(part, j[n + q], i, fx, fy, u, 1f)
        }
    }
}

/** O caminho que uma junta faz, com a seta no sentido do movimento e o ponto onde ela está agora. */
private fun DrawScope.track(part: Part, pts: List<Offset>?, i: Int, fx: Float, fy: Float, u: Float, grow: Float, shift: Offset = Offset.Zero) {
    if (pts.isNullOrEmpty()) return
    val c = Offset(pts.sumOf { it.x.toDouble() }.toFloat() / pts.size, pts.sumOf { it.y.toDouble() }.toFloat() / pts.size)
    fun at(n: Int): Offset { val q = pts[((n % pts.size) + pts.size) % pts.size]; val g = c + (q - c) * grow + shift; return Offset(fx + g.x * u, fy - g.y * u) }
    val w = .016f * u.coerceAtMost(size.height * .7f); val span = pts.maxOf { (it - c).getDistance() } * u * grow; val here = at(i); val d = if (part.back) -1 else 1
    if (span > w * 3) { drawPath(Path().apply { moveTo(at(0).x, at(0).y); for (n in 1 until pts.size) lineTo(at(n).x, at(n).y); close() }, Cyan.copy(alpha = .75f), style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Ponta da seta um pouco à frente do ponto.
        val a = at(i + d * 4); val b = at(i + d * 6); val v = b - a; val len = v.getDistance(); if (len > .5f) { val e = v / len; val n = Offset(-e.y, e.x); val s = w * 3.4f; drawPath(Path().apply { val tip = a + e * s; moveTo(tip.x, tip.y); val l = a - e * (s * .5f) + n * (s * .85f); lineTo(l.x, l.y); val r = a - e * (s * .5f) - n * (s * .85f); lineTo(r.x, r.y); close() }, Cyan) } }
    drawCircle(Lime.copy(alpha = .28f), w * 4.2f, here); drawCircle(Lime, w * 1.9f, here)
}

/** Quanto a demonstração de controle de bola fica em cada trecho: uma volta lenta e outras no ritmo normal, sempre inteiras. */
private fun shown(p: Part): Float = when { p.lap >= 5f -> p.lap; p.lap >= 3f -> p.lap * 2; else -> p.lap * (2 + kotlin.math.ceil((7f - 2 * p.lap) / p.lap).toInt().coerceAtLeast(1)) }

/** A mesma etiqueta de [words], quando o texto fica fora do desenho. */
@Composable internal fun Tag(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(), modifier.background(Color(0xFF0D0F12).copy(alpha = .8f), RoundedCornerShape(7.dp)).padding(horizontal = 9.dp, vertical = 4.dp), Color.White, fontSize = 17.sp, lineHeight = 21.sp, fontFamily = Board, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)

/** Miniatura ou demonstração: passa por todos os trechos, um pouco de cada. */
@Composable fun WarmDemo(d: Drill, modifier: Modifier, run: Boolean, scale: Float, foot: Float, fit: androidx.compose.ui.unit.Dp? = null) { val w = d.warm!!; val l = remember(d) { w.parts.filter { !it.rest } }; val clock = rememberClock(run, 0f)
    // Controle de bola: a primeira volta sai na metade da velocidade, para dar para ver a técnica; depois, voltas inteiras no ritmo normal.
    val slow = w.set.isNotEmpty(); val each = 5.2f; var n = 0; var t0 = clock.value; var lead = 0f
    if (slow) { val spans = l.map(::shown); t0 = clock.value % spans.sum()
        while (n < l.lastIndex && t0 >= spans[n]) { t0 -= spans[n]; n++ }
        lead = if (l[n].lap >= 3f) 0f else l[n].lap * 2 }
    else { n = (clock.value / each).toInt() % l.size; t0 = clock.value % each }
    if (!run) n = 0; val easy = run && t0 < lead; val now by rememberUpdatedState(if (t0 < lead) t0 / 2 else t0 - lead / 2)
    Box(modifier) { WarmScene(l[n], { now }, Modifier.fillMaxSize(), still = !run, scale = scale, foot = foot, marks = run, fit = fit)
        if (run && (l.size > 1 || easy)) Tag(if (slow) l[n].name + (if (easy) ", devagar" else "") else (l[n].of?.let { "$it: " } ?: "") + l[n].name.lowercase().let { if (l[n].of == null) it.replaceFirstChar { c -> c.uppercase() } else it }, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 24.dp, start = 76.dp, end = 20.dp)) } }

/** O que a voz diz ao começar o trecho [i]: a etapa e o exercício, quando mudam, e a instrução. */
fun List<Part>.said(i: Int): String { val p = this[i]; val was = getOrNull(i - 1); val first = was == null || was.of != p.of
    return listOfNotNull(if (p.of != null && first && was?.stage != p.stage) "Etapa ${p.stage}, ${STAGES[p.stage - 1]}." else null, if (p.of != null && first) "${p.of}." else null, p.say).joinToString(" ") }

/** Aquecimento ou controle de bola guiado: o boneco faz, a contagem acompanha e a voz avisa cada troca. Não usa a câmera: é o que resta quando não há câmera ou permissão ([GuideScreen] é a tela normal). */
@Composable fun WarmScreen(d: Drill, player: Player, store: Store, coach: Coach, done: () -> Unit) {
    KeepScreen(); val parts = d.warm!!.parts; val ball = d.warm.set.isNotEmpty(); val side = wide()
    var i by remember { mutableIntStateOf(0) }; val el = remember { mutableFloatStateOf(-3f) }; var paused by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }; var quit by remember { mutableStateOf(false) }
    var spent by remember { mutableFloatStateOf(0f) }; var saved by remember { mutableStateOf(true) }; val part = parts[i]
    fun finish() { over = true; coach.end(); coach.say(if (ball) "Exercício concluído." else "Aquecimento concluído."); saved = spent >= if (ball) 10f else d.warm.seconds * .5f; if (!saved) return; val id = store.startSession(player.id, d.id)
        store.endSession(id, spent.toInt(), spent, (if (ball) "grupo|${d.warm.set};nível|${d.warm.rank}" else listOfNotNull("etapa|" + (if (d.warm.stage == 0) "todas" else "${d.warm.stage}, ${STAGES[d.warm.stage - 1]}"), d.warm.work()?.let { (n, name) -> "${name.lowercase()}|$n" }).joinToString(";")) + ";câmera|não usada") }
    fun go(n: Int) { if (n >= parts.size) finish() else { val fresh = parts[n].of != parts[i].of; i = n; el.floatValue = if (fresh) -3f else 0f } }
    LaunchedEffect(i) { coach.say(parts.said(i)); if (i > 0 && parts[i - 1].of == parts[i].of) coach.move() }
    LaunchedEffect(paused, over, quit) { if (!paused && !over && !quit) { var z = 0L; while (true) withFrameNanos { n -> val dt = if (z == 0L) 0f else ((n - z) / 1e9f).coerceAtMost(.25f); z = n; el.floatValue += dt; if (el.floatValue > 0) { val was = spent; spent += dt; if (was < GRACE && spent >= GRACE) store.spend(d.id) }
        if (el.floatValue >= parts[i].length && !over) go(i + 1) } } }
    BackHandler { if (over) done() else quit = true }
    val ready = el.floatValue < 0; val left = kotlin.math.ceil((part.length - el.floatValue.coerceAtLeast(0f)).toDouble()).toInt()
    val bar = @Composable { m: Modifier -> Canvas(m.fillMaxWidth().height(4.dp)) { val g = 3.dp.toPx(); val n = parts.size; val total = parts.sumOf { it.length.toDouble() }.toFloat(); var x = 0f; val room = size.width - g * (n - 1)
        parts.forEachIndexed { k, p -> val w = room * p.length / total; drawRoundRect(Color.White.copy(alpha = .22f), Offset(x, 0f), Size(w, size.height), CornerRadius(9f)); val q = if (k < i || over) 1f else if (k == i) (el.floatValue / p.length).coerceIn(0f, 1f) else 0f; if (q > 0) drawRoundRect(Ball, Offset(x, 0f), Size(w * q, size.height), CornerRadius(9f)); x += w + g } } }
    val panel = @Composable { m: Modifier -> Column(m.padding(horizontal = 20.dp, vertical = 14.dp)) {
        if (over) { Text(if (ball) "Exercício concluído" else "Aquecimento concluído", color = Ink, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp); Text(if (saved) "${d.name} em ${clock(spent.toInt())}. Já está no histórico." else if (ball) "Menos de 10 segundos de prática, então" + " esta vez não entrou no histórico." else "Você pulou mais da metade, então esta vez não entrou no histórico." + if (store.counted(d.id)) USED else "", Modifier.padding(top = 4.dp, bottom = 16.dp), color = Soft, fontSize = 15.sp); BigButton("Concluir", Modifier.fillMaxWidth(), click = done) }
        else {
            Text((part.of?.let { "Etapa ${part.stage}: $it" } ?: d.name) + ".", color = Soft, fontSize = 14.sp); Text("Sem câmera: o número é o tempo, ninguém confere", color = Ball, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) { Text(part.name, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp)
                if (part.reps > 0) { Num("${(el.floatValue.coerceAtLeast(0f) / part.lap).toInt().coerceAtMost(part.reps - 1) + if (ready) 0 else 1}", Big.LIVE, Ball); Text(" de ${part.reps}", Modifier.padding(top = 14.dp), color = Soft, fontSize = 17.sp) } else Num(clock(left), Big.LIVE, if (part.rest) Cyan else Ball) }
            Text(if (part.rest) "Respire. A próxima série começa sozinha." else part.say, Modifier.padding(top = 2.dp, bottom = 14.dp), color = Soft, fontSize = 15.sp, lineHeight = 20.sp, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { BigButton(if (paused) "Continuar" else "Pausar", Modifier.weight(1f), strong = paused) { paused = !paused }; if (!ball || i < parts.lastIndex) BigButton("Pular", Modifier.weight(1f), strong = false) { go(i + 1) }; if (ball) BigButton("Concluir", Modifier.weight(1f), strong = false) { finish() } }
        } } }
    val scene = @Composable { m: Modifier -> Box(m) { WarmScene(part, { el.floatValue.coerceAtLeast(0f) }, Modifier.fillMaxSize(), scale = .98f, foot = .92f)
        if (ready && !over) Num("${kotlin.math.ceil(-el.floatValue.toDouble()).toInt().coerceIn(1, 3)}", Big.COUNT, Color.White, Modifier.align(Alignment.Center))
        Column(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(14.dp)) { bar(Modifier.padding(bottom = 10.dp)); IconBtn(Ic.CLOSE, if (ball) "Sair do exercício" else "Sair do aquecimento", color = Color.White, fill = Glass, box = 46) { if (over) done() else quit = true } } } }
    if (side) Row(Modifier.fillMaxSize().background(Card)) { scene(Modifier.weight(1.2f).fillMaxHeight()); Box(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding().verticalScroll(rememberScrollState()), Alignment.CenterStart) { panel(Modifier.fillMaxWidth()) } }
    else Column(Modifier.fillMaxSize().background(Card)) { scene(Modifier.fillMaxWidth().weight(1f)); panel(Modifier.fillMaxWidth().navigationBarsPadding()) }
    if (quit) AlertDialog({ quit = false }, { TextButton(done) { Text("Sair") } }, dismissButton = { TextButton({ quit = false }) { Text("Continuar") } }, title = { Text(if (ball) "Sair do exercício?" else "Parar o aquecimento?") }, text = { Text(if (ball) "Para guardar esta vez no histórico, toque em Concluir." + (if (store.counted(d.id)) USED else "") else "Só o aquecimento terminado entra no histórico." + if (store.counted(d.id)) USED else "") })
}

/** Na apresentação: posição inicial, execução e cuidados. */
@Composable fun WarmFacts(w: Warm, steps: List<String>) = Column {
    @Composable fun title(t: String) = Text(t, Modifier.padding(top = 22.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
    title("Posição inicial"); Text(w.start, fontSize = 16.sp, lineHeight = 22.sp)
    title(if (w.set.isNotEmpty()) "Como fazer" else if (w.stage == 0) "A ordem" else "Execução")
    steps.forEachIndexed { i, t -> Row(Modifier.padding(vertical = 7.dp)) { Box(Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).background(Raised), Alignment.Center) { Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }; Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp, lineHeight = 22.sp) } }
    title("Cuidados")
    for (t in w.care) Row(Modifier.padding(vertical = 5.dp)) { Canvas(Modifier.padding(top = 8.dp).size(7.dp)) { drawCircle(Ball) }; Text(t, Modifier.padding(start = 12.dp), fontSize = 16.sp, lineHeight = 22.sp) }
}
