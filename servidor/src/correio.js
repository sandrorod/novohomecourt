import net from 'node:net'
import tls from 'node:tls'
import crypto from 'node:crypto'

/**
 * Envio de e-mail por SMTP, sem biblioteca: serve para o e-mail do próprio domínio (Contabo, cPanel), Gmail com senha de app ou Brevo.
 * Só conversa com criptografia: porta 465 (TLS direto) ou 587/2525 (STARTTLS). Sem ela, a senha não sai daqui.
 * Devolve null se faltar alguma coisa; aí o servidor funciona sem confirmação de e-mail e sem "Esqueci a senha".
 */
const ENDERECO = /^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+$/
const b64 = s => Buffer.from(s, 'utf8').toString('base64')
const linhas = s => b64(s).replace(/.{76}(?=.)/g, '$&\r\n')
const titulo = s => { const l = []; let p = ''; for (const c of String(s).replace(/[\r\n]/g, ' ')) { if (Buffer.byteLength(p + c) > 42) { l.push(p); p = '' } p += c } l.push(p); return l.map(x => `=?UTF-8?B?${b64(x)}?=`).join('\r\n ') }

export function mensagem({ de, nome, para, assunto, texto, html, agora = Date.now() }) {
  const corte = crypto.randomBytes(16).toString('hex')
  const parte = (tipo, t) => `--${corte}\r\nContent-Type: ${tipo}; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n${linhas(t)}\r\n`
  return [`From: ${titulo(nome)} <${de}>`, `To: <${para}>`, `Subject: ${titulo(assunto)}`, `Date: ${new Date(agora).toUTCString().replace('GMT', '+0000')}`,
    `Message-ID: <${crypto.randomUUID()}@${de.split('@')[1]}>`, 'Auto-Submitted: auto-generated', 'MIME-Version: 1.0', `Content-Type: multipart/alternative; boundary="${corte}"`, '', ''].join('\r\n') +
    parte('text/plain', texto) + parte('text/html', html) + `--${corte}--\r\n`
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

const pagina = (cabeca, meio, fim) => `<!doctype html><html lang="pt-BR"><body style="margin:0;background:#f3f1ee;padding:28px 14px;font-family:Arial,Helvetica,sans-serif;color:#1b1714"><table role="presentation" width="100%" style="max-width:480px;margin:auto;background:#fff;border-radius:14px"><tr><td style="padding:28px"><p style="margin:0 0 22px;font-size:20px"><b style="font-size:24px">LABS</b> Mais Basquete</p><p style="margin:0;font-size:17px;line-height:1.5">${cabeca}</p>${meio}<p style="margin:0;font-size:14px;line-height:1.5;color:#655c55">${fim}</p></td></tr></table></body></html>`
const comCodigo = (assunto, cabeca, codigo, fim) => ({ assunto, texto: `${cabeca}\n\n${codigo}\n\n${fim}`, html: pagina(cabeca, `<p style="margin:22px 0;font-size:36px;font-weight:bold;letter-spacing:8px;color:#b9430a">${codigo}</p>`, fim) })
/** Nada do que a pessoa escreveu (nome, por exemplo) entra no e-mail: ele não serve para levar recado de terceiros. */
export const CARTAS = {
  senha: c => comCodigo('Código para criar uma senha nova', 'Digite este código no app para criar uma senha nova:', c, 'Vale por 15 minutos. Não passe este código para ninguém. Se não foi você que pediu, ignore: a sua senha continua a mesma.'),
  email: c => comCodigo('Confirme o seu e-mail', 'Digite este código no app para confirmar o seu e-mail:', c, 'Vale por 15 minutos. Não passe este código para ninguém. Se você não criou uma conta no app, ignore este e-mail.'),
  /** Conta criada. [porTecnico]: quem criou foi o técnico, ao cadastrar o atleta. */
  criada: porTecnico => {
    const a = porTecnico ? 'O seu técnico criou uma conta para você no LABS Mais Basquete com este e-mail.' : 'Boas-vindas! A sua conta no LABS Mais Basquete foi criada com este e-mail.'
    const p = [porTecnico ? 'Para entrar, abra o app, toque em "Já tenho conta" e use este e-mail e a senha que o técnico passou.' : 'Para entrar em outro celular, toque em "Já tenho conta" e use este e-mail e a sua senha.',
      'Os seus treinos ficam guardados na conta. Ela abre em um celular por vez.', 'Se esquecer a senha, toque em "Esqueci a senha" na entrada do app.']
    const f = 'Nunca pedimos a sua senha por e-mail. Se você não esperava esta conta, responda este e-mail para avisar.'
    return { assunto: 'A sua conta no LABS Mais Basquete foi criada', texto: `${a}\n\n${p.join('\n\n')}\n\n${f}`,
      html: pagina(`<b>${a}</b>`, `<div style="margin:18px 0 22px">${p.map(x => `<p style="margin:0 0 12px;font-size:16px;line-height:1.5">${x}</p>`).join('')}</div>`, f) }
  },
  trocada: () => { const a = 'A senha da sua conta no app foi trocada agora.', f = 'Se foi você, está tudo certo. Se não foi, abra o app, toque em "Já tenho conta" e depois em "Esqueci a senha" para criar outra.'; return { assunto: 'A sua senha foi trocada', texto: `${a}\n\n${f}`, html: pagina(a, '<p style="margin:0 0 16px"></p>', f) } },
}
