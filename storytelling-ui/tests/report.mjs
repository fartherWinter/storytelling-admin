import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

export async function checkReport(page, runId) {
  await page.goto('/#/report/center')
  const report = page.locator('.report-workspace')
  const button = name => report.getByRole('button', { name, exact: true })
  const dialog = page.getByRole('dialog')
  const template = `客户模板 ${runId}`
  const name = `客户报表 ${runId}`
  await button('近 30 天仓库动向').click()
  await dialog.locator('tbody tr').first().waitFor()
  await page.keyboard.press('Escape')
  await dialog.waitFor({state:'hidden'})
  await button('新建模板').click()
  await dialog.getByLabel('模板名称').fill(template)
  await dialog.getByRole('button', { name: '保存模板' }).click()
  await page.getByText('模板已保存', { exact: true }).waitFor()
  await report.getByPlaceholder('请输入报表名称').fill(name)
  await button('生成报表').click()
  const row = report.locator('tbody tr').filter({ hasText: name })
  await row.getByText(template, { exact: true }).waitFor()
  const downloaded = page.waitForEvent('download')
  await row.getByRole('button', { name: '下载' }).click()
  const file = await downloaded
  assert.equal(file.suggestedFilename(), `${name}.xlsx`)
  const content = await readFile(await file.path())
  assert.equal(content.subarray(0, 4).toString('hex'), '504b0304', '报表必须是 Excel 文件')
  await row.getByTestId('download-count').filter({ hasText: /^1$/ }).waitFor()
  await button('删除模板').click()
  const confirmation = page.getByRole('dialog').filter({ hasText: template })
  await confirmation.getByRole('button', { name: '确认删除' }).click()
  await page.getByText('模板已删除', { exact: true }).waitFor()
}
