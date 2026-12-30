import assert from 'node:assert/strict'

export async function run(page,runId,login,capture) {
  const name=`补货验收 ${runId}`.slice(0,80)
  await page.goto('/#/erp/planning')
  const main=page.getByTestId('planning')
  const btn=label=>main.getByRole('button',{name:label,exact:true})
  const search=main.getByPlaceholder('搜索商品名称或编码')
  await search.fill('CHRONOS-01')
  await btn('查询').click()
  const row=main.getByTestId('planner-product').filter({hasText:'CHRONOS-01'})
  await row.getByRole('button',{name:'加入',exact:true}).click()
  await main.getByLabel('批次名称').fill(name)
  await main.getByLabel('第3天B 仓需求').fill('30')
  await main.getByLabel('第2天B 仓到货').fill('10')
  await main.getByPlaceholder('选填').fill('1.25')
  await btn('批量推演').click()
  const line=main.getByTestId('planner-line')
  await line.getByText('已推演',{exact:true}).waitFor()
  const result=main.locator('.planner-editor .ch-table').first()
  const before=await result.locator('tbody tr').allTextContents()
  assert.ok(before.length>0 && before.some(s=>s.includes('¥0.00')), 'Includes the zero-transfer baseline')
  const original=page.viewportSize()
  for(const size of [original,{width:1366,height:768},{width:390,height:844}]) {
    await page.setViewportSize(size)
    assert.ok(await main.evaluate(el=>el.scrollWidth<=el.clientWidth+1),`Planning overflow at ${size.width}`)
    await capture(page,'planning-comparison')
  }
  await page.setViewportSize(original)
  await page.reload()
  const batches=main.getByLabel('历史批次')
  const entry=batches.locator('option').filter({hasText:name}).first()
  await entry.waitFor({state:'attached'})
  await batches.selectOption(await entry.getAttribute('value'))
  await line.getByText('已推演',{exact:true}).waitFor()
  assert.deepEqual(await result.locator('tbody tr').allTextContents(),before,'Frozen pressures and cost survive reload')
  assert.equal(await btn('建草稿').count(),0,'A restored group requires recalculation')
  await btn('复盘').click()
  await page.getByRole('dialog').getByTestId('actual-day').first().waitFor()
  await page.keyboard.press('Escape')
  await page.getByRole('dialog').waitFor({state:'hidden'})
}

export const checkPlanning=run
