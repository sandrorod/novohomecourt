// Regras de plano do LABS Mais Basquete, sem banco: fáceis de testar.
export const DIA = 86_400_000
export const CARENCIA_DIAS = 3
/** O dia no calendário de Brasília (sem horário de verão desde 2019), como um número que cresce de 1 em 1. */
const BRASILIA = 3 * 3_600_000
export const diaDe = t => Math.floor((Number(t) - BRASILIA) / DIA)
export const horaDe = t => Math.floor((((Number(t) - BRASILIA) % DIA) + DIA) % DIA / 3_600_000)
/** Último instante daquele dia. */
const fimDoDia = d => (d + 1) * DIA + BRASILIA - 1

export const PLANOS = {
  pro_mensal: { tipo: 'PRO', nome: 'Pro Mensal' },
  pro_anual: { tipo: 'PRO', nome: 'Pro Anual' },
  time_mensal: { tipo: 'TEAM', nome: 'Time Mensal' },
  time_anual: { tipo: 'TEAM', nome: 'Time Anual' },
  // Dados pelo master, nunca vendidos. Não apagam o plano que a pessoa já tinha: quando o VIP acaba, ele volta a valer.
  vip: { tipo: 'PRO', nome: 'VIP', vip: true },
  vip_time: { tipo: 'TEAM', nome: 'VIP Time', vip: true },
}
/** Fim do plano sem fim: nenhuma conta chega lá, e app antigo continua entendendo como data. */
export const VITALICIO = Date.UTC(2999, 11, 31)
/** Quando acaba um VIP de [n] dias, meses ou anos a partir de [desde]. Mês e ano seguem o calendário (31/01 + 1 mês = fim de fevereiro). */
export function fimDoVip(desde, n, unidade) {
  if (unidade === 'vitalicio') return VITALICIO
  const q = Number(n); if (!Number.isInteger(q) || q < 1) return null
  if (unidade === 'dia') return q > 3650 ? null : desde + q * DIA
  const meses = unidade === 'mes' ? q : unidade === 'ano' ? q * 12 : 0
  if (!meses || meses > 1200) return null
  const d = new Date(desde), dia = d.getUTCDate(); d.setUTCDate(1); d.setUTCMonth(d.getUTCMonth() + meses)
  d.setUTCDate(Math.min(dia, new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 1, 0)).getUTCDate()))
  return d.getTime()
}
/** Até quando o plano segura: no pago, 3 dias inteiros depois do dia do vencimento (no quarto, a conta fica grátis); o VIP acaba na hora certa. */
const segura = a => PLANOS[a.plano].vip ? Number(a.vence_em) : fimDoDia(diaDe(a.vence_em) + CARENCIA_DIAS)

/**
 * Qual aviso de vencimento mandar hoje: { a, dias } com dias -1 (vence amanhã), 0 (hoje) e 1, 2, 3 (vencido). null se nenhum.
 * Não avisa se outro plano igual ou maior continua valendo depois. VIP e assinatura cancelada só avisam antes e no dia: não há o que cobrar.
 */
export function avisoDeVencimento(assinaturas, agora = Date.now()) {
  for (const a of valendo(assinaturas, agora)) { const dias = avisoDe(a, assinaturas, agora); if (dias !== null) return { a, dias } }
  return null
}
function avisoDe(a, assinaturas, agora) {
  if (Number(a.vence_em) >= VITALICIO) return null
  const dias = diaDe(agora) - diaDe(a.vence_em); if (dias < -1 || dias > CARENCIA_DIAS) return null
  if (dias > 0 && (PLANOS[a.plano].vip || a.status === 'cancelada')) return null
  const cobre = o => o !== a && PLANOS[o.plano] && (PLANOS[o.plano].tipo === 'TEAM' || PLANOS[a.plano].tipo === 'PRO') && diaDe(o.vence_em) > Math.max(diaDe(a.vence_em), diaDe(agora))
  return assinaturas.some(cobre) ? null : dias
}

/**
 * A assinatura que vale agora, contando 3 dias de carência depois do vencimento. Com dois planos de time, vale o de mais vagas.
 * Devolve null se nenhuma vale (conta grátis). Histórico nunca é apagado.
 */
export const vigente = (assinaturas, agora = Date.now()) => valendo(assinaturas, agora)[0] ?? null
function valendo(assinaturas, agora) {
  return assinaturas
    .filter(a => PLANOS[a.plano] && agora <= segura(a))
    .sort((a, b) => (PLANOS[b.plano].tipo === 'TEAM') - (PLANOS[a.plano].tipo === 'TEAM') || (PLANOS[a.plano].tipo === 'TEAM' ? b.vagas - a.vagas : 0) || !!PLANOS[b.plano].vip - !!PLANOS[a.plano].vip || Number(b.vence_em) - Number(a.vence_em))
}

/** Como o app recebe o plano. */
export function resumo(a, agora = Date.now(), origem = 'propria') {
  if (!a) return { tipo: 'FREE', nome: 'Grátis', vagas: 1, vence_em: 0, carencia_ate: 0, atrasado: false, origem: 'gratis' }
  const vence = Number(a.vence_em)
  return {
    tipo: PLANOS[a.plano].tipo, nome: PLANOS[a.plano].nome, vagas: PLANOS[a.plano].tipo === 'TEAM' ? a.vagas : 1,
    vence_em: vence, carencia_ate: segura(a), atrasado: agora > vence, origem, vip: !!PLANOS[a.plano].vip, vitalicio: vence >= VITALICIO,
  }
}

/** Tem plano pago próprio valendo (não conta vaga no time). */
export const pagaSozinho = (assinaturas, agora = Date.now()) => vigente(assinaturas, agora) !== null

/**
 * Quais membros ficam ativos quando o time tem `vagas`.
 * Quem paga o próprio plano não ocupa vaga. Se sobrar gente ativa, os mais novos ficam inativos;
 * o admin pode trocar depois quem fica.
 * membros: [{ id, ativo, convite, criado_em, paga }]. Devolve ids que devem ser desativados.
 */
export function excedentes(membros, vagas) {
  const contam = membros.filter(m => m.ativo && m.convite === 'aceito' && !m.paga).sort((a, b) => Number(a.criado_em) - Number(b.criado_em) || a.id - b.id)
  return contam.slice(Math.max(0, vagas)).map(m => m.id)
}

/** Quantas vagas ainda cabem no time. */
export function vagasLivres(membros, vagas) {
  return Math.max(0, vagas - membros.filter(m => m.ativo && m.convite === 'aceito' && !m.paga).length)
}

/** Fim do período pago quando a Greenn não manda a data: um mês ou um ano (com um dia de folga). */
export const proximoVencimento = (desde, plano) => desde + (plano.endsWith('anual') ? 366 : 31) * DIA

/** Preços em centavos, iguais aos da página. Time: o plano mais um pacote de jogadores (não se vende jogador avulso). */
export const PRECOS = { pro_mensal: 1990, pro_anual: 19900 }
export const PRECO_TIME = {
  time_mensal: { base: 3990, pacotes: { 5: 6450, 10: 12500, 20: 23800, 30: 33000, 40: 42000, 50: 49500 } },
  time_anual: { base: 39900, pacotes: { 5: 64500, 10: 125000, 20: 238000, 30: 330000, 40: 420000, 50: 495000 } }, // paga 10 meses, usa 12
}
/** Até a 0.29 o time pagava base + valor por jogador. Quem assinou assim renova no mesmo preço e fica com as mesmas vagas. */
const PRECO_ANTIGO = { time_mensal: [1990, 590], time_anual: [17980, 3990] }

/** Planos à venda, com o link do checkout de cada um (um por pacote de jogadores nos de time). Só aceita https. */
/** [parcelas]: em quantas vezes o checkout parcela o plano, lido na Greenn. Sem isso, o plano sai sem parcela. */
export function vitrine(links = {}, parcelas = {}) {
  const ok = u => typeof u === 'string' && /^https:\/\/[^\s"'<>]+$/.test(u) ? u : null
  return Object.entries(PLANOS).filter(([, p]) => !p.vip).map(([id, p]) => {
    const base = { id, nome: p.nome, tipo: p.tipo, periodo: id.endsWith('anual') ? 'ano' : 'mês' }
    if (p.tipo !== 'TEAM') return { ...base, preco_centavos: PRECOS[id], link: ok(links[id]), ...(parcelas[id] > 1 ? { parcelas: parcelas[id], parcela_centavos: comTarifa(PRECOS[id], parcelas[id]) / parcelas[id] } : {}) }
    const por = Object.entries(links[id] && typeof links[id] === 'object' ? links[id] : {}).filter(([n, u]) => Object.hasOwn(PRECO_TIME[id].pacotes, n) && ok(u))
    const { base: plano, pacotes } = PRECO_TIME[id]
    // por_jogador_centavos: só para apps até a 0.29, que somam por jogador; vai o maior valor, para nunca mostrar menos que o cobrado.
    return { ...base, preco_centavos: plano, pacotes, por_jogador_centavos: pacotes[5] / 5, links: Object.fromEntries(por) }
  })
}
/** Tarifa da Greenn no cartão parcelado, por mês. Quem paga é o cliente, e o valor do aviso pode vir com ela. */
const TARIFA = 0.0339
const comTarifa = (v, n) => n * Math.round(v * TARIFA / (1 - (1 + TARIFA) ** -n))
/** Quantos jogadores esse valor paga. null se não bate com nenhum número (cupom, por exemplo). */
export function vagasPeloValor(plano, centavos, parcelas = 1) {
  const p = PRECO_TIME[plano]; if (!p || centavos == null) return null
  const pacote = Object.entries(p.pacotes).find(([, v]) => p.base + v === centavos)
  if (pacote) return Number(pacote[0])
  if (parcelas > 1 && parcelas <= 12) { const x = Object.entries(p.pacotes).find(([, v]) => Math.abs(comTarifa(p.base + v, parcelas) - centavos) <= (p.base + v) * 0.005); if (x) return Number(x[0]) }
  const [base, cada] = PRECO_ANTIGO[plano], n = (centavos - base) / cada
  return Number.isInteger(n) && n >= 1 && n <= 500 ? n : null
}

/** Como está o pagamento de uma conta, para o master filtrar. [assinaturas] são só as da própria conta. */
export const SITUACOES = { em_dia: 'Em dia', atrasado: 'Atrasado', cancelado: 'Cancelado, ainda vale', cortesia: 'Cortesia', vip: 'VIP', vencido: 'Venceu', nunca: 'Nunca pagou' }
export function situacaoDe(assinaturas, agora = Date.now()) {
  const a = vigente(assinaturas, agora)
  if (!a) return assinaturas.some(x => !/^(manual|vip):/.test(x.codigo)) ? 'vencido' : 'nunca'
  if (PLANOS[a.plano].vip) return 'vip'
  return a.codigo.startsWith('manual:') ? 'cortesia' : a.status === 'cancelada' ? 'cancelado' : a.status === 'atrasada' || agora > Number(a.vence_em) ? 'atrasado' : 'em_dia'
}

/** Como um pagamento foi feito. */
export const FORMAS = ['Pix', 'Cartão de crédito', 'Cartão de débito', 'Boleto', 'Transferência', 'Dinheiro', 'Outro']
/** O nome que a Greenn usa (se mandar) na nossa lista; desconhecido fica sem forma. */
export function formaDe(v) {
  const t = String(v ?? '').toLowerCase()
  return /pix/.test(t) ? 'Pix' : /debit|débito/.test(t) ? 'Cartão de débito' : /credit|card|cartao|cartão/.test(t) ? 'Cartão de crédito' : /boleto|billet/.test(t) ? 'Boleto' : null
}

/**
 * Frequência de um treino do técnico: até [vezes] a cada [dias] dias. 0 e 0 = sem limite.
 * Quem segura o treino é o app (funciona sem internet); aqui só entra o que faz sentido.
 */
export function frequencia(vezes, dias) {
  const v = parseInt(vezes) || 0, d = parseInt(dias) || 0
  if (v <= 0 || d <= 0) return { vezes: 0, dias: 0 }
  const dd = Math.min(60, d)
  return { vezes: Math.min(v, dd), dias: dd }
}

/** Anexos que uma mensagem do master pode levar: tipo do arquivo → como o app mostra. */
const MB = 1024 * 1024
/**
 * Tudo o que entra tem teto. O painel já encolhe as fotos antes de mandar; aqui é a trava que vale.
 * 1.600 pixels enchem a tela de qualquer celular, e 10 MB dão uns 40 segundos de vídeo em HD.
 */
export const LIMITES = {
  anexo: { imagem: 1.5 * MB, video: 10 * MB, arquivo: 3 * MB }, anexos: 3, lado: 1600, ladoVideo: 1920, espaco: 500 * MB,
  foto: 150 * 1024, ladoFoto: 512,
  titulo: 80, texto: 2000, exercicios: 30, planos: 60, atletas: 600, treinos: 20_000, arremessos: 1000,
  espacoTreinos: 300 * MB, pagina: 500, paginaBytes: 3 * MB, // histórico: teto por conta e tamanho de cada parte
}
export const ANEXOS = { 'image/jpeg': 'imagem', 'image/png': 'imagem', 'image/webp': 'imagem', 'image/gif': 'imagem', 'video/mp4': 'video', 'video/webm': 'video', 'application/pdf': 'arquivo' }
/** Confere os primeiros bytes: o conteúdo precisa ser mesmo do tipo dito. */
export function anexoConfere(tipo, b) {
  const txt = (i, n) => b.subarray(i, i + n).toString('latin1')
  switch (tipo) {
    case 'image/jpeg': return b[0] === 0xff && b[1] === 0xd8
    case 'image/png': return txt(1, 3) === 'PNG'
    case 'image/webp': return txt(0, 4) === 'RIFF' && txt(8, 4) === 'WEBP'
    case 'image/gif': return txt(0, 4) === 'GIF8'
    case 'video/mp4': return txt(4, 4) === 'ftyp'
    case 'video/webm': return b.length > 3 && b.readUInt32BE(0) === 0x1a45dfa3
    case 'application/pdf': return txt(0, 4) === '%PDF'
    default: return false
  }
}
