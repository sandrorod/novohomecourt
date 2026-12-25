/**
 * Em quantas vezes o checkout da Greenn parcela um link. Lê a própria página de pagamento, para a LP nunca prometer o que o checkout não oferece.
 * Devolve 1 quando o link só aceita o valor inteiro. Dá erro se a página não abrir ou mudar de formato: quem chama fica com o último valor lido.
 */
export async function lerParcelas(link, centavos, buscar = fetch) {
  const u = new URL(link); if (u.protocol !== 'https:' || !/(^|\.)greenn\.com\.br$/.test(u.hostname)) throw new Error('link fora da Greenn')
  const r = await buscar(u.href, { signal: AbortSignal.timeout(10_000), redirect: 'error' }); if (!r.ok) throw new Error(`Greenn respondeu ${r.status}`)
  const dados = (await r.text()).match(/id="__NUXT_DATA__"[^>]*>([\s\S]*?)<\/script>/); if (!dados) throw new Error('página da Greenn sem os dados do produto')
  // Os campos guardam a posição do valor na lista, e não o valor.
  const l = JSON.parse(dados[1]), p = Array.isArray(l) && l.find(o => o && typeof o === 'object' && 'max_subscription_installments' in o && 'amount' in o); if (!p) throw new Error('produto não encontrado na página da Greenn')
  if (Math.round(Number(l[p.amount]) * 100) !== centavos) throw new Error('o preço da Greenn não é o da tabela')
  const n = l[p.max_subscription_installments]; return Number.isInteger(n) && n >= 2 && n <= 12 ? n : 1
}
