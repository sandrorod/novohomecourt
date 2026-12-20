package app.chua

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Maior de idade, ou menor com o nome de quem autorizou. */
class Age { var adult by mutableStateOf<Boolean?>(null); var name by mutableStateOf("")
    /** Nome do responsável, só para menor de idade. */ val guardian get() = if (adult == false) name.trim() else null
    val error get() = if (adult == null) "Diga se você tem 18 anos ou mais." else if (adult == false && name.trim().length < 3) "Escreva o nome do seu responsável." else null }

/** [athlete]: quem responde é o técnico, sobre o atleta que está cadastrando. */
@Composable fun AgeChoice(a: Age, modifier: Modifier = Modifier, athlete: Boolean = false) = Column(modifier.fillMaxWidth()) {
    @Composable fun option(v: Boolean, text: String) = Row(Modifier.fillMaxWidth().selectable(a.adult == v, role = Role.RadioButton) { a.adult = v }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).border(if (a.adult == v) 7.dp else 1.5.dp, if (a.adult == v) Ball else Soft, CircleShape)); Text(text, Modifier.padding(start = 12.dp), fontSize = 16.sp) }
    option(true, if (athlete) "Tem 18 anos ou mais" else "Tenho 18 anos ou mais"); option(false, if (athlete) "Tem menos de 18 anos" else "Tenho menos de 18 anos")
    if (a.adult == false) { OutlinedTextField(a.name, { a.name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nome do pai, da mãe ou do responsável") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        Text(if (athlete) "Escreva o nome de quem autorizou. Ele fica registrado." else "Essa pessoa precisa ler os termos e autorizar o uso. O nome fica registrado.", Modifier.padding(top = 4.dp), color = Soft, fontSize = 14.sp) } }

/** Conta sem aceite desta versão dos termos: o essencial em quatro frases, os textos completos e a idade. */
@Composable fun TermsScreen(account: Account) {
    val scope = rememberCoroutineScope(); val uri = LocalUriHandler.current; val age = remember { Age() }; var err by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val scroll = rememberScrollState(); val side = wide()
    LaunchedEffect(err, age.adult) { if (err != null || age.adult == false) { withFrameNanos { }; scroll.animateScrollTo(scroll.maxValue) } }
    LaunchedEffect(age.adult, age.name) { err = null }
    @Composable fun point(lead: String, rest: String) = Text(buildAnnotatedString { withStyle(SpanStyle(color = Ink, fontWeight = FontWeight.SemiBold)) { append(lead) }; append(" $rest") }, Modifier.padding(bottom = 14.dp), color = Soft, fontSize = 16.sp, lineHeight = 23.sp)
    @Composable fun paper(text: String, page: String) = Column { HorizontalDivider(color = Rule); Row(Modifier.fillMaxWidth().clickable { runCatching { uri.openUri("$SITE/$page") } }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium); Glyph(Ic.NEXT, Soft, 20) } }
    Column(Modifier.fillMaxSize().background(Ground).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!side) Box(Modifier.fillMaxWidth().height(230.dp)) { Scene(Drills.shooting.first(), Modifier.fillMaxSize(), run = true, scale = .74f, foot = .9f)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.72f to Color.Transparent, 1f to Ground))) } else Spacer(Modifier.statusBarsPadding().height(20.dp))
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 22.dp)) {
                Text("O combinado antes do jogo", Modifier.padding(top = 4.dp, bottom = 16.dp), fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-.5).sp)
                point("A câmera não sai do celular.", "Ela conta os arremessos e os movimentos aqui mesmo. Só os números vão para a sua conta.")
                point("Quem é de um time divide os treinos.", "O técnico vê o seu nome, foto, altura, e-mail e resultados. Você sai do time quando quiser.")
                point("Os dados são seus.", "Em Ajustes, dá para baixar uma cópia ou apagar a conta.")
                point("Sentiu dor, pare.", "O app não substitui médico nem professor.")
                paper("Termos de uso", "termos.html"); paper("Política de privacidade", "privacidade.html"); HorizontalDivider(color = Rule)
                AgeChoice(age, Modifier.padding(top = 14.dp, bottom = 10.dp))
                err?.let { Text(it, Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.error, fontSize = 15.sp) }
            } }
        HorizontalDivider(color = Rule)
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 22.dp).padding(top = 12.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            BigButton(if (busy) "Aguarde…" else "Li, aceito e quero treinar", Modifier.fillMaxWidth()) { if (busy) return@BigButton; err = age.error; if (err == null) { busy = true; scope.launch { val r = account.accept(age.guardian); busy = false; err = if (r.ok) null else r.message } } }
            TextButton({ scope.launch { account.signOut() } }, Modifier.heightIn(min = 48.dp)) { Text("Não aceito, sair da conta", color = Soft) } }
    }
}
