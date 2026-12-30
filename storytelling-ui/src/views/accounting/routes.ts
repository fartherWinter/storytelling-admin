const book=()=>import('./Books.vue')
const cash=()=>import('./Cash.vue')
const ledger=()=>import('./Ledger.vue')
function page(slug:string,title:string,permission:string,component:()=>Promise<unknown>) {
  return {path:`/accounting/${slug}`,title,permission:`erp:accounting:${permission}`,component}
}
export default [
  page('book','账套与期初','book',book),page('cost','存货成本与毛利','cost',book),
  page('cash','资金与核销','cash',cash),page('bank','银行对账','bank',cash),
  page('invoices','发票与税额','invoice',cash),page('vouchers','凭证管理','voucher',ledger),
  page('ledger','总账与明细','ledger',ledger),page('budgets','预算控制','budget',()=>import('./Budgets.vue')),
  page('assets','固定资产','asset',()=>import('./Assets.vue')),page('periods','期末结账','period',ledger),
  page('statements','财务报表','statements',ledger)
]
