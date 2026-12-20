// Regras de plano do Chuá, sem banco: fáceis de testar.
export const DIA = 86_400_000
export const CARENCIA_DIAS = 3

export const PLANOS = {
  pro_mensal: { tipo: 'PRO', nome: 'Pro Mensal' },
  pro_anual: { tipo: 'PRO', nome: 'Pro Anual' },
  time_mensal: { tipo: 'TEAM', nome: 'Time Mensal' },
  time_anual: { tipo: 'TEAM', nome: 'Time Anual' },
}

/**
 * A assinatura que vale agora, contando 3 dias de carência depois do vencimento.
 * Devolve null se nenhuma vale (conta grátis). Histórico nunca é apagado.
 */
export function vigente(assinaturas, agora = Date.now()) {
  const validas = assinaturas
    .filter(a => PLANOS[a.plano] && agora <= Number(a.vence_em) + CARENCIA_DIAS * DIA)
    .sort((a, b) => (PLANOS[b.plano].tipo === 'TEAM') - (PLANOS[a.plano].tipo === 'TEAM') || Number(b.vence_em) - Number(a.vence_em))
  return validas[0] ?? null
}

/** Como o app recebe o plano. */
export function resumo(a, agora = Date.now(), origem = 'propria') {
  if (!a) return { tipo: 'FREE', nome: 'Grátis', vagas: 1, vence_em: 0, carencia_ate: 0, atrasado: false, origem: 'gratis' }
  const vence = Number(a.vence_em)
  return {
    tipo: PLANOS[a.plano].tipo, nome: PLANOS[a.plano].nome, vagas: PLANOS[a.plano].tipo === 'TEAM' ? a.vagas : 1,
    vence_em: vence, carencia_ate: vence + CARENCIA_DIAS * DIA, atrasado: agora > vence, origem,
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

/** Preços em centavos, iguais aos da página. Time: base + valor por jogador. */
export const PRECOS = { pro_mensal: 2980, pro_anual: 27980 }
export const PRECO_TIME = { time_mensal: [1990, 590], time_anual: [17980, 3990] }

/** Planos à venda, com o link do checkout de cada um (um por número de jogadores nos de time). Só aceita https. */
export function vitrine(links = {}) {
  const ok = u => typeof u === 'string' && /^https:\/\/[^\s"'<>]+$/.test(u) ? u : null
  return Object.entries(PLANOS).map(([id, p]) => {
    const base = { id, nome: p.nome, tipo: p.tipo, periodo: id.endsWith('anual') ? 'ano' : 'mês' }
    if (p.tipo !== 'TEAM') return { ...base, preco_centavos: PRECOS[id], link: ok(links[id]) }
    const por = Object.entries(links[id] && typeof links[id] === 'object' ? links[id] : {}).filter(([n, u]) => /^[1-9]\d{0,2}$/.test(n) && ok(u))
    return { ...base, preco_centavos: PRECO_TIME[id][0], por_jogador_centavos: PRECO_TIME[id][1], links: Object.fromEntries(por) }
  })
}
/** Quantos jogadores esse valor paga. null se não bate com nenhum número (cupom, por exemplo). */
export function vagasPeloValor(plano, centavos) {
  const p = PRECO_TIME[plano]; if (!p || centavos == null) return null
  const n = (centavos - p[0]) / p[1]
  return Number.isInteger(n) && n >= 1 && n <= 500 ? n : null
}

/** Como está o pagamento de uma conta, para o master filtrar. [assinaturas] são só as da própria conta. */
export const SITUACOES = { em_dia: 'Em dia', atrasado: 'Atrasado', cancelado: 'Cancelado, ainda vale', cortesia: 'Cortesia', vencido: 'Venceu', nunca: 'Nunca pagou' }
export function situacaoDe(assinaturas, agora = Date.now()) {
  const a = vigente(assinaturas, agora)
  if (!a) return assinaturas.some(x => !x.codigo.startsWith('manual:')) ? 'vencido' : 'nunca'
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
