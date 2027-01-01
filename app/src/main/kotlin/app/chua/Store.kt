package app.chua

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chua.core.Ratings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Player(val id: Long, val name: String, val heightCm: Int, val look: Look = Look(), /** Inativo: aparece, mas não treina (time sem vaga). */ val active: Boolean = true)
/** Conta de time sem ninguém escolhido. */
val NOBODY = Player(-1L, "Técnico", 170)
data class SavedShot(
    val id: Long, val tMs: Long, val made: Boolean, val spot: Spot?, val release: Float?, val entry: Float?,
    val peak: Float?, /** Pontos x,y em larguras de aro, com o aro na origem. */ val arc: List<Pair<Float, Float>>,
    /** De onde saiu, em metros a partir do aro: x para a esquerda de quem olha a cesta, y para dentro da quadra. */ val x: Float? = null, val y: Float? = null,
)
data class Session(val id: Long, val player: Long, val drill: String, val start: Long, val seconds: Int, val score: Float?, val made: Int, val total: Int, val detail: String = "", val work: Work? = null) {
    val day: LocalDate get() = dayOf(start)
}

/** Segundos de exercício até gastar a vez da semana no plano grátis: quem abriu sem querer ainda pode sair. */
const val GRACE = 10
/** Dentro deste tempo, o começo e o fim são do mesmo treino: um uso só. */
private const val AGAIN = 3 * 3600_000L

/** Código do convidado de um desafio, que não está na lista de jogadores. */
const val GUEST = -1L

/** Tudo fica no aparelho. Cada arremesso é gravado na hora, então fechar o app não perde o treino. */
class Store(private val ctx: Context) : SQLiteOpenHelper(ctx, "chua.db", null, 7) {
    private val prefs = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val resolver = ctx.contentResolver
    init { prefs.getString("hora_certa", null)?.split("|")?.let { if (it.size == 2 && it[0].toIntOrNull()?.let { b -> b >= 0 && b == boot() } == true) TrueTime.gap = it[1].toLongOrNull() } }
    /** Muda a cada gravação, para as telas relerem. */
    var version by mutableIntStateOf(0)
        private set

    private fun flag(key: String, def: Boolean) = object {
        var v by mutableStateOf(prefs.getBoolean(key, def))
        fun set(n: Boolean) { v = n; prefs.edit().putBoolean(key, n).apply() }
    }
    private val arcP = flag("arco", true); private val skelP = flag("esqueleto", false); private val histP = flag("historico_arcos", false)
    private val introP = flag("voz_explica", true); /** A voz que explica o exercício antes de começar. */ var introVoice get() = introP.v; set(v) = introP.set(v)
    private val voiceP = flag("voz", true); private val soundP = flag("som", true); private val sideP = flag("camera_lado", false)
    var showArc get() = arcP.v; set(v) = arcP.set(v)
    var showSkeleton get() = skelP.v; set(v) = skelP.set(v)
    /** Mostra juntos os arcos de todos os arremessos do treino. */
    var arcHistory get() = histP.v; set(v) = histP.set(v)
    var voice get() = voiceP.v; set(v) = voiceP.set(v)
    var sound get() = soundP.v; set(v) = soundP.set(v)
    /** Câmera de lado para o arremesso: só assim os ângulos medidos na imagem valem. */
    var sideView get() = sideP.v; set(v) = sideP.set(v)
    private val recVoiceP = flag("grava_voz", true); private val recNetP = flag("grava_cesta", true); private val recFireP = flag("grava_fogo", true); private val recCallP = flag("grava_apito", true)
    /** Na gravação do treino: o que entra no vídeo, à parte do que toca durante o treino. */
    private val recAllP = flag("grava_tudo", false); /** O vídeo guarda o treino inteiro, sem corte; senão, só os lances. */ var recAll get() = recAllP.v; set(v) = recAllP.set(v)
    private var pinV by mutableStateOf(PinStyle.entries.firstOrNull { it.id == prefs.getString("pino", null) } ?: PinStyle.NAME); /** O que vai em cima da cabeça de cada jogador. */ var pin get() = pinV; set(v) { pinV = v; prefs.edit().putString("pino", v.id).apply() }
    var recVoice get() = recVoiceP.v; set(v) = recVoiceP.set(v)
    var recNet get() = recNetP.v; set(v) = recNetP.set(v)
    var recFire get() = recFireP.v; set(v) = recFireP.set(v)
    var recCall get() = recCallP.v; set(v) = recCallP.set(v)
    /** Treinos em que o jogador ligou a gravação: cada exercício deles começa gravando. */
    var recPlans by mutableStateOf(prefs.getString("treinos_gravar", "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }.toSet()); private set
    fun recPlan(id: Long, on: Boolean) { recPlans = if (on) recPlans + id else recPlans - id; prefs.edit().putString("treinos_gravar", recPlans.joinToString(",")).apply() }
    /** O treino escolhido por cada jogador na tela inicial; nulo mostra todos os exercícios. */
    private val chosen = androidx.compose.runtime.mutableStateMapOf<Long, Long>()
    fun chosenPlan(player: Long): Long? = (chosen[player] ?: prefs.getLong("treino_escolhido_$player", 0L)).takeIf { it != 0L }
    fun choosePlan(player: Long, plan: Long?) { chosen[player] = plan ?: 0L; prefs.edit().putLong("treino_escolhido_$player", plan ?: 0L).apply() }
    private val cheerP = flag("apoio", true); /** A voz que incentiva e corrige durante o exercício. */ var cheer get() = cheerP.v; set(v) = cheerP.set(v)
    private val miniP = flag("miniatura", true); /** O boneco pequeno, no canto, durante o exercício. */ var mini get() = miniP.v; set(v) = miniP.set(v)
    /** Cores feitas à mão no personagem e guardadas para usar em qualquer jogador do time (até 16, a mais nova primeiro). */
    var teamColors by mutableStateOf(prefs.getString("cores_time", "").orEmpty().split(",").mapNotNull { it.toIntOrNull(16) }); private set
    fun keepColor(c: Int) { teamColors = (listOf(c and 0xFFFFFF) + teamColors.filter { it != c and 0xFFFFFF }).take(16); prefs.edit().putString("cores_time", teamColors.joinToString(",") { "%06x".format(it) }).apply() }
    fun dropColor(c: Int) { teamColors = teamColors.filter { it != c }; prefs.edit().putString("cores_time", teamColors.joinToString(",") { "%06x".format(it) }).apply() }
    /** Voz escolhida em Ajustes: vazio = a padrão do celular; "tts:nome" = outra voz do celular; senão, uma voz natural do servidor. */
    var voiceId by mutableStateOf(prefs.getString("voz_id", "") ?: ""); private set
    var voiceName by mutableStateOf(if (voiceId == TEC) "Técnico" else prefs.getString("voz_nome", "") ?: ""); private set
    fun pickVoice(id: String, name: String) { voiceId = id; voiceName = name; prefs.edit().putString("voz_id", id).putString("voz_nome", name).apply() }
    private val lightP = flag("claro", false)
    /** Tema claro; o escuro é o padrão. */
    var light get() = lightP.v; set(v) = lightP.set(v)
    private var currentId by mutableStateOf(prefs.getLong("jogador", 1L))

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE player(id INTEGER PRIMARY KEY, name TEXT NOT NULL, height INTEGER NOT NULL, look TEXT, active INTEGER NOT NULL DEFAULT 1, remote TEXT)")
        db.execSQL("CREATE TABLE session(id INTEGER PRIMARY KEY, player INTEGER NOT NULL, drill TEXT NOT NULL, start INTEGER NOT NULL, seconds INTEGER NOT NULL DEFAULT 0, score REAL, detail TEXT, uid TEXT, synced INTEGER NOT NULL DEFAULT 0, work INTEGER, workTitle TEXT, workTotal INTEGER, round TEXT)")
        db.execSQL("CREATE TABLE shot(id INTEGER PRIMARY KEY, session INTEGER NOT NULL, t INTEGER NOT NULL, made INTEGER NOT NULL, spot TEXT, release REAL, entry REAL, peak REAL, arc TEXT, x REAL, y REAL)")
        db.execSQL("CREATE INDEX shot_session ON shot(session)")
        db.execSQL("INSERT INTO player(id,name,height) VALUES(1,'Jogador 1',170)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) { if (o < 7) for (c in listOf("work INTEGER", "workTitle TEXT", "workTotal INTEGER", "round TEXT")) db.execSQL("ALTER TABLE session ADD COLUMN $c"); if (o < 6) { db.execSQL("ALTER TABLE session ADD COLUMN uid TEXT"); db.execSQL("ALTER TABLE session ADD COLUMN synced INTEGER NOT NULL DEFAULT 0"); db.execSQL("UPDATE session SET uid=lower(hex(randomblob(16)))") }; if (o < 5) { db.execSQL("ALTER TABLE player ADD COLUMN active INTEGER NOT NULL DEFAULT 1"); db.execSQL("ALTER TABLE player ADD COLUMN remote TEXT") }; if (o < 2) db.execSQL("ALTER TABLE session ADD COLUMN detail TEXT"); if (o < 3) { db.execSQL("ALTER TABLE shot ADD COLUMN x REAL"); db.execSQL("ALTER TABLE shot ADD COLUMN y REAL") }; if (o < 4) db.execSQL("ALTER TABLE player ADD COLUMN look TEXT") }

    // ---- jogadores
    fun players(): List<Player> { version; return query("SELECT id,name,height,look,active FROM player WHERE remote IS NULL OR remote NOT LIKE 'conta:%' ORDER BY id") { Player(it.getLong(0), it.getString(1), it.getInt(2), Look.of(it.getString(3)), it.getInt(4) == 1) } }
    fun setActive(p: Player, on: Boolean) { writableDatabase.update("player", ContentValues().apply { put("active", if (on) 1 else 0) }, "id=${p.id}", null); version++ }

    // ---- plano
    var plan by mutableStateOf(Plan.read(prefs.getString("plano", null)))
        private set
    fun savePlan(p: Plan) { plan = p; prefs.edit().putString("plano", p.write()).apply() }
    /** Quantos jogadores ainda cabem; no plano individual ou grátis, só o próprio jogador. */
    fun seatsLeft(): Int = if (BuildConfig.API_URL.isBlank()) 99 else if (plan.tierAt() == Tier.TEAM) maxOf(0, plan.seats - players().count { it.active }) else if (players().isEmpty()) 1 else 0
    fun seatsNote(): String? = if (BuildConfig.API_URL.isBlank()) null else when (plan.tierAt()) {
        Tier.TEAM -> seatsLeft().let { if (it == 0) "Todas as ${plan.seats} vagas do plano estão ocupadas. Desative um jogador para ativar ou criar outro." else "Ainda cabem $it de ${plan.seats} jogadores no plano." }
        else -> "Esta conta é de um jogador só. No plano de time, o técnico adiciona os atletas."
    }
    /** Conta de time: quem treina é sempre um atleta, nunca a conta do técnico. */
    val team get() = BuildConfig.API_URL.isNotBlank() && plan.tierAt() == Tier.TEAM
    /** Quem pode treinar neste aparelho: no time, só os atletas ativos. */
    fun trainers(): List<Player> = if (!team) players() else remotes().let { r -> players().filter { it.active && r[it.id]?.startsWith("m") == true } }
    /** Quem treina agora. No time, [NOBODY] até alguém ser escolhido. */
    val player: Player get() = if (team) trainers().firstOrNull { it.id == currentId } ?: NOBODY else players().let { l -> l.firstOrNull { it.id == currentId } ?: l.first() }
    /** Escolhe quem treina; nulo tira a escolha (só no time). */
    fun select(p: Player?) { currentId = p?.id ?: NOBODY.id; prefs.edit().putLong("jogador", currentId).apply() }
    fun addPlayer(name: String, height: Int): Player {
        val id = writableDatabase.insertOrThrow("player", null, ContentValues().apply { put("name", name); put("height", height) })
        version++; return Player(id, name, height)
    }
    fun savePlayer(p: Player) { writableDatabase.update("player", ContentValues().apply { put("name", p.name); put("height", p.heightCm); put("look", p.look.code()) }, "id=${p.id}", null); version++ }

    // ---- treinos
    /** O exercício que vai começar faz parte de um treino do técnico: exercício e treino. Vale uma vez só; repetir na hora é treino livre. */
    var next: Pair<String, Work>? = null
    fun startSession(player: Long, drill: String): Long { val w = next?.takeIf { it.first == drill }?.second; next = null
        return writableDatabase.insertOrThrow("session", null, ContentValues().apply { put("player", player); put("drill", drill); put("start", System.currentTimeMillis()); put("uid", java.util.UUID.randomUUID().toString()); put(w) }) }
    private fun ContentValues.put(w: Work?) { if (w != null) { put("work", w.plan); put("workTitle", w.title); put("workTotal", w.total); put("round", w.round) } }
    private fun Cursor.work(i: Int): Work? = if (isNull(i) || isNull(i + 3)) null else Work(getLong(i), getString(i + 1).orEmpty(), getInt(i + 2), getString(i + 3))
    /** As vezes em que o jogador fez um treino do técnico, contando o que ele apagou do histórico. */
    fun rounds(player: Long, plan: Long): List<Lap> { version
        val l = query("SELECT round,start,drill FROM session s WHERE player=$player AND work=$plan AND round IS NOT NULL AND (score IS NOT NULL OR EXISTS(SELECT 1 FROM shot WHERE session=s.id))") { Triple(it.getString(0), it.getLong(1), it.getString(2)) }
        val gone = erasedRounds().filter { it[0] == "$player" && it[1] == "$plan" }.map { Triple(it[2], it[3].toLong(), it[4]) }
        return (l + gone).groupBy { it.first }.map { (r, x) -> Lap(r, x.minOf { it.second }, x.map { it.third }.toSet()) }.sortedByDescending { it.start } }
    private fun erasedRounds(): List<List<String>> = text("rodadas_apagadas").orEmpty().split(";").map { it.split("|") }.filter { it.size == 5 && it[3].toLongOrNull() != null }
    /** Fecha o treino. Sem arremesso nem pontuação, não guarda nada. */
    fun endSession(id: Long, seconds: Int, score: Float? = null, detail: String = "") {
        val n = query("SELECT COUNT(*) FROM shot WHERE session=$id") { it.getInt(0) }.first()
        if (n == 0 && score == null) writableDatabase.delete("session", "id=$id", null)
        else { query("SELECT drill FROM session WHERE id=$id") { it.getString(0) }.firstOrNull()?.let { spend(it) }
            writableDatabase.update("session", ContentValues().apply { put("seconds", seconds); put("score", score); put("detail", detail); put("synced", 0) }, "id=$id", null) }
        version++
    }
    /** O convidado de um desafio joga e aparece no placar, mas não é jogador da conta: nada dele fica guardado. */
    fun forgetGuests() { writableDatabase.run { execSQL("DELETE FROM shot WHERE session IN (SELECT id FROM session WHERE player=$GUEST)"); delete("session", "player=$GUEST", null) } }
    /** Conta excluída: apaga jogadores, treinos e arremessos deste celular e recomeça com um jogador novo. */
    fun wipe() { XRays.wipe(ctx); writableDatabase.run { delete("shot", null, null); delete("session", null, null); delete("player", null, null) }; select(addPlayer("Jogador 1", 170)) }
    /** Apaga treinos do histórico. O servidor é avisado na próxima sincronia, e o treino apagado ainda conta no limite da semana. */
    fun deleteSessions(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val week = System.currentTimeMillis() - 8 * Plan.DAY; val used = usedUp().filter { it.third > week }.toMutableList(); val gone = text("apagar_servidor").orEmpty().split(",").filter { it.isNotEmpty() }.toMutableList()
        val old = System.currentTimeMillis() - 61 * Plan.DAY; val laps = erasedRounds().filter { it[3].toLong() > old }.toMutableList()
        val db = writableDatabase; db.beginTransaction()
        try {
            for (id in ids) {
                query("SELECT player,work,round,start,drill FROM session WHERE id=$id AND round IS NOT NULL") { c -> laps += (0..4).map { c.getString(it) } }
                query("SELECT player,drill,start,uid FROM session WHERE id=$id") { c -> if (c.getLong(2) > week) used += Triple(c.getLong(0), c.getString(1), c.getLong(2)); c.getString(3)?.let { gone += it } }
                query("SELECT id FROM shot WHERE session=$id") { c -> XRays.drop(ctx, c.getLong(0)) }
                db.delete("shot", "session=$id", null); db.delete("session", "id=$id", null)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        putText("usados", used.joinToString(";") { "${it.first}|${it.second}|${it.third}" }); putText("apagar_servidor", gone.joinToString(",")); putText("rodadas_apagadas", laps.joinToString(";") { it.joinToString("|") }); version++
    }
    /** O que já foi feito de graça neste celular. Vale para qualquer conta: criar outra não recomeça a semana. */
    private fun freeUses(): List<Pair<String, Long>> = text("gratis_feitos").orEmpty().split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 2 }?.let { l -> l[1].toLongOrNull()?.let { l[0] to it } } }
    private fun freeUse(u: Pair<String, Long>) { val week = if (TrueTime.gap == null) 0L else TrueTime.now() - 8 * Plan.DAY; putText("gratis_feitos", (freeUses().filter { it.second > week } + u).joinToString(";") { "${it.first}|${it.second}" }) }
    // ---- usos do plano grátis: contam quando o treino começa de verdade, não quando termina. Assim, sair antes do fim não devolve a vez.
    private class Use(val email: String, val drill: String, val at: Long, val sent: Boolean)
    private val me get() = text("conta_email").orEmpty().lowercase()
    private fun uses(): List<Use> = text("usos_conta").orEmpty().split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 4 }?.let { l -> l[2].toLongOrNull()?.let { Use(l[0], l[1], it, l[3] == "1") } } }
    /** Os velhos só saem com a hora certa: com o relógio do celular adiantado, sairiam antes do tempo. */
    private fun keepUses(l: List<Use>) { val week = if (TrueTime.gap == null) 0L else TrueTime.now() - 8 * Plan.DAY; putText("usos_conta", l.filter { it.at > week }.joinToString(";") { "${it.email}|${it.drill}|${it.at}|${if (it.sent) 1 else 0}" }.ifEmpty { null }) }
    /** Muda a cada uso gasto, para avisar o servidor na hora. */ var spent by mutableIntStateOf(0); private set
    private val onFree get() = BuildConfig.API_URL.isNotBlank() && plan.tierAt() == Tier.FREE
    /** Gasta a vez da semana. Chamado no primeiro arremesso ou aos [GRACE] segundos de exercício; de novo no fim, sem contar duas vezes. */
    fun spend(drill: String) { if (!onFree || counted(drill)) return; val now = TrueTime.now(); freeUse(drill to now); keepUses(uses() + Use(me, drill, now, false)); spent++ }
    /** Este exercício, aberto há pouco, já gastou a vez da semana. */
    fun counted(drill: String): Boolean { if (!onFree) return false; val now = TrueTime.now(); return uses().any { it.email == me && it.drill == drill && now - it.at in 0..AGAIN } }
    /** Usos desta conta que o servidor ainda não sabe. */
    fun unsentUses(): List<Pair<String, Long>> = uses().filter { !it.sent && it.email == me }.map { it.drill to it.at }
    fun sentUses(l: List<Pair<String, Long>>) = keepUses(uses().map { if (it.email == me && (it.drill to it.at) in l) Use(it.email, it.drill, it.at, true) else it })
    /** O que o servidor sabe desta conta: apagar os dados do app ou trocar de celular não recomeça a semana. */
    fun mergeUses(l: List<Pair<String, Long>>) { val have = uses(); val new = l.filter { (d, t) -> have.none { it.email == me && it.drill == d && kotlin.math.abs(it.at - t) < AGAIN } }; if (new.isNotEmpty()) keepUses(have + new.map { Use(me, it.first, it.second, true) }) }
    /** O aviso, antes de começar, de quando a vez da semana é gasta. Nulo em plano pago ou se o treino está bloqueado. */
    fun freeNote(d: Drill): String? = if (!onFree || blocked(d) != null) null else if (Drills.shoots(d.id)) "Plano grátis: 1 treino de arremesso por semana. Conta no primeiro arremesso, mesmo se você sair."
        else "Plano grátis: 1 exercício de ${d.group.title} por semana. Conta depois de $GRACE segundos, mesmo se você sair."
    /** Aprende a hora certa com a resposta do servidor. O número da vez em que o celular ligou diz se a conta ainda vale. */
    fun learnTime(server: Long) { if (server <= 0) return; val gap = server - android.os.SystemClock.elapsedRealtime(); val old = TrueTime.gap; TrueTime.gap = gap; if (old != null && kotlin.math.abs(old - gap) <= 5000) return; putText("hora_certa", "${boot()}|$gap")
        // Uso anotado com o relógio adiantado passa para agora: não prende a pessoa além dos 7 dias.
        val now = TrueTime.now(); if (uses().any { it.at > now }) keepUses(uses().map { if (it.at > now) Use(it.email, it.drill, now, it.sent) else it })
        if (freeUses().any { it.second > now }) putText("gratis_feitos", freeUses().joinToString(";") { "${it.first}|${minOf(it.second, now)}" }) }
    /** Um código deste aparelho, que não diz quem é a pessoa: só serve para o limite grátis valer para o celular, e não para cada conta nova. */
    val device: String by lazy { val id = android.provider.Settings.Secure.getString(resolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty(); if (id.isEmpty()) "" else java.security.MessageDigest.getInstance("SHA-256").digest("labs:$id".toByteArray()).joinToString("") { "%02x".format(it) } }
    /** O que o servidor sabe deste aparelho, de qualquer conta. */
    fun mergeDevice(l: List<Pair<String, Long>>) { val have = freeUses(); l.filter { (d, t) -> have.none { it.first == d && kotlin.math.abs(it.second - t) < AGAIN } }.forEach { freeUse(it) } }
    private fun boot() = android.provider.Settings.Global.getInt(resolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    private fun usedUp(): List<Triple<Long, String, Long>> = text("usados").orEmpty().split(";").mapNotNull { x -> x.split("|").takeIf { it.size == 3 }?.let { Triple(it[0].toLong(), it[1], it[2].toLong()) } }
    /** Apagados aqui que o servidor ainda não sabe. */
    var toErase: List<String> get() = text("apagar_servidor").orEmpty().split(",").filter { it.isNotEmpty() }; set(v) = putText("apagar_servidor", v.joinToString(",").ifEmpty { null })
    fun addShot(session: Long, s: SavedShot): Long = writableDatabase.insertOrThrow("shot", null, ContentValues().apply {
        put("session", session); put("t", s.tMs); put("made", if (s.made) 1 else 0); put("spot", s.spot?.name)
        put("release", s.release); put("entry", s.entry); put("peak", s.peak)
        put("arc", s.arc.joinToString(";") { "%.2f,%.2f".format(java.util.Locale.US, it.first, it.second) })
    })
    fun setPlace(shot: Long, spot: Spot?, x: Float, y: Float) { writableDatabase.update("shot", ContentValues().apply { put("spot", spot?.name); put("x", x); put("y", y) }, "id=$shot", null) }
    fun setMade(shot: Long, made: Boolean) { writableDatabase.update("shot", ContentValues().apply { put("made", if (made) 1 else 0) }, "id=$shot", null); writableDatabase.execSQL("UPDATE session SET synced=0 WHERE id=(SELECT session FROM shot WHERE id=$shot)") }
    /** Refaz os pontos do desafio depois de uma correção no histórico. */
    fun rescore(session: Long) { val l = shots(session); writableDatabase.update("session", ContentValues().apply { put("score", app.chua.core.Contest.score(l.map { it.made }).toFloat()); put("synced", 0) }, "id=$session", null); version++ }
    fun deleteShot(id: Long) { XRays.drop(ctx, id); writableDatabase.delete("shot", "id=$id", null) }

    fun sessions(player: Long): List<Session> {
        version
        return query("SELECT s.id,s.player,s.drill,s.start,s.seconds,s.score,(SELECT COUNT(*) FROM shot WHERE session=s.id AND made=1),(SELECT COUNT(*) FROM shot WHERE session=s.id) n,s.detail,s.work,s.workTitle,s.workTotal,s.round " +
            "FROM session s WHERE s.player=$player AND (n>0 OR s.score IS NOT NULL) ORDER BY s.start DESC") {
            Session(it.getLong(0), it.getLong(1), it.getString(2), it.getLong(3), it.getInt(4), if (it.isNull(5)) null else it.getFloat(5), it.getInt(6), it.getInt(7), it.getString(8).orEmpty(), it.work(9))
        }
    }
    /** Quando o treino começou. */ fun startOf(session: Long): Long = query("SELECT start FROM session WHERE id=$session") { it.getLong(0) }.firstOrNull() ?: 0L
    fun shots(session: Long) = readShots("session=$session ORDER BY id")
    fun recentShots(player: Long, limit: Int) = readShots("session IN (SELECT id FROM session WHERE player=$player) ORDER BY id DESC LIMIT $limit")
    private fun readShots(where: String): List<SavedShot> {
        version
        return query("SELECT id,t,made,spot,release,entry,peak,arc,x,y FROM shot WHERE $where") { c ->
            fun f(i: Int) = if (c.isNull(i)) null else c.getFloat(i)
            SavedShot(c.getLong(0), c.getLong(1), c.getInt(2) == 1, Spot.entries.firstOrNull { it.name == c.getString(3) }, f(4), f(5), f(6),
                c.getString(7).orEmpty().split(";").mapNotNull { p -> p.split(",").takeIf { it.size == 2 }?.let { it[0].toFloat() to it[1].toFloat() } }, f(8), f(9))
        }
    }
    // ---- conta e sincronia
    /** Pasta de arquivos do app. */ val files: java.io.File = ctx.filesDir
    fun text(key: String): String? = prefs.getString(key, null)
    fun putText(key: String, v: String?) { prefs.edit().apply { if (v == null) remove(key) else putString(key, v) }.apply() }
    fun remoteOf(p: Player): String? = query("SELECT remote FROM player WHERE id=${p.id}") { it.getString(0) }.firstOrNull()
    fun setRemote(id: Long, remote: String?) { writableDatabase.update("player", ContentValues().apply { put("remote", remote) }, "id=$id", null); version++ }
    fun playerByRemote(remote: String): Player? = query("SELECT id FROM player WHERE remote='${remote.replace("'", "")}'") { it.getLong(0) }.firstOrNull()?.let { id -> players().firstOrNull { it.id == id } }
    fun remotes(): Map<Long, String> = query("SELECT id, remote FROM player WHERE remote IS NOT NULL AND remote NOT LIKE 'conta:%'") { it.getLong(0) to it.getString(1) }.toMap()
    /** Atleta do time vindo do servidor: cria ou atualiza o jogador local. */
    fun upsertRemote(remote: String, name: String, height: Int, look: String?, active: Boolean): Long {
        val cv = ContentValues().apply { put("name", name); put("height", height); if (look != null) put("look", look); put("active", if (active) 1 else 0); put("remote", remote) }
        // Saiu do time e voltou (ou o time voltou a pagar): é o mesmo jogador, com os treinos dele.
        val id = playerByRemote(remote)?.id ?: query("SELECT id FROM player WHERE remote='${hidden(remote)}'") { it.getLong(0) }.firstOrNull()
        val out = if (id != null) { writableDatabase.update("player", cv, "id=$id", null); id } else writableDatabase.insertOrThrow("player", null, cv)
        version++; return out
    }
    private fun hidden(remote: String) = "conta:${text("conta_email").orEmpty().lowercase()}:$remote".replace("'", "")
    /** Tira o atleta da lista. Ele e os treinos ficam guardados e voltam se ele voltar ao time. */
    fun hidePlayer(id: Long, remote: String) { if (players().size <= 1) return; setRemote(id, hidden(remote)); if (currentId == id) select(players().first()) }
    /** O jogador da própria conta neste aparelho; nunca um atleta do time. */
    fun ownPlayer(): Player { val r = remotes(); return players().let { l -> l.firstOrNull { r[it.id] == "eu" } ?: l.firstOrNull { r[it.id] == null } } ?: addPlayer("Jogador 1", 170) }
    data class Outgoing(val uid: String, val player: Long, val drill: String, val start: Long, val seconds: Int, val score: Float?, val detail: String, val shots: List<SavedShot>, val work: Work? = null)
    /** Treinos terminados que ainda não foram para o servidor. */
    fun unsynced(): List<Outgoing> = query("SELECT s.id,s.uid,s.player,s.drill,s.start,s.seconds,s.score,s.detail,s.work,s.workTitle,s.workTotal,s.round FROM session s WHERE s.synced=0 AND s.uid IS NOT NULL AND s.player IN (SELECT id FROM player WHERE remote IS NULL OR remote NOT LIKE 'conta:%') AND (s.score IS NOT NULL OR EXISTS(SELECT 1 FROM shot WHERE session=s.id)) LIMIT 50") {
        Triple(it.getLong(0), it.getString(1), Outgoing(it.getString(1), it.getLong(2), it.getString(3), it.getLong(4), it.getInt(5), if (it.isNull(6)) null else it.getFloat(6), it.getString(7).orEmpty(), emptyList(), it.work(8)))
    }.map { (id, _, o) -> o.copy(shots = shots(id)) }
    fun markSynced(uids: Collection<String>) { for (u in uids) writableDatabase.update("session", ContentValues().apply { put("synced", 1) }, "uid=?", arrayOf(u)) }
    /** Treino que veio do servidor (de outro celular). Já existe: não duplica. */
    fun importSession(player: Long, uid: String, drill: String, start: Long, seconds: Int, score: Float?, detail: String, shots: List<SavedShot>, work: Work? = null): Boolean {
        // Só conta como repetido se for desta conta: a cópia guardada de outra conta deste celular não pode esconder o treino.
        if (query("SELECT 1 FROM session WHERE uid='${uid.replace("'", "")}' AND player IN (SELECT id FROM player WHERE remote IS NULL OR remote NOT LIKE 'conta:%')") { 1 }.isNotEmpty()) return false
        val db = writableDatabase; db.beginTransaction()
        try {
            val id = db.insertOrThrow("session", null, ContentValues().apply { put("player", player); put("drill", drill); put("start", start); put("seconds", seconds); put("score", score); put("detail", detail); put("uid", uid); put("synced", 1); put(work) })
            for (x in shots) { val sid = addShot(id, x); if (x.x != null && x.y != null) setPlace(sid, x.spot, x.x, x.y) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        version++; return true
    }
    /**
     * Outra conta entrou neste celular: os jogadores e treinos da anterior ficam guardados à parte (marcados com o e-mail dela)
     * e voltam quando ela entrar de novo. Assim uma conta nova começa sem treinos e não gasta o limite da semana.
     */
    fun switchAccount(old: String, new: String) {
        if (old.equals(new, true)) return
        val db = writableDatabase; db.beginTransaction()
        try {
            db.execSQL("UPDATE player SET remote='conta:'||?||':'||COALESCE(remote,'') WHERE remote IS NULL OR remote NOT LIKE 'conta:%'", arrayOf(old.lowercase()))
            val mark = "conta:${new.lowercase()}:"
            db.execSQL("UPDATE player SET remote=NULLIF(substr(remote,?),'') WHERE substr(remote,1,?)=?", arrayOf<Any>(mark.length + 1, mark.length, mark))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        version++
        select(players().firstOrNull() ?: addPlayer("Jogador 1", 170))
    }
    /** Quando a conta foi criada: treinos de antes, feitos neste celular, não contam no limite da semana. */
    var since: Long get() = text("conta_desde")?.toLongOrNull() ?: 0L; set(v) = putText("conta_desde", "$v")
    /**
     * Por que este treino não pode começar agora, ou null se pode.
     * Grátis: um treino de arremesso e um exercício de cada categoria a cada 7 dias, contados do último que foi feito. Atleta inativo não treina.
     */
    fun blocked(d: Drill, p: Player = player, now: Long = TrueTime.now()): Block? {
        if (team && p.id == NOBODY.id) return Block("Na conta de time, o treino é sempre de um atleta.", null, choose = true)
        if (!p.active) return Block("${p.name} está inativo no time. Ative o atleta nos Ajustes para treinar.", null)
        // Sem servidor ligado nesta versão, não há como assinar: nada é limitado.
        if (BuildConfig.API_URL.isBlank() || plan.tierAt() != Tier.FREE) return null
        val shoot = Drills.shoots(d.id)
        fun same(id: String) = Drills.byIdOrNull(id)?.let { if (shoot) Drills.shoots(id) else !Drills.shoots(id) && it.group == d.group } == true
        val done = (sessions(p.id).map { it.drill to it.start } + usedUp().filter { it.first == p.id }.map { it.second to it.third }).filter { TrueTime.gap == null || it.second <= now + 60_000 } + uses().filter { it.email == me }.map { it.drill to it.at }
        // Relógio do celular adiantado na hora do treino não pode segurar mais de uma semana.
        val mine = done.filter { it.second >= since && same(it.first) }.maxOfOrNull { minOf(it.second, now) }; val here = freeUses().filter { same(it.first) }.maxOfOrNull { minOf(it.second, now) }
        val last = maxOf(mine ?: 0L, here ?: 0L).takeIf { it > 0 } ?: return null
        val free = last + 7 * Plan.DAY
        // Passou o prazo pelo relógio do celular, mas ele pode ter sido adiantado: a hora certa vem do servidor.
        if (now >= free) return if (TrueTime.gap != null) null else Block("Ligue a internet por um instante para liberar o treino grátis desta semana.", null)
        if (mine == null || mine + 7 * Plan.DAY <= now) return Block((if (shoot) "Neste celular já foi feito um treino de arremesso" else "Neste celular já foi feito um exercício de ${d.group.title}") + " de graça nesta semana. O limite vale para o aparelho, mesmo com outra conta.", free)
        return Block(if (shoot) "Você já usou o seu treino de arremesso desta semana. No plano grátis vale um a cada 7 dias." else "Você já usou o seu exercício de ${d.group.title} desta semana. No plano grátis vale um de cada categoria a cada 7 dias.", free)
    }
    private fun <T> query(sql: String, map: (Cursor) -> T): List<T> = readableDatabase.rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(map(c)) } }
}

/** Resumo calculado do histórico de um jogador. */
class Progress(store: Store, player: Player) {
    val sessions = store.sessions(player.id)
    val recent = store.recentShots(player.id, 200)
    private val today: LocalDate = LocalDate.now()
    val made = sessions.sumOf { it.made }
    val total = sessions.sumOf { it.total }
    val week = sessions.filter { it.day > today.minusDays(7) }
    val todayShots = sessions.filter { it.day == today }.sumOf { it.total }
    val dayStreak: Int = run {
        val days = sessions.map { it.day }.toSet()
        var d = if (today in days) today else today.minusDays(1); var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        n
    }
    val bestRun: Int = run {
        var best = 0
        for (s in sessions.filter { it.made > best }) { var r = 0; for (x in store.shots(s.id)) { r = if (x.made) r + 1 else 0; best = maxOf(best, r) } }
        best
    }
    /** Melhor marca de cada treino: pontos, ou cestas no arremesso. */
    private val bests: Map<String, Float> = sessions.filter { s -> Drills.byIdOrNull(s.drill)?.let(s::fair) != false }.groupBy { it.drill }.mapValues { e -> e.value.maxOf { it.score ?: it.made.toFloat() } }
    fun best(d: Drill): Float? = if (d.id == Drills.show.id) sessions.filter { it.drill == d.id && it.fair(d) }.maxOfOrNull { it.score ?: 0f } else bests[d.id]
    /** Exercícios diferentes, sessões e segundos praticados de uma categoria. */
    fun practice(g: Group): Triple<Int, Int, Int> { val l = sessions.filter { Drills.byIdOrNull(it.drill)?.group == g }; return Triple(l.map { it.drill }.distinct().size, l.size, l.sumOf { it.seconds }) }
    fun stars(d: Drill) = best(d)?.let { d.starsFor(it) } ?: 0
    val bestJump = bests["salto"]
    val allStars = Drills.all.sumOf { stars(it) }
    /** Nota de 0 a 99: média das 3 melhores marcas do grupo; três estrelas valem 85. */
    private fun skill(vararg g: Group): Int? = Drills.body.filter { it.group in g }.mapNotNull { d -> best(d)?.let { (it / d.stars.last() * 85f).coerceAtMost(99f) } }.sortedDescending().take(3).let { l -> if (l.isEmpty()) null else (l.sum() / l.size).toInt().coerceAtLeast(1) }
    val ratings: List<Pair<String, Int?>> = listOf(
        "Pontaria" to Ratings.aim(recent.take(100).count { it.made }, recent.take(100).size),
        "Constância do arco" to Ratings.consistency(recent.mapNotNull { it.release }.take(30)),
        "Drible" to skill(Group.BALL), "Físico" to skill(Group.HARD), "Agilidade" to skill(Group.MOVE, Group.FALL), "Mente rápida" to skill(Group.MIND),
        "Volume na semana" to Ratings.volume(week.sumOf { it.total }),
    )
    private fun mark(id: String) = (bests[id] ?: 0f).toInt()
    val medals: List<Medal> = listOf(
        Medal("Primeira cesta", "Faça 1 cesta", "1", 0, made, 1), Medal("Mão quente", "5 cestas seguidas", "5", 0, bestRun, 5), Medal("Imparável", "10 cestas seguidas", "10", 1, bestRun, 10),
        Medal("Cem bolas", "100 arremessos", "100", 0, total, 100), Medal("Mil bolas", "1.000 arremessos", "1000", 2, total, 1000), Medal("Semana cheia", "7 dias seguidos treinando", "7", 1, dayStreak, 7),
        Medal("Linha perfeita", "10 de 10 em lances livres", "10/10", 2, sessions.filter { it.drill == "lance_livre" }.maxOfOrNull { it.made } ?: 0, 10), Medal("Mão de ouro", "20 pontos no Desafio de 3 pontos", "20", 2, mark("tres_pontos"), 20),
        Medal("Abdômen de ferro", "460 pontos no Circuito abdominal", "460", 2, mark("circuito_abdominal"), 460), Medal("Voo", "Salto de 50 cm", "50", 1, mark("salto"), 50), Medal("Mãos rápidas", "150 dribles em Ritmo máximo", "150", 1, mark("ritmo"), 150),
        Medal("Cabeça erguida", "360 pontos em Alvo único", "360", 1, mark("drible_alvo"), 360), Medal("Motor ligado", "520 pontos no Circuito completo", "520", 2, mark("circuito"), 520), Medal("Colecionador", "Junte 20 estrelas", "20", 1, allStars, 20))
}

/** [badge]: o que vai escrito nela. [tier]: 0 bronze, 1 prata, 2 ouro. */
class Medal(val name: String, val how: String, val badge: String, val tier: Int, now: Int, val goal: Int) { val now = now.coerceIn(0, goal); val won get() = now >= goal; val part get() = now / goal.toFloat() }
