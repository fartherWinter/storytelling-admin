import assert from 'node:assert/strict'

// Browser.ps1 provisions an isolated product and supplier, and removes this
// run's trade, account, inventory and report rows even when a step fails.
export async function run(_admin, runId, login, capture) {
  const code = `TRUI-${String(runId).replace(/[^a-zA-Z0-9-]/g,'').slice(0,44)}`
  const button = (scope, name) => scope.getByRole('button',{name,exact:true})
  const dialog = page => page.locator('.el-dialog:visible').last()
  const drawer = page => page.locator('.trade-detail:visible')
  const waitForOrder = async (page, state) => {
    await drawer(page).locator('.status-chip').filter({hasText:state}).waitFor()
  }
  async function select(page,testId,value) {
    await dialog(page).getByTestId(testId).click()
    await page.locator('.el-select-dropdown__item:visible').filter({hasText:value}).first().click()
  }
  const keeper = await login('keeper')
  await keeper.goto('/#/trade/purchases')
  await keeper.getByTestId('purchase-orders').waitFor()
  await button(keeper,'发起采购需求').click()
  await select(keeper,'trade-product',code)
  await select(keeper,'trade-warehouse','A 仓')
  await dialog(keeper).getByRole('spinbutton').fill('5')
  await dialog(keeper).getByPlaceholder('说明补货原因和希望到货的时间').fill(`补货 ${code}`)
  await button(dialog(keeper),'提交需求').click()
  await keeper.locator('tbody tr').filter({hasText:`补货 ${code}`}).first().waitFor()
  assert.equal(await button(keeper,'转采购单').count(),0)

  const operator = await login('operator')
  await operator.goto('/#/trade/purchases?state=REQUEST')
  const request = operator.locator('tbody tr').filter({hasText:`补货 ${code}`}).first()
  await button(request,'转采购单').click()
  await select(operator,'trade-partner',code)
  await capture(operator,'trade-draft')
  await button(dialog(operator),'保存草稿').click()
  await waitForOrder(operator,'草稿')
  await button(drawer(operator),'提交审核').click()
  await waitForOrder(operator,'待审核')
  assert.equal(await button(drawer(operator),'审核通过').count(),0)
  const number = (await drawer(operator).locator('.el-drawer__header').innerText()).match(/CG[0-9A-F]{16}/)?.[0]
  assert.ok(number,'Missing submitted order number')

  const approver = await login('approver')
  const original = approver.viewportSize()
  try {
    await approver.setViewportSize({width:390,height:844})
    await approver.goto('/#/dashboard/index')
    const desk = approver.getByTestId('workbench')
    await desk.getByRole('button',{name:/采购待审/}).click()
    const search = desk.getByPlaceholder('搜索单号、往来单位或商品')
    const results = approver.waitForResponse(response => {
      const url = new URL(response.url())
      return url.pathname.endsWith('/erp/trade/PURCHASE/orders') &&
        url.searchParams.get('state') === 'REVIEW' && url.searchParams.get('keyword') === number
    })
    await search.fill(number)
    await search.press('Enter')
    assert.ok((await results).ok(),'Purchase review search failed')
    await desk.locator('button.task-grid').filter({hasText:number}).click()
    const task = desk.getByTestId('task-detail')
    await task.getByText(number,{exact:true}).waitFor()
    await button(task,'审核单据').click()
    await drawer(approver).locator('.el-drawer__header').filter({hasText:number}).waitFor()
    await drawer(approver).locator('.trade-mobile-lines').getByText('¥51.25',{exact:true}).waitFor()
    await capture(approver,'trade-mobile-lines')
    await button(drawer(approver),'审核通过').click()
    const confirmation = dialog(approver)
    await button(confirmation,'确认审核通过').waitFor()
    await capture(approver,'trade-mobile-review')
    assert.ok(await confirmation.evaluate(el => {
      const box = el.getBoundingClientRect()
      return document.documentElement.scrollWidth <= window.innerWidth + 1 &&
        box.left >= -1 && box.right <= window.innerWidth + 1 && el.scrollWidth <= el.clientWidth + 1
    }),'Mobile purchase review dialog overflows the viewport')
    await button(confirmation,'确认审核通过').click()
    await waitForOrder(approver,'待履约')
  } finally {
    await approver.setViewportSize(original)
  }

  await keeper.goto(`/#/trade/purchases?state=OPEN&keyword=${number}`)
  await button(keeper,number).click()
  await button(drawer(keeper),'收货入库').click()
  await dialog(keeper).getByRole('spinbutton').fill('3')
  await button(dialog(keeper),'确认收货入库').click()
  await waitForOrder(keeper,'部分履约')
  await drawer(keeper).getByRole('tab',{name:/收发与退货/}).click()
  await button(drawer(keeper),'退货').waitFor()
  await capture(keeper,'trade-receipt')

  const finance = await login('finance')
  await finance.goto(`/#/trade/settlements?state=PAYABLE&keyword=${number}`)
  await button(finance,code).click()
  await button(drawer(finance),'登记付款').click()
  await dialog(finance).getByRole('spinbutton').fill('20')
  await dialog(finance).getByPlaceholder('填写实际收付的凭证号或备注').fill(`付款 ${code}`)
  await button(dialog(finance),'确认核销').click()
  await drawer(finance).getByText('¥10.75',{exact:true}).waitFor()
  await capture(finance,'trade-reconciliation')
  await finance.reload()
  await finance.getByText('应付 ¥10.75',{exact:true}).first().waitFor()
  for (const size of [{width:1440,height:900},{width:1366,height:768},{width:390,height:844}]){
    await finance.setViewportSize(size)
    const filter=finance.getByPlaceholder('单号、往来单位或商品')
    await filter.fill(code)
    await filter.press('Enter')
    await button(finance,code).first().click()
    await button(drawer(finance),number).click()
    await drawer(finance).locator('.el-drawer__header').filter({hasText:number}).waitFor()
    const back=button(drawer(finance),'返回往来对账')
    await back.focus()
    await finance.keyboard.press('Enter')
    await button(drawer(finance),number).waitFor()
    const trace=drawer(finance).locator('.trace')
    await trace.getByText(/流水净履约 30\.75 .*净核销 20\.00/).waitFor()
    await trace.locator('.el-loading-mask').waitFor({state:'detached'})
    const receipt=trace.locator('summary').filter({hasText:/履约 · 30\.75/})
    await receipt.click()
    await trace.getByText(/库存 3 件/).waitFor()
    await trace.getByText(/来源 I:\d+/).waitFor()
    if(size.width===390){
      await receipt.click()
      const payment=drawer(finance).locator('tr:visible,article:visible').filter({hasText:'支付货款'})
      const amount=payment.getByText('¥20.00',{exact:true})
      assert.ok(await amount.evaluate(el=>el.getBoundingClientRect().right<=innerWidth),'Mobile payment amount is clipped')
      await payment.scrollIntoViewIfNeeded()
    }
    await capture(finance,'account-return')
    await finance.keyboard.press('Escape')
    await drawer(finance).waitFor({state:'hidden'})
    assert.equal(await filter.inputValue(),code)
    assert.equal(await button(finance,'应付').getAttribute('aria-pressed'),'true')
  }
  await finance.setViewportSize({width:1440,height:900})
}

export { run as checkTrade }
