// Produtos e links de compra criados na Greenn. São públicos: aparecem nos botões do app e da página.
// GREENN_PLANOS e GREENN_LINKS, no Easypanel, valem no lugar destes quando preenchidos.
const p = (produto, oferta) => `https://payfast.greenn.com.br/${produto}/offer/${oferta}`

export const PLANOS_GREENN = { 217130: { plano: 'pro_mensal' }, 217131: { plano: 'pro_anual' }, 217132: { plano: 'time_mensal' }, 217133: { plano: 'time_anual' } }

export const LINKS_GREENN = {
  pro_mensal: p(217130, 'k6VC9m'),
  pro_anual: p(217131, '7lKKkr'),
  time_mensal: { 5: p(217132, 'wOZ7Sm'), 10: p(217132, '8VJijl'), 20: p(217132, '6L2LET'), 30: p(217132, 'PDBp4H'), 40: p(217132, 'xsRq2Z'), 50: p(217132, 'ic65Kq') },
  time_anual: { 5: p(217133, 'OCBDsZ'), 10: p(217133, 'mIpZmu'), 20: p(217133, 'tP3EBQ'), 30: p(217133, 'VZvQTX'), 40: p(217133, '1yk5Lg'), 50: p(217133, 'rsBDCH') },
}

const vazio = o => !o || !Object.keys(o).length
/** Sem GREENN_SEGREDO o servidor não recebe o aviso da compra: os links ficam escondidos, para ninguém pagar e ficar sem o plano. */
export const configurarGreenn = ({ segredo = '', planos, links } = {}) => ({
  greennPlanos: vazio(planos) ? PLANOS_GREENN : planos,
  greennLinks: vazio(links) ? (segredo.length >= 16 ? LINKS_GREENN : {}) : links,
})
