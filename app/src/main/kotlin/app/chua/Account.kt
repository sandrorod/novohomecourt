package app.chua

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Resposta do servidor. [body] é JSONObject, JSONArray ou null (sem internet). */
class Reply(val code: Int, val body: Any?) {
    val ok get() = code in 200..299
    val obj get() = body as? JSONObject
    val error: String? get() = obj?.optString("erro")?.takeIf { it.isNotEmpty() }
    val message: String get() = obj?.optString("mensagem")?.takeIf { it.isNotEmpty() } ?: if (code == 0) "Sem internet. Tente de novo." else "Algo deu errado ($code)."
}

/** Atleta do time, como o servidor manda. */
data class Member(val id: Long, val name: String, val height: Int, val look: String?, val active: Boolean, val invite: String, val email: String?, val paysOwn: Boolean)
data class Invite(val id: Long, val team: String)

/**
 * A conta no servidor: entrar, plano, time e envio dos treinos.
 * Sem endereço de servidor ([BuildConfig.API_URL] vazio) tudo continua só no aparelho, como conta grátis.
 */
class Account(private val store: Store, private val base: String = BuildConfig.API_URL) {
    val enabled get() = base.isNotBlank()
    var token by mutableStateOf(store.text("conta_token")); private set
    var email by mutableStateOf(store.text("conta_email")); private set
    var members by mutableStateOf<List<Member>>(emptyList()); private set
    var invites by mutableStateOf<List<Invite>>(emptyList()); private set
    var teamName by mutableStateOf<String?>(null); private set
    /** Aviso de que a conta foi aberta em outro celular. */
    var kicked by mutableStateOf(false)
    val signedIn get() = token != null
    val admin get() = store.plan.tierAt() == Tier.TEAM

    private suspend fun call(method: String, path: String, body: Any? = null, auth: Boolean = true): Reply = withContext(Dispatchers.IO) {
        try {
            val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
            c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = 15000
            c.setRequestProperty("Content-Type", "application/json")
            if (auth) token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed: Any? = text.trim().let { t -> if (t.startsWith("[")) JSONArray(t) else if (t.startsWith("{")) JSONObject(t) else null }
            Reply(code, parsed).also { if (code == 401 && it.error == "outro_celular") signedOut(true) else if (code == 401 && auth && it.error == "sem_login") signedOut(false) }
        } catch (e: Exception) { Reply(0, null) }
    }

    private fun signedOut(other: Boolean) {
        token = null; store.putText("conta_token", null); members = emptyList(); invites = emptyList(); teamName = null
        store.savePlan(Plan()); if (other) kicked = true
    }
    private fun keep(r: Reply) {
        val o = r.obj ?: return
        token = o.getString("token"); store.putText("conta_token", token)
        email = o.getJSONObject("conta").getJSONObject("conta").getString("email"); store.putText("conta_email", email)
        store.putText("puxado_eu", null); store.putText("puxado_time", null)
        apply(o.getJSONObject("conta"))
    }
    private fun aparelho() = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

    suspend fun signUp(email: String, password: String, name: String, height: Int): Reply =
        call("POST", "/contas", JSONObject().put("email", email).put("senha", password).put("nome", name).put("altura", height).put("aparelho", aparelho()), auth = false).also { if (it.ok) { keep(it); sync() } }
    suspend fun signIn(email: String, password: String): Reply =
        call("POST", "/entrar", JSONObject().put("email", email).put("senha", password).put("aparelho", aparelho()), auth = false).also { if (it.ok) { keep(it); sync() } }
    suspend fun signOut() { if (signedIn) call("POST", "/sair"); signedOut(false) }

    /** Plano, time e convites; depois envia e baixa treinos. Chamado ao abrir o app e de tempos em tempos. */
    suspend fun sync() {
        if (!enabled || !signedIn) return
        val r = call("GET", "/eu"); r.obj?.takeIf { r.ok }?.let { apply(it) } ?: return
        push(); pull()
    }

    private fun apply(eu: JSONObject) {
        val p = eu.getJSONObject("plano")
        val tier = when (p.getString("tipo")) { "TEAM" -> Tier.TEAM; "PRO" -> Tier.PRO; else -> Tier.FREE }
        store.savePlan(Plan(tier, p.optInt("vagas", 1), p.optLong("vence_em", 0L), p.optString("nome", "Grátis")))
        invites = eu.optJSONArray("convites")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Invite(o.getLong("id"), o.getString("time")) } } }.orEmpty()
        val conta = eu.getJSONObject("conta")
        val time = eu.optJSONObject("time")
        if (time != null) {
            teamName = time.optString("nome")
            val a = time.getJSONArray("membros")
            members = (0 until a.length()).map { a.getJSONObject(it).let { o -> Member(o.getLong("id"), o.getString("nome"), o.optInt("altura", 170), o.optString("visual").takeIf { v -> v.isNotEmpty() && v != "null" }, o.getBoolean("ativo"), o.optString("convite"), o.optString("email").takeIf { v -> v.isNotEmpty() && v != "null" }, o.optBoolean("paga_proprio")) } }
            for (m in members.filter { it.invite == "aceito" }) store.upsertRemote("m${m.id}", m.name, m.height, m.look, m.active)
            val keep = members.filter { it.invite == "aceito" }.map { "m${it.id}" }.toSet()
            for ((id, r) in store.remotes()) if (r.startsWith("m") && r !in keep) store.removePlayer(id)
        } else {
            teamName = null; members = emptyList()
            // Conta pessoal ou de atleta: o jogador do aparelho é a própria conta.
            val mine = store.playerByRemote("eu") ?: store.player.also { store.setRemote(it.id, "eu") }
            store.upsertRemote("eu", conta.optString("nome").ifBlank { mine.name }, conta.optInt("altura", mine.heightCm), conta.optString("visual").takeIf { it.isNotEmpty() && it != "null" } ?: mine.look.code(), true)
            for ((id, r) in store.remotes()) if (r.startsWith("m")) store.removePlayer(id)
            store.playerByRemote("eu")?.let { store.select(it) }
        }
    }

    /** Envia os treinos que ainda não subiram. Sem internet, ficam para a próxima. */
    suspend fun push() {
        val out = store.unsynced(); if (out.isEmpty()) return
        val remotes = store.remotes()
        val arr = JSONArray()
        for (o in out) {
            val j = JSONObject().put("id", o.uid).put("exercicio", o.drill).put("inicio", o.start).put("segundos", o.seconds).put("detalhe", o.detail)
                .put("cestas", o.shots.count { it.made }).put("total", o.shots.size).put("arremessos", JSONArray(o.shots.map { shotJson(it) }))
            o.score?.let { j.put("pontos", it.toDouble()) }
            remotes[o.player]?.takeIf { it.startsWith("m") }?.let { j.put("membro_id", it.drop(1).toLong()) }
            arr.put(j)
        }
        val r = call("POST", "/treinos", arr); val saved = r.obj?.optJSONArray("salvos") ?: return
        store.markSynced((0 until saved.length()).map { saved.getString(it) })
        // Recusado (ex.: atleta inativo) não volta a ser tentado sem parar.
        r.obj?.optJSONArray("recusados")?.let { a -> store.markSynced((0 until a.length()).mapNotNull { a.getJSONObject(it).optString("id").takeIf { s -> s.isNotEmpty() } }) }
    }

    /** Traz treinos feitos em outro celular: os da própria conta e, para o admin, os dos atletas. */
    suspend fun pull() {
        suspend fun from(path: String, key: String, who: (JSONObject) -> Long?) {
            val since = store.text(key)?.toLongOrNull() ?: 0L
            val a = call("GET", "$path?desde=$since").body as? JSONArray ?: return
            var last = since
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); last = maxOf(last, o.optLong("recebido_em"))
                val p = who(o) ?: continue
                val shots = o.optJSONArray("arremessos")?.let { s -> (0 until s.length()).map { shotFrom(s.getJSONObject(it)) } }.orEmpty()
                store.importSession(p, o.getString("id"), o.getString("exercicio"), o.getLong("inicio"), o.optInt("segundos"), if (o.isNull("pontos")) null else o.getDouble("pontos").toFloat(), o.optString("detalhe"), shots) }
            store.putText(key, "$last")
        }
        if (admin) from("/time/treinos", "puxado_time") { o -> store.playerByRemote("m${o.optLong("membro_id")}")?.id }
        else from("/treinos", "puxado_eu") { store.playerByRemote("eu")?.id }
    }

    private fun shotJson(s: SavedShot) = JSONObject().put("t", s.tMs).put("made", s.made).put("spot", s.spot?.name).put("release", s.release?.toDouble()).put("entry", s.entry?.toDouble()).put("peak", s.peak?.toDouble())
        .put("x", s.x?.toDouble()).put("y", s.y?.toDouble()).put("arc", s.arc.joinToString(";") { "%.2f,%.2f".format(java.util.Locale.US, it.first, it.second) })
    private fun shotFrom(o: JSONObject): SavedShot { fun f(k: String) = if (o.isNull(k) || !o.has(k)) null else o.getDouble(k).toFloat()
        return SavedShot(0, o.optLong("t"), o.optBoolean("made"), Spot.entries.firstOrNull { it.name == o.optString("spot") }, f("release"), f("entry"), f("peak"),
            o.optString("arc").split(";").mapNotNull { p -> p.split(",").takeIf { it.size == 2 }?.let { it[0].toFloatOrNull()?.let { a -> it[1].toFloatOrNull()?.let { b -> a to b } } } }, f("x"), f("y")) }

    // ---- time
    suspend fun addMember(name: String, height: Int, email: String?, password: String?): Reply = call("POST", "/time/membros", JSONObject().put("nome", name).put("altura", height).apply { if (!email.isNullOrBlank()) { put("email", email); put("senha", password) } }).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun invite(email: String): Reply = call("POST", "/time/convites", JSONObject().put("email", email)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun setMemberActive(m: Member, on: Boolean): Reply = call("PATCH", "/time/membros/${m.id}", JSONObject().put("ativo", on)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun editMember(id: Long, name: String, height: Int, look: String?): Reply = call("PATCH", "/time/membros/$id", JSONObject().put("nome", name).put("altura", height).apply { look?.let { put("visual", it) } }).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun removeMember(m: Member): Reply = call("DELETE", "/time/membros/${m.id}").also { if (it.ok) it.obj?.let(::apply) }
    suspend fun answer(i: Invite, yes: Boolean): Reply = call("POST", "/convites/${i.id}/${if (yes) "aceitar" else "recusar"}").also { if (it.ok) it.obj?.let(::apply) }
    suspend fun saveMe(name: String, height: Int, look: String?): Reply = call("PATCH", "/eu", JSONObject().put("nome", name).put("altura", height).apply { look?.let { put("visual", it) } }).also { if (it.ok) it.obj?.let(::apply) }
    /** Nome, altura e visual mudados no aparelho vão para a conta (a própria ou a do atleta). */
    suspend fun savePlayer(p: Player) { if (!signedIn) return; val r = store.remoteOf(p) ?: return
        if (r == "eu") saveMe(p.name, p.heightCm, p.look.code()) else if (r.startsWith("m") && admin) editMember(r.drop(1).toLong(), p.name, p.heightCm, p.look.code()) }
    fun memberOf(p: Player): Member? = store.remoteOf(p)?.takeIf { it.startsWith("m") }?.drop(1)?.toLongOrNull()?.let { id -> members.firstOrNull { it.id == id } }
}
