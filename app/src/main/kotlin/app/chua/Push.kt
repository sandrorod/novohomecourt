package app.chua

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Aviso na hora com o app fechado, pelo Firebase. O projeto do Firebase vem do nosso servidor, não do APK:
 * ligar ou trocar não exige versão nova. Pelo Google passa só o número da mensagem.
 */
object Push {
    /** Liga o Firebase com a configuração guardada. Falso: servidor sem Firebase, e o app procura sozinho. */
    fun start(ctx: Context, config: String?): Boolean = runCatching {
        if (config == null) return false
        if (FirebaseApp.getApps(ctx).isEmpty()) { val o = JSONObject(config)
            FirebaseApp.initializeApp(ctx, FirebaseOptions.Builder().setProjectId(o.getString("projeto")).setGcmSenderId(o.getString("remetente")).setApplicationId(o.getString("app_id")).setApiKey(o.getString("chave")).build()) }
        true }.getOrDefault(false)
    /** Conta ao servidor qual é este celular. */
    fun register(account: Account) { runCatching { FirebaseMessaging.getInstance().token.addOnSuccessListener { t -> App.scope.launch { account.registerPush(t) } } } }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(t: String) { val a = (application as ChuaApp).account; if (a.signedIn) App.scope.launch { a.registerPush(t) } }
    override fun onMessageReceived(m: RemoteMessage) { if (m.data["mensagem"] == null) return; val app = application as ChuaApp
        // O Android dá poucos segundos para mostrar o aviso; a busca roda antes de devolver o controle.
        runBlocking(Dispatchers.Main) { withTimeoutOrNull(15_000) { app.account.loadMessages(); MessageJob.announce(app, app.account) } } }
}
