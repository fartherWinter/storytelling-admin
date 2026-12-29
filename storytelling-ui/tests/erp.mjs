import assert from 'node:assert/strict'

export async function checkErp(page, runId) {
  const code = `UIERP-${String(runId).replace(/[^a-zA-Z0-9-]/g, '').slice(0, 54)}`
  const button = (name, scope = page) => scope.getByRole('button', { name, exact: true })
  const dialog = page.getByRole('dialog')
  const row = () => page.locator('.el-table__body tr').filter({ hasText: code }).first()
  const field = name => dialog.locator(`input[data-testid="${name}"], [data-testid="${name}"] input`).first()
  const option = name => page.locator('.el-select-dropdown__item:visible').filter({ hasText: name }).first().click()
  async function confirm(label = '确定') {
    await button(label, dialog).click()
    await dialog.waitFor({ state: 'hidden' })
  }
  async function dismiss() {
    await page.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
  }

  await page.goto('/#/erp/customer')
  await page.getByTestId('customer-totals').waitFor()
  await button('新增客户').click()
  await dialog.getByPlaceholder('请输入客户编码').fill(code)
  await dialog.getByPlaceholder('请输入客户名称').fill(`客户 ${code}`)
  await dialog.locator('.el-select').click()
  await option('企业客户')
  await dialog.getByPlaceholder('请输入联系人').fill('验收人员')
  await dialog.getByPlaceholder('请输入联系电话').fill('13900000000')
  await dialog.getByPlaceholder('请输入邮箱').fill('acceptance@example.invalid')
  await confirm()
  await button('跟进', row()).click()
  await dialog.getByPlaceholder('记录本次沟通内容').fill(`沟通记录 ${code}`)
  await button('添加跟进', dialog).click()
  await dialog.locator('.el-timeline').getByText(`沟通记录 ${code}`).waitFor()
  await dismiss()
  await page.reload()
  await button('跟进', row()).click()
  await dialog.locator('.el-timeline').getByText(`沟通记录 ${code}`).waitFor()
  await dismiss()

  for (const [domain, title] of [['supplier', '供应商'], ['product', '商品']]) {
    await page.goto(`/#/erp/${domain}`)
    await button(`新增${title}`).click()
    await field(`${domain}Code`).fill(code)
    await field(`${domain}Name`).fill(`${title} ${code}`)
    if (domain === 'product') {
      await dialog.getByTestId('categoryId').click()
      await option('成品')
      await field('purchasePrice').fill('12.25')
      await field('salePrice').fill('18.50')
      await field('minStock').fill('48')
      await field('maxStock').fill('200')
    }
    await confirm()
    await button('编辑', row()).click()
    await field(`${domain}Name`).fill(`更新${title} ${code}`)
    await confirm()
    await row().getByText(`更新${title} ${code}`, { exact: true }).waitFor()
    await button('停用', row()).click()
    await button('启用', row()).click()
    await button('停用', row()).waitFor()
    await page.reload()
    await button('查看', row()).click()
    await dialog.getByText(`更新${title} ${code}`, { exact: true }).waitFor()
    if (domain === 'product') {
      await dialog.getByText('成品', { exact: true }).waitFor()
      await dialog.getByText('18.50', { exact: true }).waitFor()
    }
    await dismiss()
  }

  await page.goto('/#/erp/inventory')
  const table = page.getByTestId('stock-table')
  const at = warehouse => table.locator('.el-table__body tr').filter({ hasText: code }).filter({ hasText: `${warehouse} 仓` }).first()
  const balance = (warehouse, amount) => at(warehouse).getByTestId('balance').filter({ hasText: new RegExp(`^${amount}$`) }).waitFor()
  async function post(action, number, quantity) {
    await field('business-no').fill(`${code}-${number}`)
    await field('stock-quantity').fill(String(quantity))
    await confirm(`确认${action}`)
  }
  for (const [action, number, quantity, result] of [['入库', 'in', 100, 100], ['出库', 'out', 20, 80]]) {
    await button(action).click()
    await dialog.getByTestId('stock-product').click()
    await field('stock-product').fill(code)
    await option(code)
    await post(action, number, quantity)
    await balance('A', result)
  }
  await button('调拨', at('A')).click()
  await dialog.getByTestId('target-warehouse').click()
  await option('B 仓')
  await post('调拨', 'transfer', 30)
  await balance('A', 50)
  await balance('B', 30)
  await button('盘点', at('A')).click()
  await post('盘点', 'count', 48)
  await balance('A', 48)
  await at('A').getByText('库存不足').waitFor()
  await button('调整', at('A')).click()
  await post('调整', 'adjust', 55)
  await page.reload()
  await balance('A', 55)
  await balance('B', 30)
  await at('A').getByText('正常').waitFor()
  await button('流水', at('A')).click()
  await dialog.getByText(`${code}-adjust`, { exact: true }).waitFor()
  assert.equal(await dialog.locator('.el-table__body tr').count(), 5, 'one A-warehouse journal row per action')
  await dismiss()
}
