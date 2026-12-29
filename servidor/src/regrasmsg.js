import { DIA, diaDe, horaDe } from './regras.js'

/**
 * Mensagens automáticas: o master escreve a mensagem e a regra; quando o dia chega, ela vai sozinha para cada conta que se encaixa.
 * Os dias são do calendário de Brasília: "7 dias sem treinar" vale desde o começo do sétimo dia, e a mensagem sai no horário da regra.
 */
export const GATILHOS = {
  conta_nova: { min: 0 }, // N dias depois de criar a conta; 0 = na hora
  nao_voltou: { min: 1 }, // criou a conta, só usou naquele dia e está há N dias sem voltar
  sem_abrir: { min: 1 }, // N dias sem abrir o app
  sem_treino: { min: 1 }, // N dias sem treinar; quem nunca treinou conta desde a criação
}
export const ULTIMA_HORA = 21, PRIMEIRA_VISITA = 3 * 3600_000, ATRASO_MAXIMO = 3

/** Desde quando a pessoa está na situação da regra, ou null se não está. c: { criada, vista, treino } em ms. */
export function desdeQuando(gatilho, c) {
  const vista = Math.max(c.vista ?? 0, c.criada)
  if (gatilho === 'conta_nova') return c.criada
  if (gatilho === 'nao_voltou') return diaDe(vista) === diaDe(c.criada) || vista - c.criada < PRIMEIRA_VISITA ? c.criada : null // a primeira visita pode passar da meia-noite
  if (gatilho === 'sem_abrir') return vista
  if (gatilho === 'sem_treino') return Math.max(c.treino ?? 0, c.criada)
  return null
}
/** A regra vale hoje para esta conta? Não olha o horário nem o que já foi enviado. */
export function encaixa(r, c, t) {
  if (r.tipo && r.tipo !== c.tipo) return false
  const desde = desdeQuando(r.gatilho, c); if (desde == null) return false
  const dias = diaDe(t) - diaDe(desde)
  // Conta nova é só a criada depois da regra, e a mensagem não chega fora de época: até 1 dia depois a de boas-vindas, até 3 dias de atraso as outras (regra pausada, outra na vez).
  if (r.gatilho === 'conta_nova') return desde >= r.valendo_desde && (r.dias === 0 ? t - desde < DIA : dias >= r.dias && dias <= r.dias + ATRASO_MAXIMO)
  if (dias < r.dias) return false
  return r.antigas || diaDe(desde) + r.dias >= diaDe(r.valendo_desde)
}
/** Já recebeu nesta vez? Quem voltou e sumiu de novo recebe outra vez; quem continua sumido, só se a regra repete. */
export function jaFoi(r, c, em, t) {
  if (em == null) return false
  if (r.gatilho === 'conta_nova') return true
  if (em < desdeQuando(r.gatilho, c)) return false
  return !(r.repetir > 0 && diaDe(t) - diaDe(em) >= r.repetir)
}
/**
 * O que enviar agora: [{ regra, conta, antes }]. regras: todas, também as pausadas. envios: [{ regra, conta, em, chegou }]; chegou = false é o que ficou marcado e não foi entregue.
 * Uma mensagem automática por pessoa por dia (a de boas-vindas na hora não conta), mesmo que a regra que já enviou hoje tenha sido pausada ou apagada.
 * Com regras de 3 e de 7 dias do mesmo tipo, quem está há 10 dias recebe só a de 7. As de conta nova saem na ordem dos dias. Mensagem inédita passa na frente de repetição.
 */
export function aEnviar(regras, contas, envios, t) {
  const saida = [], hora = horaDe(t), hoje = diaDe(t), naHora = r => r.gatilho === 'conta_nova' && r.dias === 0
  const nova = r => r.gatilho === 'conta_nova', ordem = (a, b) => nova(b) - nova(a) || (nova(a) ? a.dias - b.dias : b.dias - a.dias) || a.id - b.id
  const ativas = regras.filter(r => r.ativa).sort(ordem), boasVindas = new Set(regras.filter(naHora).map(r => r.id))
  const marcas = new Map(), recebeuHoje = new Set()
  for (const e of envios) { marcas.set(`${e.regra}:${e.conta}`, e); if (e.chegou && diaDe(e.em) === hoje && !boasVindas.has(e.regra)) recebeuHoje.add(e.conta) }
  for (const c of contas) {
    const marca = r => marcas.get(`${r.id}:${c.id}`), em = r => { const e = marca(r); return e?.chegou ? e.em : null }
    const vai = r => saida.push({ regra: r, conta: c.id, antes: marca(r)?.em ?? null }), falta = r => encaixa(r, c, t) && !jaFoi(r, c, em(r), t)
    for (const r of ativas) if (naHora(r) && falta(r)) vai(r)
    if (recebeuHoje.has(c.id)) continue
    const cabem = ativas.filter(r => !naHora(r) && encaixa(r, c, t))
    const vez = cabem.filter(r => (nova(r) || !cabem.some(o => o.gatilho === r.gatilho && o.dias > r.dias)) && falta(r) && hora >= r.hora && hora <= ULTIMA_HORA)
    if (vez.length) vai(vez.find(r => em(r) == null) ?? vez[0])
  }
  return saida
}
