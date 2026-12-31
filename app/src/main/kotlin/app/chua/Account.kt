package app.chua

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class VoiceOpt(val id: String, val name: String, val kind: String, val style: String)

/** Resposta do servidor. [body] é JSONObject, JSONArray ou null (sem internet). */
class Reply(val code: Int, val body: Any?) {
    val ok get() = code in 200..299
    val obj get() = body as? JSONObject
    val error: String? get() = obj?.optString("erro")?.takeIf { it.isNotEmpty() }
    /** Segundos até poder pedir de novo, quando o servidor manda esperar. */ val wait: Int get() = obj?.optInt("espera") ?: 0
    val message: String get() = obj?.optString("mensagem")?.takeIf { it.isNotEmpty() } ?: if (code == 0) "Sem internet. Tente de novo." else "Algo deu errado ($code)."
}

/** Atleta do time, como o servidor manda. */
data class Member(val id: Long, val name: String, val height: Int, val look: String?, val active: Boolean, val invite: String, val email: String?, val paysOwn: Boolean, /** O técnico criou a conta e o atleta ainda não a assumiu: o técnico pode trocar o e-mail e a senha. */ val managed: Boolean = false)
data class Invite(val id: Long, val team: String)
/** Um pagamento (ou cortesia, reembolso). [cents] nulo: sem valor (atleta vendo o plano do time). */
data class Payment(val at: Long, val plan: String, val seats: Int, val status: String, val cents: Int?, val team: String?, /** Pix, cartão… */ val how: String? = null)
/** Treino montado pelo técnico (exercícios e, para o técnico, os atletas que recebem) ou pelo próprio jogador ([mine]: só ele usa e só ele muda). */
data class CoachPlan(val id: Long, val title: String, val drills: List<String>, val created: Long, val members: List<Long>, val team: String?,
    /** [times] vezes a cada [days] dias; 0 = sem limite. Desativado, os atletas não veem. */ val times: Int = 0, val days: Int = 0, val active: Boolean = true,
    val mine: Boolean = false, /** Nome de quem criou, quando é o técnico. */ val author: String? = null,
    /** Tempo próprio de cada exercício neste treino, em segundos. */ val clock: Map<String, Int> = emptyMap(), /** No aparelho do técnico: o atleta dono deste treino, que é só dele. */ val owner: Long? = null, /** Cor da capa: a posição em [Paints] ou [MADE] mais a cor criada. */ val color: Int? = null) {
    /** O exercício como ele é neste treino: tempo e, em "<id>:rep", repetições. */ fun drill(id: String) = Drills.byId(id).at(clock[id]).reps(clock["$id:rep"])
    /** "Criado por você" ou "Criado pelo técnico Fulano". */
    val by get() = if (owner != null) "Só deste atleta" else if (mine) "Criado por você" else "Criado pelo técnico" + (author?.let { " $it" } ?: "")
}
/** Anexo de uma mensagem. [show]: imagem, video ou arquivo. */
data class Media(val id: Long, val type: String, val name: String, val size: Long, val show: String)
/** Entrada com Google ou Apple a meio caminho: [step] diz o que falta da pessoa. */
data class Social(val code: String, val step: Step, val email: String, val name: String = "") { enum class Step { NEW, PASSWORD } }
/** Mensagem enviada pelo LABS Mais Basquete. [sent]: quantas vezes foi enviada; reenviada, volta a ser nova. */
data class Message(val id: Long, val title: String, val text: String, val at: Long, val sent: Int, val opened: Boolean, val media: List<Media>, /** Abre sozinha, na tela inteira. */ val flash: Boolean = false, /** O que abre ao tocar na primeira imagem. */ val link: String = "") { val key get() = "$id:$sent" }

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
    /** Uniforme do time: "camisa,detalhe,tênis" em cores. Nulo: o técnico ainda não montou. */
    var uniform by mutableStateOf<String?>(null); private set
    /** Técnico: todos os treinos do time. Atleta: os que recebeu. */
    var plans by mutableStateOf(readPlans(store.text("treinos_tecnico"))); private set
    /** Treinos que a própria conta montou para si. */
    var own by mutableStateOf(readPlans(store.text("treinos_meus"))); private set
    var payments by mutableStateOf<List<Payment>>(emptyList()); private set
    var teamPayments by mutableStateOf<List<Payment>>(emptyList()); private set
    /** Falta aceitar os termos de uso (conta criada pelo técnico, conta antiga ou termos novos). */
    var mustAccept by mutableStateOf(store.text("aceite_pendente") == "1"); private set
    /** Aviso de que a conta foi aberta em outro celular. */
    var kicked by mutableStateOf(false)
    val signedIn get() = token != null
    /** Função em teste: o Raio-X do arremesso, liberado conta a conta no painel. */ private var lab by mutableStateOf(false); val canLab get() = signedIn && lab
    /** Show de drible e 1 contra 1, também em teste e liberadas conta a conta no painel. */ private var closed by mutableStateOf(setOf<String>())
    fun can(d: Drill) = Drills.closed.none { it.id == d.id } || signedIn && d.id in closed
    val admin get() = store.plan.tierAt() == Tier.TEAM

    private suspend fun call(method: String, path: String, body: Any? = null, auth: Boolean = true, wait: Int = 15000): Reply = withContext(Dispatchers.IO) {
        val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        // A espera longa é cortada na hora quando o app sai da tela.
        val cut = if (wait > 15000) launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { c.disconnect() } } } else null
        try {
            c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = wait
            c.setRequestProperty("Content-Type", "application/json")
            if (auth) token?.let { c.setRequestProperty("Authorization", "Bearer $it"); if (path == "/eu" || path == "/usos") c.setRequestProperty("X-Aparelho", store.device) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode; store.learnTime(c.date)
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed: Any? = text.trim().let { t -> if (t.startsWith("[")) JSONArray(t) else if (t.startsWith("{")) JSONObject(t) else null }
            Reply(code, parsed).also { if (code == 401 && it.error == "outro_celular") signedOut(true) else if (code == 401 && auth && it.error == "sem_login") signedOut(false) }
        } catch (e: Exception) { Reply(0, null) } finally { cut?.cancel() }
    }

    private fun signedOut(other: Boolean) {
        token = null; mark = null; store.putText("conta_token", null); store.putText("eu_guardado", null); setMessages(JSONArray()); store.putText("msg_avisar", null); photoFile.delete(); store.putText("foto_de", null); photo = null; noPassword = false; store.putText("autorizou", null); members = emptyList(); invites = emptyList(); teamName = null; uniform = null; setPlans(JSONArray()); payments = emptyList(); teamPayments = emptyList(); joined = emptyList(); pending(false)
        store.savePlan(Plan()); if (other) kicked = true
    }
    private fun keep(r: Reply) {
        val o = r.obj ?: return
        token = o.getString("token"); store.putText("conta_token", token)
        val now = o.getJSONObject("conta").getJSONObject("conta").getString("email")
        email?.let { if (!it.equals(now, true)) { store.switchAccount(it, now); store.since = 0L; store.toErase = emptyList() } }
        email = now; store.putText("conta_email", email)
        store.putText("puxado_eu", null); store.putText("puxado_time", null)
        apply(o.getJSONObject("conta"))
    }
    private fun aparelho() = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

    /** [guardian]: nome do responsável que autorizou, quando a pessoa é menor de 18 anos. */
    private fun JSONObject.age(guardian: String?) = apply { if (guardian != null) put("menor", true).put("responsavel", guardian) }
    suspend fun signUp(email: String, password: String, name: String, height: Int, guardian: String? = null): Reply =
        call("POST", "/contas", JSONObject().put("email", email).put("senha", password).put("nome", name).put("altura", height).put("aceite", true).put("aparelho", aparelho()).age(guardian), auth = false).also { if (it.ok) { keep(it); came("email"); if (store.since == 0L) store.since = System.currentTimeMillis(); sync() } }
    suspend fun signIn(email: String, password: String): Reply =
        call("POST", "/entrar", JSONObject().put("email", email).put("senha", password).put("aparelho", aparelho()), auth = false).also { if (it.ok) { keep(it); came("email"); sync() } }
    // ---- entrar com Google ou Apple: abre no navegador e volta por chua://entrar
    /** Quais estão ligados no servidor. */
    var google by mutableStateOf(store.text("entra_google") == "1"); private set
    var apple by mutableStateOf(store.text("entra_apple") == "1"); private set
    /** O servidor manda e-mail: há "Esqueci a senha" e confirmação. */ var mail by mutableStateOf(store.text("tem_email") == "1"); private set
    var social by mutableStateOf<Social?>(null)
    /** Esperando a resposta do servidor depois de voltar do navegador. */ var entering by mutableStateOf(false); private set
    var socialError by mutableStateOf<String?>(null)
    /** Como foi a última entrada: google, apple ou email. */ val lastWay get() = store.text("entrou_com")
    private fun came(way: String) = store.putText("entrou_com", way)
    suspend fun ways() { if (!enabled) return; call("GET", "/entrar/opcoes", auth = false).let { r -> if (r.ok) r.obj?.let { google = it.optBoolean("google"); apple = it.optBoolean("apple"); mail = it.optBoolean("correio"); store.putText("tem_email", if (mail) "1" else null); store.putText("entra_google", if (google) "1" else null); store.putText("entra_apple", if (apple) "1" else null) } } }
    private fun b64(b: ByteArray) = android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
    /** O endereço que abre no navegador. O segredo fica só neste celular: sem ele, o código da volta não serve para ninguém. */
    fun socialUrl(way: String): String { val secret = b64(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }); store.putText("entrar_segredo", "$way:$secret"); social = null; socialError = null
        return base.trimEnd('/') + "/entrar/$way/ir?desafio=" + b64(java.security.MessageDigest.getInstance("SHA-256").digest(secret.toByteArray())) }
    suspend fun returned(code: String?, error: String?) { if (signedIn || store.text("entrar_segredo") == null) return
        if (code == null) { socialError = if (error == "cancelado") null else "Não deu para entrar. Tente de novo."; return }
        entering = true; val r = finish(code); entering = false; if (!r.ok && social == null) socialError = r.message }
    /** Troca o código da volta pela conta. [password]: já existia conta com senha nesse e-mail. [name] e os outros: conta nova. */
    suspend fun finish(code: String, password: String? = null, name: String? = null, height: Int = 170, guardian: String? = null): Reply {
        val (way, secret) = store.text("entrar_segredo").orEmpty().split(":").let { it[0] to it.getOrElse(1) { "" } }
        val r = call("POST", "/entrar/conta", JSONObject().put("codigo", code).put("segredo", secret).put("aparelho", aparelho()).apply { password?.let { put("senha", it) }; name?.let { put("nome", it).put("altura", height).put("aceite", true); age(guardian) } }, auth = false)
        if (r.ok && r.obj?.optBoolean("conta_nova") == true) { social = Social(code, Social.Step.NEW, r.obj!!.optString("email"), r.obj!!.optString("nome").takeIf { it != "null" }.orEmpty()); return r }
        if (r.error == "pede_senha") { social = Social(code, Social.Step.PASSWORD, r.message); return r }
        if (r.ok) { keep(r); came(way); store.putText("entrar_segredo", null); social = null; if (name != null && store.since == 0L) store.since = System.currentTimeMillis(); sync() }
        return r }

    // ---- foto da conta (no time, a foto do time)
    /** Entrou com Google ou Apple e nunca criou senha. */ var noPassword by mutableStateOf(false); private set
    private val photoFile get() = java.io.File(store.files, "foto_conta.jpg")
    var photo by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null); private set
    private fun readPhoto() { photo = if (store.text("foto_de") == null) null else runCatching { android.graphics.BitmapFactory.decodeFile(photoFile.path) }.getOrNull()?.let { b -> b.asImageBitmap() } }
    private suspend fun raw(method: String, body: ByteArray?): Pair<Int, ByteArray> = withContext(Dispatchers.IO) { val c = URL(base.trimEnd('/') + "/eu/foto").openConnection() as HttpURLConnection
        try { c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = 20000; c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.setRequestProperty("Content-Type", "image/jpeg"); c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            val k = c.responseCode; k to ((if (k < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)) } catch (e: Exception) { 0 to ByteArray(0) } }
    /** Baixa a foto quando ela mudou em outro celular, e some com ela se foi tirada. */
    private suspend fun syncPhoto(at: Long) { if (at == 0L) { if (store.text("foto_de") != null) { photoFile.delete(); store.putText("foto_de", null); photo = null }; return }
        if (store.text("foto_de") == "$at" && photo != null) return
        val (k, b) = raw("GET", null); if (k == 200 && b.isNotEmpty()) { withContext(Dispatchers.IO) { photoFile.writeBytes(b) }; store.putText("foto_de", "$at"); readPhoto() } }
    private var photoAt = 0L
    /** Guarda a foto já recortada por quem escolheu. Devolve o erro, ou null. */
    suspend fun savePhoto(b: ByteArray): String? {
        val (k, r) = raw("PUT", b); if (k == 0) return "Sem internet. Tente de novo."
        val o = runCatching { JSONObject(String(r)) }.getOrNull(); if (k !in 200..299 || o == null) return o?.optString("mensagem")?.takeIf { it.isNotEmpty() } ?: "Não deu para guardar a foto."
        apply(o); syncPhoto(photoAt); return null }
    suspend fun saveUniform(kit: String): Reply = call("PATCH", "/time", JSONObject().put("uniforme", kit)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun renameTeam(name: String): Reply = call("PATCH", "/time", JSONObject().put("nome", name)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun removePhoto(): String? { val r = call("DELETE", "/eu/foto"); if (!r.ok) return r.message; r.obj?.takeIf { it.has("conta") }?.let(::apply); syncPhoto(0L); return null }

    /** Permissões do celular que valem como autorização ficam registradas na conta, só quando mudam. [notices] nulo: este Android não pergunta. */
    suspend fun permits(camera: Boolean, notices: Boolean?) { if (!signedIn || mustAccept) return; val now = "$email|$camera|$notices"; if (store.text("autorizou") == now) return
        val a = call("POST", "/eu/autorizacoes", JSONObject().put("tipo", "camera").put("permitiu", camera)).ok; val b = notices == null || call("POST", "/eu/autorizacoes", JSONObject().put("tipo", "avisos").put("permitiu", notices)).ok
        if (a && b) store.putText("autorizou", now) }

    suspend fun signOut() { if (signedIn) call("POST", "/sair"); signedOut(false) }

    /** Plano, time e convites; depois envia e baixa treinos. Chamado ao abrir o app e de tempos em tempos. */
    suspend fun sync(): Boolean {
        if (!enabled || !signedIn) return false
        sendUses(); val r = call("GET", "/eu"); r.obj?.takeIf { r.ok }?.let { apply(it) } ?: return false
        syncPhoto(photoAt); erase(); push(); pull(); loadMessages(); return true
    }

    /** Times de que esta conta participa como atleta: id e nome. */
    var joined by mutableStateOf<List<Pair<Long, String>>>(emptyList()); private set
    suspend fun leaveTeam(id: Long): Reply = call("DELETE", "/times/$id").also { if (it.ok) it.obj?.let(::apply) }
    // ---- e-mail da conta: senha esquecida e confirmação
    /** Falta provar que o e-mail é da pessoa. */ var unconfirmed by mutableStateOf(false); private set
    /** Pagou com este e-mail e o plano espera a confirmação. */ var boughtWaiting by mutableStateOf(false); private set
    private var laterFor by mutableStateOf(store.text("email_depois")); val mailLater get() = email != null && laterFor == email
    fun later() { store.putText("email_depois", email); laterFor = email }
    suspend fun forgot(email: String): Reply = call("POST", "/senha/esqueci", JSONObject().put("email", email), auth = false)
    suspend fun newPassword(ask: String, code: String, new: String): Reply = call("POST", "/senha/nova", JSONObject().put("pedido", ask).put("codigo", code).put("nova", new).put("aparelho", aparelho()), auth = false).also { if (it.ok) { keep(it); came("email"); social = null; store.putText("entrar_segredo", null); sync() } }
    suspend fun sendCode(): Reply = call("POST", "/eu/email/codigo", JSONObject(), wait = 30000)
    suspend fun confirmCode(ask: String, code: String): Reply = call("POST", "/eu/email/confirmar", JSONObject().put("pedido", ask).put("codigo", code)).also { if (it.ok) it.obj?.let(::apply) }
    /** O e-mail foi digitado errado ao criar a conta: a mesma conta passa para o endereço certo. */
    suspend fun fixEmail(new: String, password: String): Reply = call("POST", "/eu/email", JSONObject().put("email", new).put("senha", password)).also { r -> if (r.ok) r.obj?.let { o ->
        o.optJSONObject("conta")?.optString("email")?.takeIf { it.isNotEmpty() }?.let { email = it; store.putText("conta_email", it) }; apply(o) } }
    /** Trocar o e-mail da conta: o código vai para o endereço novo, e só depois dele a conta muda. */
    suspend fun changeEmail(new: String, password: String): Reply = call("POST", "/eu/email/trocar", JSONObject().put("email", new).put("senha", password), wait = 30000)
    suspend fun confirmEmail(ask: String, code: String): Reply = call("POST", "/eu/email/trocar/confirmar", JSONObject().put("pedido", ask).put("codigo", code)).also { r -> if (r.ok) r.obj?.let { o ->
        o.optJSONObject("conta")?.optString("email")?.takeIf { it.isNotEmpty() }?.let { email = it; store.putText("conta_email", it) }; apply(o) } }
    /** O técnico troca o e-mail, a senha ou os dois na conta que criou para o atleta. Nulo: não muda. */
    suspend fun athleteAccount(id: Long, email: String?, password: String?): Reply = call("PATCH", "/time/membros/$id/conta", JSONObject().apply { email?.let { put("email", it) }; password?.let { put("senha", it) } }).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun changePassword(old: String, new: String): Reply = call("POST", "/eu/senha", JSONObject().put("nova", new).apply { if (!noPassword) put("atual", old) }).also { if (it.ok) noPassword = false }
    private fun pending(on: Boolean) { mustAccept = on; store.putText("aceite_pendente", if (on) "1" else null) }
    suspend fun accept(guardian: String?): Reply = call("POST", "/eu/aceite", JSONObject().age(guardian)).also { if (it.ok) it.obj?.let(::apply) }
    /** Cópia de tudo o que o servidor guarda da conta, em JSON. null se não deu. */
    suspend fun myData(): String? = call("GET", "/eu/dados").let { if (it.ok) it.obj?.toString(2) else null }
    /** Apaga a conta no servidor e os treinos dela neste celular. */
    suspend fun deleteAccount(proof: String): Reply = call("POST", "/eu/excluir", JSONObject().put(if (noPassword) "confirmar" else "senha", proof)).also { if (it.ok) { store.wipe(); store.putText("conta_email", null); email = null; signedOut(false) } }

    /** Planos à venda, com os links de pagamento. Sem internet, só os preços. */
    suspend fun offers(): List<Offer>? = call("GET", "/planos", auth = false).obj?.optJSONArray("planos")?.let { a -> runCatching { (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
        Offer(o.getString("id"), o.getString("nome"), o.getString("tipo") == "TEAM", o.getString("periodo"), o.getInt("preco_centavos"), o.optJSONObject("pacotes").numbers { getInt(it) }, o.optString("link").takeIf { it.startsWith("https://") },
            o.optJSONObject("links").numbers { getString(it) }) } } }.getOrNull() }
    /** Um objeto {"5": ..., "10": ...} em ordem. */
    private fun <T> JSONObject?.numbers(read: JSONObject.(String) -> T): Map<Int, T> = this?.keys()?.asSequence()?.mapNotNull { k -> k.toIntOrNull()?.let { it to read(k) } }?.sortedBy { it.first }?.toMap().orEmpty()

    /** O que as telas mostram da conta. Fica guardado no aparelho: abre na hora, mesmo sem internet ou depois de atualizar o app. */
    private fun show(eu: JSONObject) {
        eu.optJSONObject("conta")?.let { noPassword = it.optBoolean("sem_senha"); unconfirmed = it.optBoolean("confirmar_email"); boughtWaiting = it.optBoolean("compra_esperando"); lab = it.optBoolean("raiox"); closed = buildSet { if (it.optBoolean("show_drible")) add(Drills.show.id); if (it.optBoolean("um_contra_um")) add(Drills.versus.id) }; photoAt = if (it.isNull("foto")) 0L else it.optLong("foto") }
        invites = eu.optJSONArray("convites")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Invite(o.getLong("id"), o.getString("time")) } } }.orEmpty()
        joined = eu.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getLong("id") to o.optString("nome") } } }.orEmpty()
        fun pays(k: String) = eu.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o ->
            Payment(o.optLong("em"), o.optString("nome"), o.optInt("vagas", 1), o.optString("status"), if (o.has("valor_centavos") && !o.isNull("valor_centavos")) o.getInt("valor_centavos") else null, o.optString("time").takeIf { t -> t.isNotEmpty() }, o.optString("forma").takeIf { t -> t.isNotEmpty() && t != "null" }) } } }.orEmpty()
        payments = pays("pagamentos"); teamPayments = pays("pagamentos_do_time")
        val time = eu.optJSONObject("time"); teamName = time?.optString("nome")
        fun kit(o: JSONObject?) = o?.optString("uniforme")?.takeIf { Look.kit(it) != null }
        uniform = kit(time) ?: eu.optJSONArray("times")?.let { a -> (0 until a.length()).firstNotNullOfOrNull { i -> kit(a.getJSONObject(i)) } }
        members = time?.let {
            val a = it.getJSONArray("membros")
            (0 until a.length()).map { a.getJSONObject(it).let { o -> Member(o.getLong("id"), o.getString("nome"), o.optInt("altura", 170), o.optString("visual").takeIf { v -> v.isNotEmpty() && v != "null" }, o.getBoolean("ativo"), o.optString("convite"), o.optString("email").takeIf { v -> v.isNotEmpty() && v != "null" }, o.optBoolean("paga_proprio"), o.optBoolean("gerida")) } }
        }.orEmpty()
    }
    /** Projeto do Firebase que o servidor usa; nulo quando o aviso na hora não está ligado. */
    var pushConfig by mutableStateOf(store.text("firebase")); private set
    // ---- vozes do treino (as naturais vêm do servidor, pelo Kokoro). Cada frase vira um MP3 guardado no celular: a segunda vez toca sem internet.
    suspend fun voices(): Pair<Boolean, List<VoiceOpt>>? = call("GET", "/vozes", auth = false).obj?.let { o -> runCatching { val a = o.getJSONArray("vozes")
        o.optBoolean("ativo") to (0 until a.length()).map { a.getJSONObject(it).let { v -> VoiceOpt(v.getString("id"), v.getString("nome"), v.optString("tipo"), v.optString("estilo")) } } }.getOrNull() }
    private val voiceDir by lazy { java.io.File(store.files, "vozes").apply { mkdirs() } }
    private val voiceBg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val voiceRuns = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<java.io.File?>>()
    /** O MP3 da frase na voz [voz]. Espera até [wait] ms; se o servidor demorar, a frase continua baixando para a próxima vez. */
    suspend fun voiceFile(voz: String, texto: String, wait: Long): java.io.File? {
        val t = texto.replace(Regex("\\s+"), " ").trim(); if (t.isEmpty() || voz.isEmpty()) return null
        val key = java.security.MessageDigest.getInstance("SHA-256").digest("$voz|$t".toByteArray()).joinToString("") { "%02x".format(it) }
        val f = java.io.File(voiceDir, "$key.mp3"); if (f.length() > 0) return f
        if (!signedIn) return null
        val run = voiceRuns.getOrPut(key) { voiceBg.async { try { download(voz, t, f) } finally { voiceRuns.remove(key) } } }
        return kotlinx.coroutines.withTimeoutOrNull(wait) { run.await() }
    }
    private fun download(voz: String, t: String, f: java.io.File): java.io.File? = runCatching {
        val c = URL(base.trimEnd('/') + "/voz").openConnection() as HttpURLConnection
        try { c.requestMethod = "POST"; c.connectTimeout = 8000; c.readTimeout = 40000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json"); token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            c.outputStream.use { it.write(JSONObject().put("voz", voz).put("texto", t).toString().toByteArray()) }
            if (c.responseCode != 200) return null
            val tmp = java.io.File(voiceDir, "${f.name}.tmp"); c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            if (tmp.length() < 200 || !tmp.renameTo(f)) { tmp.delete(); return null }
            trimVoices(); f } finally { c.disconnect() }
    }.getOrNull()
    /** Guarda no máximo 60 MB de frases: saem as mais antigas. */
    private fun trimVoices() { val all = voiceDir.listFiles()?.filter { it.name.endsWith(".mp3") }?.sortedByDescending { it.lastModified() } ?: return
        var sum = 0L; for (x in all) { sum += x.length(); if (sum > 60L * 1024 * 1024) x.delete() } }
    fun clearVoices() { voiceDir.listFiles()?.forEach { it.delete() } }

    // ---- lojinha: produtos com link de parceiro, abertos pelo servidor (que conta o clique e manda para a loja)
    suspend fun shop(): Shop? = call("GET", "/loja", auth = false).obj?.let { o -> runCatching {
        val c = o.getJSONArray("categorias"); val p = o.getJSONArray("produtos")
        fun JSONObject.long(k: String) = if (isNull(k)) null else getLong(k)
        Shop((0 until c.length()).map { c.getJSONObject(it).let { x -> ShopCategory(x.getLong("id"), x.getString("nome")) } },
            (0 until p.length()).map { p.getJSONObject(it).let { x -> ShopItem(x.getLong("id"), x.getLong("categoria_id"), if (x.isNull("nome")) "" else x.optString("nome"), x.long("preco"), if (x.isNull("descricao")) "" else x.optString("descricao"), x.long("imagem_em")) } })
    }.getOrNull() }
    fun shopLink(i: ShopItem) = base.trimEnd('/') + "/loja/ir/${i.id}"
    /** Imagem do produto, guardada no aparelho até o master trocar. */
    suspend fun shopImage(dir: java.io.File, i: ShopItem): java.io.File? = withContext(Dispatchers.IO) { runCatching {
        val f = java.io.File(dir, "loja_${i.id}_${i.imageAt ?: return@runCatching null}"); if (f.length() > 0) return@runCatching f
        dir.listFiles { x -> x.name.startsWith("loja_${i.id}_") }?.forEach { it.delete() }
        val c = URL(base.trimEnd('/') + "/loja/imagens/${i.id}").openConnection() as HttpURLConnection
        try { c.connectTimeout = 8000; c.readTimeout = 15000; if (c.responseCode != 200) return@runCatching null
            val t = java.io.File(dir, f.name + ".tmp"); c.inputStream.use { inp -> t.outputStream().use { out -> val b = ByteArray(16384); var n = 0L
                while (true) { val k = inp.read(b); if (k < 0) break; n += k; if (n > 1_500_000) error("grande demais"); out.write(b, 0, k) } } }
            t.renameTo(f); f } finally { c.disconnect() }
    }.getOrNull() }

    suspend fun registerPush(t: String) { if (signedIn) call("POST", "/eu/aparelho", JSONObject().put("push", t)) }
    private fun apply(eu: JSONObject) {
        pushConfig = eu.optJSONObject("push")?.toString(); store.putText("firebase", pushConfig)
        pending(eu.optBoolean("termos_pendentes", false))
        store.putText("eu_guardado", eu.toString()); show(eu)
        val p = eu.getJSONObject("plano")
        val tier = when (p.getString("tipo")) { "TEAM" -> Tier.TEAM; "PRO" -> Tier.PRO; else -> Tier.FREE }
        store.savePlan(Plan(tier, p.optInt("vagas", 1), p.optLong("vence_em", 0L), p.optString("nome", "Grátis"), p.optLong("carencia_ate", 0L)))
        val conta = eu.getJSONObject("conta")
        conta.optLong("criada_em", 0L).let { if (it > 0) store.since = it }
        fun used(k: String) = eu.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("exercicio") to o.getLong("em") } } }.orEmpty()
        store.mergeUses(used("usos")); store.mergeDevice(used("usos_aparelho"))
        val time = eu.optJSONObject("time")
        if (time != null) {
            for (m in members.filter { it.invite == "aceito" }) store.upsertRemote("m${m.id}", m.name, m.height, m.look, m.active)
            val keep = members.filter { it.invite == "aceito" }.map { "m${it.id}" }.toSet()
            for ((id, r) in store.remotes()) if (r.startsWith("m") && r !in keep) store.hidePlayer(id, r)
            setPlans(time.optJSONArray("planos") ?: JSONArray()); setOwn(time.optJSONArray("treinos_dos_atletas"))
        } else {
            setPlans(eu.optJSONArray("treinos_do_tecnico") ?: JSONArray())
            setOwn(eu.optJSONArray("meus_treinos"))
            // Conta pessoal ou de atleta: o jogador do aparelho é a própria conta.
            val mine = store.playerByRemote("eu") ?: store.ownPlayer().also { store.setRemote(it.id, "eu") }
            store.upsertRemote("eu", conta.optString("nome").ifBlank { mine.name }, conta.optInt("altura", mine.heightCm), conta.optString("visual").takeIf { it.isNotEmpty() && it != "null" } ?: mine.look.code(), true)
            for ((id, r) in store.remotes()) if (r.startsWith("m")) store.hidePlayer(id, r)
            store.playerByRemote("eu")?.let { store.select(it) }
        }
    }

    /** Conta ao servidor cada treino grátis começado, mesmo os que a pessoa largou no meio. Sem internet, vai na próxima. */
    suspend fun sendUses() { if (!enabled || !signedIn) return; val l = store.unsentUses(); if (l.isEmpty()) return
        if (call("POST", "/usos", JSONObject().put("usos", JSONArray(l.map { (d, t) -> JSONObject().put("exercicio", d).put("em", t) }))).ok) store.sentUses(l) }
    /** Apaga no servidor o que foi apagado do histórico neste celular. */
    private suspend fun erase() { val ids = store.toErase; if (ids.isEmpty()) return
        for (part in ids.chunked(500)) if (call("POST", "/treinos/apagar", JSONObject().put("ids", JSONArray(part))).ok) store.toErase = store.toErase - part.toSet() else return }

    /** Envia os treinos que ainda não subiram. Sem internet, ficam para a próxima. */
    suspend fun push() {
        val out = store.unsynced(); if (out.isEmpty()) return
        val remotes = store.remotes()
        val arr = JSONArray()
        for (o in out) {
            val j = JSONObject().put("id", o.uid).put("exercicio", o.drill).put("inicio", o.start).put("segundos", o.seconds).put("detalhe", o.detail)
                .put("cestas", o.shots.count { it.made }).put("total", o.shots.size).put("arremessos", JSONArray(o.shots.map { shotJson(it) }))
            o.score?.let { j.put("pontos", it.toDouble()) }
            o.work?.let { j.put("plano_id", it.plan).put("plano_titulo", it.title).put("plano_total", it.total).put("rodada", it.round) }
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
                store.importSession(p, o.getString("id"), o.getString("exercicio"), o.getLong("inicio"), o.optInt("segundos"), if (o.isNull("pontos")) null else o.getDouble("pontos").toFloat(), o.optString("detalhe"), shots,
                    if (o.isNull("plano_id") || o.optString("rodada").isEmpty()) null else Work(o.getLong("plano_id"), o.optString("plano_titulo"), o.optInt("plano_total"), o.getString("rodada"))) }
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

    // ---- treinos do técnico (guardados no aparelho para aparecer mesmo sem internet)
    private fun setOwn(a: JSONArray?) { (a ?: JSONArray()).toString().let { store.putText("treinos_meus", it); own = readPlans(it) } }
    private fun setPlans(a: JSONArray) { store.putText("treinos_tecnico", a.toString()); plans = readPlans(a.toString()) }
    private fun readPlans(t: String?): List<CoachPlan> = try { val a = JSONArray(t ?: "[]"); (0 until a.length()).map { a.getJSONObject(it).let { o ->
        fun list(k: String) = o.optJSONArray(k)?.let { l -> (0 until l.length()).map { i -> l.get(i).toString() } }.orEmpty()
        CoachPlan(o.getLong("id"), o.optString("titulo"), list("exercicios"), o.optLong("criado_em"), list("membros").mapNotNull { it.toLongOrNull() }, o.optString("time").takeIf { it.isNotEmpty() }, o.optInt("vezes"), o.optInt("dias"), o.optBoolean("ativo", true),
            o.optString("autor") == "eu", o.optString("autor_nome").takeIf { it.isNotEmpty() && it != "null" },
            o.optJSONObject("tempos")?.let { t -> t.keys().asSequence().associateWith { k -> t.optInt(k) }.filterValues { it > 0 } }.orEmpty(), o.optLong("dono").takeIf { it > 0 }, o.optInt("cor", -1).takeIf { it >= 0 }) } } } catch (e: Exception) { emptyList() }
    /** Treinos do técnico para este jogador do aparelho. */
    fun plansFor(p: Player): List<CoachPlan> { val r = store.remoteOf(p) ?: return emptyList()
        return if (r == "eu" && !admin) (own + plans).filter { it.active } else if (r.startsWith("m")) r.drop(1).toLongOrNull()?.let { id -> own.filter { it.owner == id && it.active } + plans.filter { it.active && id in it.members } }.orEmpty() else emptyList() }
    /** Em que pé está o treino para este jogador: o que falta, e quando libera de novo. */
    fun turn(plan: CoachPlan, p: Player): Turn = turn(plan.drills.filter { Drills.byIdOrNull(it) != null }, plan.times, plan.days, store.rounds(p.id, plan.id))
    /** Começar um exercício do treino: a passada em que ele entra, ou por que ainda não pode. */
    fun work(plan: CoachPlan, d: Drill, p: Player): Pair<Work?, Block?> { val t = turn(plan, p); val ok = t.free(d.id)
        if (ok) return Work(plan.id, plan.title, plan.drills.size, t.round?.takeIf { d.id !in t.done } ?: java.util.UUID.randomUUID().toString()) to null
        val day = t.next ?: java.time.LocalDate.now().plusDays(1); val rule = paceText(plan.times, plan.days)
        val why = if (t.round != null) "Você já fez este exercício desta vez. Faltam os outros do treino." else "Você já fez este treino."
        return null to Block("$why ${if (plan.owner != null) "Foi definido" else if (plan.mine) "Você definiu" else "O técnico definiu"} “${plan.title}” para $rule. Libera ${day.near()}.", day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), coach = true) }
    fun playerOf(memberId: Long): Player? = store.playerByRemote("m$memberId")
    /** Cria ([id] nulo) ou corrige um treino do time. */
    suspend fun savePlan(id: Long?, title: String, drills: List<String>, memberIds: List<Long>, times: Int, days: Int, clock: Map<String, Int> = emptyMap(), color: Int? = null): Reply =
        call(if (id == null) "POST" else "PATCH", "/time/planos" + (id?.let { "/$it" } ?: ""), JSONObject().put("titulo", title).put("exercicios", JSONArray(drills)).put("membros", JSONArray(memberIds)).put("vezes", times).put("dias", days).put("tempos", JSONObject(clock)).put("cor", color)).also { if (it.ok) it.obj?.let(::apply) }
    private fun path(p: CoachPlan) = if (p.owner != null) "/time/membros/${p.owner}/planos/" else if (p.mine) "/eu/planos/" else "/time/planos/"
    suspend fun setPlanActive(plan: CoachPlan, on: Boolean): Reply = call("PATCH", path(plan) + plan.id, JSONObject().put("ativo", on)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun deletePlan(plan: CoachPlan): Reply = call("DELETE", path(plan) + plan.id).also { if (it.ok) it.obj?.let(::apply) }
    /** Cria ([id] nulo) ou corrige um treino do próprio jogador: não vai para mais ninguém. [owner]: no aparelho do técnico, o atleta escolhido. */
    suspend fun saveOwnPlan(id: Long?, title: String, drills: List<String>, times: Int, days: Int, clock: Map<String, Int> = emptyMap(), owner: Long? = null, color: Int? = null): Reply =
        call(if (id == null) "POST" else "PATCH", (if (owner != null) "/time/membros/$owner/planos" else "/eu/planos") + (id?.let { "/$it" } ?: ""), JSONObject().put("titulo", title).put("exercicios", JSONArray(drills)).put("vezes", times).put("dias", days).put("tempos", JSONObject(clock)).put("cor", color)).also { if (it.ok) it.obj?.let(::apply) }

    // ---- mensagens
    var messages by mutableStateOf(readMessages(store.text("mensagens"))); private set
    val unread get() = messages.count { !it.opened }
    private fun setMessages(a: JSONArray) { store.putText("mensagens", a.toString()); messages = readMessages(a.toString()) }
    /** Aberturas e leituras que o servidor ainda não sabe (sem internet): "id:envio:passo". */
    private var tell: List<String> get() = store.text("msg_avisar").orEmpty().split(",").filter { it.isNotEmpty() }; set(v) = store.putText("msg_avisar", v.distinct().joinToString(",").ifEmpty { null })
    private fun readMessages(t: String?): List<Message> = try { val a = JSONArray(t ?: "[]"); val seen = tell; (0 until a.length()).map { a.getJSONObject(it).let { o ->
        val id = o.getLong("id"); val n = o.optInt("envio", 1); val l = o.optJSONArray("midias")
        Message(id, o.optString("titulo"), o.optString("texto"), o.optLong("em"), n, o.optBoolean("aberta") || seen.any { s -> s.startsWith("$id:$n:") },
            (0 until (l?.length() ?: 0)).map { i -> l!!.getJSONObject(i).let { m -> Media(m.getLong("id"), m.optString("tipo"), m.optString("nome"), m.optLong("tamanho"), m.optString("mostra")) } }, o.optBoolean("flash"), o.optString("link").takeIf { it.startsWith("https://") || it.startsWith("http://") }.orEmpty()) } } } catch (e: Exception) { emptyList() }
    suspend fun loadMessages() { if (!enabled || !signedIn) return
        for (x in tell) { val (id, _, step) = x.split(":"); val r = call("POST", "/mensagens/$id/$step", JSONObject()); if (r.code == 0) return; tell = tell - x }
        call("GET", "/mensagens").obj?.let(::take) }
    /** Até onde este celular já sabe. O servidor segura a resposta até haver algo depois disto. */
    private var mark: String? = null
    private fun take(o: JSONObject) { o.optJSONArray("mensagens")?.let(::setMessages); mark = o.optString("marca").takeIf { it.isNotEmpty() } }
    /** Fica esperando a próxima mensagem; volta assim que ela chega, ou em 25 s sem novidade. Falso: tente mais tarde. */
    suspend fun awaitMessages(): Boolean { if (!enabled || !signedIn) return false
        val from = mark ?: run { loadMessages(); return mark != null }
        val r = call("GET", "/mensagens?marca=" + java.net.URLEncoder.encode(from, "UTF-8"), wait = 40_000); r.obj?.takeIf { r.ok }?.let(::take); return r.ok && mark != null }
    /** [step]: "aberta" ao abrir, "lida" quando a pessoa chega ao fim. Vale na hora no aparelho. */
    suspend fun markAll(l: List<Message>) { tell = tell + l.flatMap { listOf("${it.key}:aberta", "${it.key}:lida") }; val ids = l.map { it.id }.toSet(); messages = messages.map { if (it.id in ids) it.copy(opened = true) else it }; loadMessages() }
    suspend fun mark(m: Message, step: String) { tell = tell + "${m.key}:$step"; messages = messages.map { if (it.id == m.id) it.copy(opened = true) else it }; loadMessages() }
    /** Baixa um anexo para a pasta temporária do app. */
    suspend fun file(dir: java.io.File, m: Media): java.io.File? = withContext(Dispatchers.IO) { runCatching {
        val out = java.io.File(dir, "mensagens/${m.id}_" + m.name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(60)); if (out.exists() && out.length() > 0) return@runCatching out
        out.parentFile?.mkdirs(); val c = URL(base.trimEnd('/') + "/mensagens/midias/${m.id}").openConnection() as HttpURLConnection; c.connectTimeout = 8000; c.readTimeout = 60000; c.setRequestProperty("Authorization", "Bearer $token")
        if (c.responseCode != 200) return@runCatching null
        val tmp = java.io.File(out.path + ".parte"); c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }; tmp.renameTo(out); out }.getOrNull() }

    // ---- time
    /** [guardian]: nome do responsável que autorizou, se o atleta é menor de 18 anos. */
    suspend fun addMember(name: String, height: Int, email: String?, password: String?, look: String, guardian: String?): Reply = call("POST", "/time/membros", JSONObject().age(guardian).put("autorizado", true).put("nome", name).put("altura", height).put("visual", look).apply { if (!email.isNullOrBlank()) { put("email", email); put("senha", password) } }).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun invite(email: String): Reply = call("POST", "/time/convites", JSONObject().put("email", email)).also { if (it.ok) it.obj?.let(::apply) }
    /** Manda o convite de novo: um recusado volta a valer, um pendente sai e entra outra vez. */
    suspend fun inviteAgain(m: Member): Reply { if (m.invite == "pendente") removeMember(m).let { if (!it.ok) return it }; return invite(m.email.orEmpty()) }
    suspend fun setMemberActive(m: Member, on: Boolean): Reply = call("PATCH", "/time/membros/${m.id}", JSONObject().put("ativo", on)).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun editMember(id: Long, name: String, height: Int, look: String?): Reply = call("PATCH", "/time/membros/$id", JSONObject().put("nome", name).put("altura", height).apply { look?.let { put("visual", it) } }).also { if (it.ok) it.obj?.let(::apply) }
    suspend fun removeMember(m: Member): Reply = call("DELETE", "/time/membros/${m.id}").also { if (it.ok) it.obj?.let(::apply) }
    suspend fun answer(i: Invite, yes: Boolean): Reply = call("POST", "/convites/${i.id}/${if (yes) "aceitar" else "recusar"}").also { if (it.ok) it.obj?.let(::apply) }
    suspend fun saveMe(name: String, height: Int, look: String?): Reply = call("PATCH", "/eu", JSONObject().put("nome", name).put("altura", height).apply { look?.let { put("visual", it) } }).also { if (it.ok) it.obj?.let(::apply) }
    /** Nome, altura e visual mudados no aparelho vão para a conta (a própria ou a do atleta). */
    suspend fun savePlayer(p: Player) { if (!signedIn) return; val r = store.remoteOf(p) ?: return
        if (r == "eu") saveMe(p.name, p.heightCm, p.look.code()) else if (r.startsWith("m") && admin) editMember(r.drop(1).toLong(), p.name, p.heightCm, p.look.code()) }
    fun memberOf(p: Player): Member? = store.remoteOf(p)?.takeIf { it.startsWith("m") }?.drop(1)?.toLongOrNull()?.let { id -> members.firstOrNull { it.id == id } }

    // Por último: as telas abrem com o que foi guardado (convites, time, pagamentos), antes de a internet responder.
    init { readPhoto(); if (token != null) runCatching { store.text("eu_guardado")?.let { show(JSONObject(it)) } } }
}

data class ShopCategory(val id: Long, val name: String)
/** [price] em centavos; [store]: o site da loja. */
/** Nome, preço e descrição vêm vazios quando o master escolheu não mostrar. */
data class ShopItem(val id: Long, val category: Long, val name: String, val price: Long?, val text: String, val imageAt: Long?)
data class Shop(val categories: List<ShopCategory>, val items: List<ShopItem>)
