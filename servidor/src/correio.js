import net from 'node:net'
import tls from 'node:tls'
import crypto from 'node:crypto'
import { readFileSync } from 'node:fs'

/**
 * Envio de e-mail por SMTP, sem biblioteca: serve para o e-mail do próprio domínio (Contabo, cPanel), Gmail com senha de app ou Brevo.
 * Só conversa com criptografia: porta 465 (TLS direto) ou 587/2525 (STARTTLS). Sem ela, a senha não sai daqui.
 * Devolve null se faltar alguma coisa; aí o servidor funciona sem confirmação de e-mail e sem "Esqueci a senha".
 */
const ENDERECO = /^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+$/
const b64 = s => Buffer.from(s, 'utf8').toString('base64')
const quebra = s => s.replace(/.{76}(?=.)/g, '$&\r\n'), linhas = s => quebra(b64(s))
const LOGO = readFileSync(new URL('./logo-email.png', import.meta.url)).toString('base64')
const titulo = s => { const l = []; let p = ''; for (const c of String(s).replace(/[\r\n]/g, ' ')) { if (Buffer.byteLength(p + c) > 42) { l.push(p); p = '' } p += c } l.push(p); return l.map(x => `=?UTF-8?B?${b64(x)}?=`).join('\r\n ') }

/** [fotos]: aparecem no corpo, pelo endereço cid:foto0@labs, foto1... [anexos]: arquivos. [sair]: o link para parar de receber, que o leitor de e-mail mostra num botão. */
export function mensagem({ de, nome, para, assunto, texto, html, agora = Date.now(), fotos = [], anexos = [], sair = '' }) {
  const corte = crypto.randomBytes(16).toString('hex'), dentro = crypto.randomBytes(16).toString('hex')
  const parte = (c, tipo, t) => `--${c}\r\nContent-Type: ${tipo}; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n${linhas(t)}\r\n`
  // O logo vai junto da carta: aparece sem a pessoa ter de liberar imagens da internet, e ninguém fica sabendo quando ela abriu.
  const junto = crypto.randomBytes(16).toString('hex'), limpo = n => String(n).normalize('NFD').replace(/[^\w.-]+/g, '-').slice(0, 60) || 'anexo'
  const foto = (f, i) => `--${dentro}\r\nContent-Type: ${f.tipo}; name="${limpo(f.nome)}"\r\nContent-Transfer-Encoding: base64\r\nContent-ID: <foto${i}@labs>\r\nContent-Disposition: inline; filename="${limpo(f.nome)}"\r\n\r\n${quebra(f.dados)}\r\n`
  const comLogo = html.includes('cid:logo@labs')
  const pagina = !comLogo ? parte(corte, 'text/html', html) : `--${corte}\r\nContent-Type: multipart/related; boundary="${dentro}"\r\n\r\n` + parte(dentro, 'text/html', html) +
    `--${dentro}\r\nContent-Type: image/png; name="labs.png"\r\nContent-Transfer-Encoding: base64\r\nContent-ID: <logo@labs>\r\nContent-Disposition: inline; filename="labs.png"\r\n\r\n${quebra(LOGO)}\r\n${fotos.map(foto).join('')}--${dentro}--\r\n`
  const alternativa = `Content-Type: multipart/alternative; boundary="${corte}"\r\n\r\n` + parte(corte, 'text/plain', texto) + pagina + `--${corte}--\r\n`
  const corpo = !anexos.length ? alternativa : `Content-Type: multipart/mixed; boundary="${junto}"\r\n\r\n--${junto}\r\n${alternativa}` + anexos.map(a => `--${junto}\r\nContent-Type: ${a.tipo}; name="${limpo(a.nome)}"\r\nContent-Transfer-Encoding: base64\r\nContent-Disposition: attachment; filename="${limpo(a.nome)}"\r\n\r\n${quebra(a.dados)}\r\n`).join('') + `--${junto}--\r\n`
  return [`From: ${titulo(nome)} <${de}>`, `To: <${para}>`, `Subject: ${titulo(assunto)}`, `Date: ${new Date(agora).toUTCString().replace('GMT', '+0000')}`,
    `Message-ID: <${crypto.randomUUID()}@${de.split('@')[1]}>`, 'Auto-Submitted: auto-generated', ...(sair ? [`List-Unsubscribe: <${sair}>`, 'List-Unsubscribe-Post: List-Unsubscribe=One-Click'] : []), 'MIME-Version: 1.0', corpo].join('\r\n')
}

export function criarCorreio({ servidor, porta = 465, usuario, senha, remetente, nome = 'LABS Mais Basquete', prazo = 20_000, tlsExtra = {} } = {}) {
  porta = Number(porta) || 465; remetente = remetente || usuario
  if (!servidor || !usuario || !senha || !ENDERECO.test(String(remetente))) return null
  const opcoesTls = { servername: net.isIP(servidor) ? undefined : servidor, minVersion: 'TLSv1.2', ...tlsExtra }

  /** Abre, entra e, se houver [carta], manda. Sem carta, só confere se a senha funciona. */
  async function conversar(carta) {
    let s = porta === 465 ? tls.connect({ host: servidor, port: porta, ...opcoesTls }) : net.connect({ host: servidor, port: porta })
    let guardado = '', espera = null, falha = null, prontas = []
    const cair = e => { falha ??= e; espera?.no(falha); espera = null }
    const ouvir = x => { x.setEncoding('utf8'); x.on('error', cair); x.on('close', () => cair(new Error('o servidor de e-mail fechou a conexão')))
      x.on('data', d => { guardado += d; if (guardado.length > 100_000) return cair(new Error('resposta grande demais'))
        // A resposta termina na linha com espaço depois do número ("250 ok"); com traço, ainda vem mais.
        for (let m; (m = /^(?:\d{3}-[^\n]*\n)*(\d{3})(?: [^\n]*)?\n/.exec(guardado));) { guardado = guardado.slice(m[0].length); const r = { n: Number(m[1]), t: m[0] }; if (espera) { espera.ok(r); espera = null } else prontas.push(r) } }) }
    ouvir(s)
    const relogio = setTimeout(() => cair(new Error('o servidor de e-mail demorou demais')), prazo)
    const ler = () => prontas.length ? Promise.resolve(prontas.shift()) : falha ? Promise.reject(falha) : new Promise((ok, no) => { espera = { ok, no } })
    /** [oQue] vai para o erro: nunca o comando, que pode ter a senha. */
    const pedir = async (cmd, certo, oQue) => { if (cmd != null) s.write(`${cmd}\r\n`); const r = await ler(); if (!certo.includes(r.n)) throw new Error(`${oQue}: o servidor de e-mail respondeu ${r.n}`); return r }
    try {
      const eu = `EHLO ${remetente.split('@')[1]}`
      await pedir(null, [220], 'conexão'); let sabe = await pedir(eu, [250], 'apresentação')
      if (porta !== 465) {
        if (!/STARTTLS/i.test(sabe.t)) throw new Error('o servidor de e-mail não oferece criptografia nesta porta')
        await pedir('STARTTLS', [220], 'criptografia')
        if (guardado || prontas.length) throw new Error('resposta fora de hora antes da criptografia')
        const cru = s; cru.removeAllListeners(); cru.on('error', cair)
        s = tls.connect({ socket: cru, ...opcoesTls }); ouvir(s)
        await new Promise((ok, no) => { if (falha) return no(falha); espera = { ok, no }; s.once('secureConnect', () => { espera = null; ok() }) })
        sabe = await pedir(eu, [250], 'apresentação')
      }
      if (/AUTH[^\r\n]*\bPLAIN\b/i.test(sabe.t)) await pedir(`AUTH PLAIN ${b64(`\0${usuario}\0${senha}`)}`, [235], 'usuário e senha')
      else { await pedir('AUTH LOGIN', [334], 'usuário e senha'); await pedir(b64(usuario), [334], 'usuário e senha'); await pedir(b64(senha), [235], 'usuário e senha') }
      if (carta) {
        await pedir(`MAIL FROM:<${remetente}>`, [250], 'remetente'); await pedir(`RCPT TO:<${carta.para}>`, [250, 251], 'destinatário'); await pedir('DATA', [354], 'envio')
        await pedir(`${mensagem({ de: remetente, nome, ...carta }).replace(/^\./gm, '..')}.`, [250], 'envio')
      }
      s.write('QUIT\r\n')
    } finally { clearTimeout(relogio); s.removeAllListeners('close'); s.on('error', () => {}); s.end(); setTimeout(() => s.destroy(), 500).unref() }
  }
  return { remetente,
    enviar: async carta => { if (!ENDERECO.test(String(carta.para)) || carta.para.length > 200) throw new Error('endereço de e-mail recusado'); await conversar(carta) },
    conferir: () => conversar(null) }
}

const SITE = 'labs.maisbasquete.com.br', F = 'font-family:Arial,Helvetica,sans-serif'
/**
 * O primeiro nome, para o cumprimento. O nome é texto livre de quem criou a conta, e a carta pode ir para o e-mail de outra pessoa:
 * só passa uma palavra curta, feita de letras. Assim ele não leva link, telefone nem recado de terceiros.
 */
export const primeiroNome = n => { const p = String(n ?? '').trim().split(/\s+/)[0] ?? ''; return /^\p{L}[\p{L}'’-]{1,19}$/u.test(p) ? p : '' }
const ola = nome => { const n = primeiroNome(nome); return n ? `Olá, ${n}!` : 'Olá!' }
/** A carta inteira, em tabelas e com o estilo em cada parte, porque é o que os leitores de e-mail entendem. [resumo]: a linha que aparece na lista de mensagens. */
const pagina = ({ titulo, resumo, meio, fim, nota = 'Mensagem automática sobre a sua conta. Precisa de ajuda? Responda este e-mail.' }) => `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light"><title>${titulo}</title></head><body style="margin:0;padding:0;background:#eceef1">
<div style="display:none;max-height:0;overflow:hidden;opacity:0">${resumo}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#eceef1"><tr><td align="center" style="padding:28px 12px">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:520px;background:#ffffff;border-radius:16px;overflow:hidden">
<tr><td bgcolor="#0d0f12" style="background:#0d0f12;padding:24px 32px 20px"><img src="cid:logo@labs" width="210" height="37" alt="LABS Mais Basquete" style="display:block;border:0;color:#ffffff;${F};font-size:20px;font-weight:bold"></td></tr>
<tr><td bgcolor="#ff6a16" style="background:#ff6a16;height:4px;line-height:4px;font-size:0">&nbsp;</td></tr>
<tr><td style="padding:32px 32px 8px;${F};color:#14161a"><h1 style="margin:0 0 18px;font-size:24px;line-height:1.25;font-weight:bold">${titulo}</h1>${meio}</td></tr>
${fim ? `<tr><td style="padding:8px 32px 28px;${F}"><table role="presentation" width="100%" cellpadding="0" cellspacing="0"><tr><td bgcolor="#f5f6f8" style="background:#f5f6f8;border-radius:10px;padding:14px 16px;font-size:14px;line-height:1.5;color:#4b515b">${fim}</td></tr></table></td></tr>` : ''}
<tr><td style="padding:18px 32px 24px;border-top:1px solid #e4e6ea;${F};font-size:13px;line-height:1.6;color:#6a707b"><b style="color:#14161a">LABS Mais Basquete</b><br>Treino de basquete pela câmera do celular<br><a href="https://${SITE}" style="color:#b9430a">${SITE}</a><br><br>${nota}</td></tr>
</table></td></tr></table></body></html>`
const reais = c => (c / 100).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' }).replace(/\s/g, ' '), data = t => new Date(t).toLocaleDateString('pt-BR', { timeZone: 'America/Sao_Paulo' })
const P = t => `<p style="margin:0 0 14px;font-size:16px;line-height:1.55">${t}</p>`
const caixa = c => `<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="margin:6px 0 20px"><tr><td align="center" bgcolor="#fff3ea" style="background:#fff3ea;border:1px solid #ffcfae;border-radius:12px;padding:20px 8px"><div style="font-size:13px;color:#7a4a2c;padding-bottom:6px">Seu código</div><div style="font-size:36px;line-height:1.2;font-weight:bold;letter-spacing:8px;color:#14161a;font-family:'Courier New',Courier,monospace">${c}</div></td></tr></table>`
const lista = l => `<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="margin:4px 0 10px">${l.map(x => `<tr><td width="20" valign="top" style="padding:0 0 12px;font-size:16px;line-height:1.5;color:#ff6a16;font-weight:bold">•</td><td style="padding:0 0 12px;font-size:16px;line-height:1.5;color:#14161a">${x}</td></tr>`).join('')}</table>`
const tabela = l => `<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="margin:6px 0 18px;border:1px solid #e4e6ea;border-radius:12px">${l.map(([k, v], i) => `<tr><td style="padding:12px 16px;font-size:15px;color:#6a707b${i ? ';border-top:1px solid #e4e6ea' : ''}">${k}</td><td align="right" style="padding:12px 16px;font-size:15px;font-weight:bold;color:#14161a${i ? ';border-top:1px solid #e4e6ea' : ''}">${v}</td></tr>`).join('')}</table>`
const botao = b => `<table role="presentation" cellpadding="0" cellspacing="0" style="margin:4px 0 22px"><tr><td bgcolor="#ff6a16" style="background:#ff6a16;border-radius:10px"><a href="${b.link}" style="display:inline-block;padding:14px 26px;font-size:16px;font-weight:bold;color:#14161a;text-decoration:none">${b.texto}</a></td></tr></table>`
const RODAPE = `LABS Mais Basquete\nhttps://${SITE}\nMensagem automática sobre a sua conta. Precisa de ajuda? Responda este e-mail.`
const carta = ({ assunto, titulo = assunto, nome, resumo, frases, codigo, dados = [], acao, itens = [], fim }) => ({ assunto,
  texto: [titulo, ola(nome), ...frases, ...(codigo ? [codigo] : []), ...(dados.length ? [dados.map(([k, v]) => `${k}: ${v}`).join('\n')] : []), ...(acao ? [`${acao.texto}: ${acao.link}`] : []), ...itens.map(i => `- ${i}`), fim, RODAPE].join('\n\n'),
  html: pagina({ titulo, resumo: resumo ?? frases[0], meio: P(ola(nome)) + frases.map(P).join('') + (codigo ? caixa(codigo) : '') + (dados.length ? tabela(dados) : '') + (acao ? botao(acao) : '') + (itens.length ? lista(itens) : ''), fim }) })
const seguro = t => String(t).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`)
/** O texto que o master escreveu, com os links clicáveis e os parágrafos dele. */
const paragrafos = t => t.split(/\n{2,}/).map(p => P(p.split(/((?:https?:\/\/|www\.)[^\s<>"']+)/i).map((x, i) => { if (!(i % 2)) return seguro(x); const fim = x.match(/[.,;:!?)\]]+$/)?.[0] ?? '', u = x.slice(0, x.length - fim.length); return `<a href="${seguro(/^http/i.test(u) ? u : 'https://' + u)}" style="color:#b9430a">${seguro(u)}</a>${seguro(fim)}` }).join('').replace(/\n/g, '<br>'))).join('')
/** A mensagem do painel como e-mail: o mesmo título, texto, imagens e PDF. Vídeo não vai por e-mail; quem recebe também no app fica sabendo onde ver. */
export function cartaDaMensagem({ titulo, texto, link, canal, midias = [] }, sair) {
  const fotos = midias.filter(m => m.tipo.startsWith('image/')), anexos = midias.filter(m => m.tipo === 'application/pdf'), video = canal === 'ambos' && midias.some(m => m.tipo.startsWith('video/')) ? 'Esta mensagem tem um vídeo. Para ver, abra o sininho no app.' : ''
  const img = fotos.map((f, i) => { const x = `<img src="cid:foto${i}@labs" width="456" alt="" style="display:block;width:100%;height:auto;border:0;border-radius:10px">`; return `<div style="margin:0 0 16px">${link && !i ? `<a href="${seguro(link)}">${x}</a>` : x}</div>` }).join('')
  return { assunto: titulo, fotos, anexos, sair,
    texto: [titulo, texto, link, video, `LABS Mais Basquete\nhttps://${SITE}\nVocê recebeu porque tem conta no app. Para parar de receber: ${sair}`].filter(Boolean).join('\n\n'),
    html: pagina({ titulo: seguro(titulo), resumo: seguro(texto.replace(/\s+/g, ' ').slice(0, 110)), meio: (texto ? paragrafos(texto) : '') + img + (video ? P(video) : ''), nota: `Você recebeu porque tem conta no app. <a href="${seguro(sair)}" style="color:#6a707b">Parar de receber</a>` }) }
}
const VALE = 'O código vale por 15 minutos. Não passe este código para ninguém: nós nunca pedimos por telefone nem por mensagem.'
const ESQUECI = 'abra o app, toque em "Já tenho conta" e depois em "Esqueci a senha" para criar outra'
/** Do que a pessoa escreveu, só o primeiro nome entra, e filtrado (primeiroNome): a carta não serve para levar recado de terceiros. */
export const CARTAS = {
  senha: (c, nome) => carta({ assunto: 'Código para criar uma senha nova', titulo: 'Criar uma senha nova', nome, codigo: c, resumo: 'Use o código no app para criar uma senha nova.',
    frases: ['Recebemos um pedido para criar uma senha nova na sua conta. Digite este código no app:'], fim: `${VALE} Se não foi você que pediu, ignore este e-mail: a sua senha continua a mesma.` }),
  email: (c, nome) => carta({ assunto: 'Confirme o seu e-mail', nome, codigo: c, resumo: 'Use o código no app para confirmar o seu e-mail.',
    frases: ['Falta só um passo para proteger a sua conta. Digite este código no app para confirmar o seu e-mail:'], fim: `${VALE} Se você não criou uma conta no app, ignore este e-mail.` }),
  /** Vai para o endereço novo, que ainda pode ser de outra pessoa: sem nome. */
  novo: c => carta({ assunto: 'Confirme o seu novo e-mail', codigo: c, resumo: 'Use o código no app para trocar o e-mail da conta.',
    frases: ['Este endereço foi escolhido como o novo e-mail de uma conta do LABS Mais Basquete. Digite este código no app para concluir a troca:'], fim: `${VALE} Se não foi você, ignore este e-mail: nada muda.` }),
  /** Vai para o endereço antigo. */
  emailTrocado: nome => carta({ assunto: 'O e-mail da sua conta foi trocado', nome, frases: ['O e-mail da sua conta no LABS Mais Basquete acabou de ser trocado. A partir de agora, a entrada no app é com o endereço novo, e este deixa de receber mensagens da conta.'],
    fim: 'Se foi você, está tudo certo. Se não foi, responda este e-mail agora para a gente ajudar.' }),
  /** Conta criada. [porTecnico]: quem criou foi o técnico, ao cadastrar o atleta. */
  criada: (porTecnico, nome) => carta({ assunto: 'A sua conta no LABS Mais Basquete foi criada', titulo: porTecnico ? 'A sua conta está pronta' : 'Boas-vindas ao LABS', nome,
    frases: [porTecnico ? 'O seu técnico criou uma conta para você no LABS Mais Basquete com este e-mail.' : 'A sua conta no LABS Mais Basquete foi criada com este e-mail. Agora é só treinar: o app conta as suas cestas pela câmera do celular.'],
    itens: [porTecnico ? 'Para entrar, abra o app, toque em "Já tenho conta" e use este e-mail e a senha que o técnico passou.' : 'Para entrar em outro celular, toque em "Já tenho conta" e use este e-mail e a sua senha.',
      'Os seus treinos ficam guardados na conta. Ela abre em um celular por vez.', 'Se esquecer a senha, toque em "Esqueci a senha" na entrada do app.'],
    fim: 'Nunca pedimos a sua senha por e-mail. Se você não esperava esta conta, responda este e-mail para avisar.' }),
  /** Pagamento recebido. [semConta]: comprou com um e-mail que ainda não tem conta (ou não foi confirmado): o plano espera por ela. */
  compra: ({ nome, plano, vagas, valor, forma, vence, renovou, semConta }) => carta({ assunto: renovou ? 'Renovação confirmada' : 'Compra confirmada', nome,
    frases: [renovou ? 'Recebemos o pagamento da renovação do seu plano. Obrigado por continuar treinando com a gente!' : 'Recebemos o seu pagamento. Obrigado pela compra e bom treino!',
      ...(semConta ? ['Para liberar o plano, abra o app, crie uma conta com este mesmo e-mail (ou entre na sua) e confirme o e-mail com o código que enviamos.'] : [])],
    dados: [['Plano', plano], ...(vagas > 1 ? [['Jogadores', vagas]] : []), ...(valor ? [['Valor', reais(valor)]] : []), ...(forma ? [['Pagamento', forma]] : []), ['Válido até', data(vence)]],
    fim: 'O pagamento é processado pela Greenn, que envia o comprovante. Para ver o seu plano, abra Ajustes e toque em Conta e plano. Não reconhece esta compra? Responda este e-mail.' }),
  /** [dias]: -1 vence amanhã, 0 vence hoje, 1 a 3 vencido. [acaba]: VIP ou assinatura cancelada, que não renova. [semCobranca]: plano dado pelo master, sem Greenn. */
  vencimento: ({ nome, plano, time, vence, dias, acaba, semCobranca }) => {
    const quando = dias < 0 ? 'vence amanhã' : dias === 0 ? 'vence hoje' : dias === 1 ? 'venceu ontem' : `venceu há ${dias} dias`, resta = 3 - dias
    const volta = `a conta passa para o plano grátis${time ? ', e os atletas do time também' : ''}`
    return carta({ assunto: acaba ? `O seu plano ${dias < 0 ? 'termina amanhã' : 'termina hoje'}` : `O seu plano ${quando}`, nome,
      frases: acaba ? [`Passando para lembrar que o seu plano ${dias < 0 ? 'termina amanhã' : 'termina hoje'}. Depois disso, ${volta}.`, 'Se quiser continuar com tudo liberado, é só escolher um plano.']
        : semCobranca ? [dias <= 0 ? `Passando para lembrar que o seu plano ${quando}.` : `O seu plano ${quando}.`, `${dias <= 0 ? 'O app continua liberado por 3 dias depois do vencimento' : resta > 0 ? `O app continua liberado por mais ${resta === 1 ? '1 dia' : `${resta} dias`} depois de hoje` : 'Hoje é o último dia com tudo liberado'}. Depois disso, ${volta}.`, 'Se quiser continuar com tudo liberado, é só escolher um plano.']
        : dias <= 0 ? [`Passando para lembrar que o seu plano ${quando}.`, 'Se o seu pagamento é automático no cartão, não precisa fazer nada: a renovação acontece sozinha. Se é por Pix ou boleto, use a cobrança enviada pela Greenn.']
        : [`O seu plano ${quando} e ainda não recebemos o pagamento da renovação. Pode ter sido só um imprevisto com o cartão ou com o boleto.`,
          resta > 0 ? `O app continua liberado por mais ${resta === 1 ? '1 dia' : `${resta} dias`} depois de hoje. Sem o pagamento, ${volta}.` : `Hoje é o último dia com tudo liberado. Sem o pagamento, amanhã ${volta}.`],
      dados: [['Plano', plano], [dias > 0 ? 'Venceu em' : acaba ? 'Termina em' : 'Vence em', data(vence)]], acao: { texto: acaba || semCobranca ? 'Ver os planos' : 'Renovar o plano', link: `https://${SITE}/#planos` },
      itens: ['Nada é apagado: os seus treinos e o histórico continuam guardados na conta.', ...(acaba || semCobranca ? [] : ['Se a Greenn já enviou a cobrança, pague por ela, para não assinar duas vezes.'])],
      fim: `${dias > 0 && !semCobranca ? 'Se você já pagou, desconsidere este aviso: a confirmação pode levar algumas horas. ' : ''}Ficou alguma dúvida? Responda este e-mail que a gente ajuda.` })
  },
  trocada: (nome, porTecnico) => carta({ assunto: 'A sua senha foi trocada', nome, frases: [porTecnico ? 'O seu técnico trocou a senha da sua conta no LABS Mais Basquete. Peça a ele a senha nova.' : 'A senha da sua conta no LABS Mais Basquete foi trocada agora.'],
    fim: porTecnico ? `Prefere uma senha só sua? No app, ${ESQUECI.replace('abra o app, ', '')}.` : `Se foi você, está tudo certo. Se não foi, ${ESQUECI}.` }),
}
