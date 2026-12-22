/**
 * E-mails temporários (descartáveis): caixas que somem em minutos, usadas para criar conta sem ser ninguém.
 * Lista própria, sem pacote de terceiros. O master completa com outros domínios no painel (chua_emails_bloqueados).
 */
const DOMINIOS = `
10minutemail.com 10minutemail.net 10minutemail.co.uk 10minutemail.de 10minemail.com 10mail.org 10mail.com 20minutemail.com 20minutemail.it 30minutemail.com 33mail.com
anonbox.net anonymbox.com antispam.de armyspy.com burnermail.io byom.de cool.fr.nf courriel.fr.nf cuvox.de dayrep.com deadaddress.com despam.it
discard.email discardmail.com discardmail.de disposable.com disposableaddress.com disposableemailaddresses.com disposableinbox.com dispostable.com dodgeit.com dodgit.com
dropmail.me e4ward.com easytrashmail.com einrot.com email-fake.com emailfake.com emailondeck.com emailtemporanea.com emailtemporanea.net emailtemporario.com.br emltmp.com
fakeinbox.com fakemail.net fakemailgenerator.com filzmail.com fleckens.hu getairmail.com getnada.com nada.email getonemail.com gishpuppy.com grr.la guerrillamail.biz guerrillamail.com
guerrillamail.de guerrillamail.info guerrillamail.net guerrillamail.org guerrillamailblock.com gustr.com harakirimail.com hidemail.de hmamail.com incognitomail.com incognitomail.org
inboxbear.com inboxkitten.com instant-mail.de jetable.com jetable.fr.nf jetable.net jetable.org jourrapide.com kasmail.com kurzepost.de leeching.net mail-temp.com mail-temporaire.fr
mail.tm mail1a.de mail7.io mailcatch.com maildrop.cc maildu.de mailexpire.com mailforspam.com mailfreeonline.com mailimate.com mailinater.com mailinator.com mailinator.net mailinator.org
mailinator2.com mailmetrash.com mailmoat.com mailnesia.com mailnull.com mailpoof.com mailsac.com mailshell.com mailtemp.info mailtothis.com mailzilla.com meltmail.com mintemail.com
moakt.com moakt.cc mohmal.com mvrht.com mytemp.email mytrashmail.com no-spam.ws nobulk.com noclickemail.com nospam.ze.tc nowmymail.com objectmail.com obobbo.com oneoffemail.com
owlymail.com pookmail.com proxymail.eu punkass.com rcpt.at rhyta.com rmqkr.net safetymail.info sharklasers.com shieldemail.com sneakemail.com snkmail.com sogetthis.com
spam4.me spamavert.com spambog.com spambog.de spambox.us spamcorptastic.com spamday.com spamex.com spamfree24.org spamgourmet.com spamhole.com spaml.com spammotel.com spamspot.com
spamthis.co.uk spamtrail.com superrito.com suremail.info teleworm.us temp-mail.io temp-mail.org temp-mail.ru tempail.com tempemail.co tempemail.net tempinbox.com tempmail.com tempmail.de
tempmail.dev tempmail.net tempmail.plus tempmail.us tempmailo.com tempmails.net tempomail.fr temporaryemail.net temporaryemail.us temporaryinbox.com temporarymail.com tempr.email
tempsky.com thankyou2010.com thisisnotmyrealemail.com throwam.com throwawayemailaddress.com throwawaymail.com tmail.ws tmailinator.com tmpmail.net tmpmail.org trash-mail.com trash-mail.de
trash2009.com trashdevil.com trashemail.de trashmail.at trashmail.com trashmail.de trashmail.io trashmail.me trashmail.net trashmail.org trashmailer.com trashymail.com trbvm.com
tyldd.com uggsrock.com veryrealemail.com vomoto.com wegwerfemail.de wegwerfmail.de wegwerfmail.net wegwerfmail.org wh4f.org yepmail.net yopmail.com yopmail.fr yopmail.net
cool.fr.nf jetable.fr.nf nospam.ze.tc nomail.xl.cx mega.zik.dj speed.1s.fr courriel.fr.nf moncourrier.fr.nf monemail.fr.nf monmail.fr.nf zetmail.com zippymail.info
emailnax.com emailnator.com smailpro.com tempm.com tempmail.email minuteinbox.com fakermail.com luxusmail.org crazymailing.com mailpoof.com 1secmail.com 1secmail.net 1secmail.org

mailnator.com chacuo.net linshiyouxiang.net bccto.me guerrillamail.ca spam.la spamgob.com mail.gw maildrop.ga emlpro.com emlhub.com
`.split(/\s+/).filter(Boolean)

const LISTA = new Set(DOMINIOS)
// Provedores de sempre: nem precisam da consulta ao MX.
const COMUNS = new Set('gmail.com googlemail.com hotmail.com hotmail.com.br outlook.com outlook.com.br live.com msn.com yahoo.com yahoo.com.br icloud.com me.com mac.com uol.com.br bol.com.br terra.com.br ig.com.br globo.com globomail.com r7.com proton.me protonmail.com zoho.com aol.com gmx.com'.split(' '))
// Servidores de entrada (MX) de serviços de caixa temporária. Eles trocam de domínio todo dia, mas recebem tudo nos mesmos servidores.
const MX_PADRAO = /(guerrillamail|mailinator|yopmail|temp-?mail|tmp-?mail|trash-?mail|throwaway|disposable|burner|(^|\.)mail\.(tm|gw)$|1secmail|mailto\.plus|tempmail|dropmail|maildrop|getnada|emailnator|10minute|minute-?inbox|mailnesia|spamgourmet|fake-?mail|moakt|tempr\.email|mohmal|emailondeck|inboxkitten|smailpro|harakirimail|mailpoof|emailfake|email-fake|tempail|tempmailo|internxt|mail-temp|temporary-?mail|anonaddy|33mail)/i
// Nomes que só caixa temporária usa. Vale para subdomínio e domínio novo que ainda não está na lista.
const PADRAO = /(^|[.-])(\d+min(ute)?s?mail|temp-?e?mails?|tmp-?mails?|trash-?e?mails?|throwaway|guerrilla-?mail|mailinator|yopmail|disposable|discard-?mail|fake-?inbox|fake-?mail|burner-?mail|spam-?box|spam-?gourmet|wegwerf|jetable|emailtemporari[ao]|emailtemporanea|minute-?inbox)/i

/** Domínio do e-mail ("ana@sub.Exemplo.com" vira "sub.exemplo.com"). */
export const dominioDe = email => String(email ?? '').trim().toLowerCase().split('@').pop().replace(/\.+$/, '')

const cacheMx = new Map()
/** Consulta grátis ao DNS: para onde o domínio entrega os e-mails. Se for servidor de caixa temporária, o e-mail também é.
 * Sem resposta em [espera] ms, ou sem MX, deixa passar: aqui só se recusa com certeza. */
export async function descartavelPeloMx(email, extras = new Set(), resolver, espera = 3000) {
  const d = dominioDe(email); if (!d || !d.includes('.') || COMUNS.has(d) || !resolver) return false
  if (cacheMx.has(d)) return cacheMx.get(d)
  let mx
  try { let pare; mx = await Promise.race([resolver(d), new Promise((_, n) => { pare = setTimeout(() => n(new Error('tempo')), espera) })]).finally(() => clearTimeout(pare)) } catch { return false }
  const r = (mx ?? []).some(m => { const h = String(m?.exchange ?? m ?? '').toLowerCase().replace(/\.+$/, ''); return !!h && (descartavel('x@' + h, extras) || MX_PADRAO.test(h)) })
  cacheMx.set(d, r); if (cacheMx.size > 5000) cacheMx.delete(cacheMx.keys().next().value)
  return r
}

/** true se o e-mail é de caixa temporária: pela lista, pelos domínios extras do master ou pelo nome. Confere também os domínios-pai. */
export function descartavel(email, extras = new Set()) {
  const d = dominioDe(email); if (!d || !d.includes('.')) return false
  const partes = d.split('.')
  for (let i = 0; i < partes.length - 1; i++) { const pai = partes.slice(i).join('.'); if (LISTA.has(pai) || extras.has(pai)) return true }
  return PADRAO.test(d)
}
