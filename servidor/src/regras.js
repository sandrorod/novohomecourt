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

/** Data de vencimento a partir da periodicidade da Kiwify, quando não vem next_payment. */
export function proximoVencimento(desde, frequencia) {
  const dias = { weekly: 7, monthly: 31, bimonthly: 62, quarterly: 93, 'semi-annually': 184, annually: 366 }[frequencia] ?? 31
  return desde + dias * DIA
}
