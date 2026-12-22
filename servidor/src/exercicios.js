// Os exercícios do app: código, nome e tipo. O teste confere com Drills.kt e Warm.kt.
export const EXERCICIOS = {
  'Aquecimento': {
    aq_completo: 'Aquecimento completo',
    aq_pescoco: 'Mobilidade de pescoço',
    aq_ombros: 'Rotação dos ombros',
    aq_bracos: 'Círculos com os braços',
    aq_cotovelos: 'Rotação dos cotovelos',
    aq_punhos: 'Rotação dos punhos',
    aq_quadril: 'Rotação do quadril',
    aq_agachamento: 'Agachamento livre',
    aq_joelhos: 'Mobilidade dos joelhos',
    aq_tornozelos: 'Rotação dos tornozelos',
    aq_panturrilha: 'Elevação de panturrilha',
    aq_corrida: 'Corrida leve',
    aq_lateral: 'Deslocamento lateral',
    aq_joelhos_altos: 'Elevação dos joelhos',
    aq_defensiva: 'Posição defensiva com passos curtos',
    aq_drible: 'Drible parado e em movimento',
  },
  'Arremesso': {
    livre: 'Arremesso livre',
    tres_pontos: 'Desafio de 3 pontos',
    minuto: 'Um minuto',
    lance_livre: 'Lances livres',
    volta: 'Volta ao arco',
    meia: 'Meia distância',
    vinte: 'Vinte cestas',
    sem_errar: 'Sem errar',
  },
  'Desafios': {
    duelo: 'Duelo',
    onfire: 'OnFire',
    reflexo_duelo: 'Duelo de reação',
  },
  'Treino intenso': {
    circuito: 'Circuito completo',
    circuito_leve: 'Circuito iniciante',
    burpee: 'Burpee',
    abdominal: 'Abdominal',
    bicicleta: 'Bicicleta no chão',
    canivete: 'Canivete',
    escalador: 'Escalador',
    prancha: 'Prancha',
    flexao: 'Flexão',
    circuito_abdominal: 'Circuito abdominal',
    agacha_salta: 'Agacha e salta',
    vai_volta: 'Vai e volta',
    patinador: 'Patinador',
    polichinelo: 'Polichinelo',
    joelhos: 'Joelhos altos',
    pes_rapidos: 'Pés rápidos',
    rebote: 'Rebote',
    cantos: 'Quatro cantos',
  },
  'Agilidade e reação': {
    sombra: 'Sombra defensiva',
    quatro_direcoes: 'Quatro direções',
    laser: 'Laser',
    reflexo: 'Reação',
    lateral: 'Deslize defensivo',
    partida: 'Arranque lateral',
    barreiras: 'Barreiras',
    salto: 'Salto vertical',
  },
  'Drible': {
    arranque_drible: 'Arranque com drible',
    drible_niveis: 'Drible em níveis',
    chuva_drible: 'Chuva com drible',
    drible_alvo: 'Alvo único',
    alvo_duplo: 'Alvo duplo',
    controle: 'Controle de bola',
    crossover: 'Crossover turbo',
    hesitacao: 'Hesitação',
    misto: 'Tudo misturado',
    drible_basico: 'Drible básico',
    ritmo: 'Ritmo máximo',
  },
  'Objetos em movimento': {
    chuva: 'Chuva de bolas',
    sobrevivencia: 'Sobrevivência',
    corte: 'Corte no ar',
    mao_certa: 'Mão certa',
    desvio: 'Desvie',
    bola_maluca: 'Bola maluca',
  },
  'Mente rápida': {
    conta_queda: 'Conta em queda',
    conta: 'Conta rápida',
    par_impar: 'Par ou ímpar',
    conte_toque: 'Conte e toque',
    sequencia: 'Sequência',
    cor_certa: 'Cor certa',
    memoria: 'Memória',
    mente_total: 'Mente total',
    soletrar: 'Soletrar',
  },
}
const ACHA = Object.fromEntries(Object.entries(EXERCICIOS).flatMap(([tipo, l]) => Object.entries(l).map(([id, nome]) => [id, { nome, tipo }])))
export const exercicio = id => Object.hasOwn(ACHA, id) ? ACHA[id] : null

const lista = l => l.length < 2 ? l.join('') : `${l.slice(0, -1).join(', ')} e ${l.at(-1)}`
/** O que o jogador lê quando o técnico cria ou muda um treino. */
export function resumoDoTreino({ titulo, exercicios, vezes, dias, tempos = {} }, time) {
  const achados = exercicios.map(id => { const e = exercicio(id), s = tempos[id]; return e && { ...e, tempo: s ? `, ${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}` : '' } }).filter(Boolean), tipos = lista([...new Set(achados.map(e => e.tipo.toLowerCase()))])
  const ritmo = vezes > 0 ? `${vezes} ${vezes === 1 ? 'vez' : 'vezes'} a cada ${dias} ${dias === 1 ? 'dia' : 'dias'}` : 'quantas vezes quiser'
  return `Treino: ${titulo}\nTime: ${time}\nTipo: ${tipos || 'variado'}\nFrequência: ${ritmo}\n\nExercícios\n${achados.map((e, i) => `${i + 1}. ${e.nome}${e.tempo}`).join('\n')}\n\nEle está na aba Treinar.`
}
