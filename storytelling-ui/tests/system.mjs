import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'

export async function checkRequestErrors(browser, baseURL) {
  const page = await browser.newPage({ baseURL })
  try {
    await page.goto('/#/login')
    await page.locator('.captcha-image').waitFor()
    // 登录失败会自动刷新验证码，分别覆盖业务错误和 HTTP 错误。
    await page.route('**/sys/login/login', route => route.fulfill({
      headers: { 'X-Request-Id': randomUUID() }, json: { code: 500, msg: '密码错误' }
    }))
    await page.route('**/sys/login/captchaImage', route => route.fulfill({
      status: 503, headers: { 'X-Request-Id': randomUUID() }, json: { message: '验证码服务暂不可用' }
    }))
    await page.getByPlaceholder('请输入用户名').fill('test')
    await page.getByPlaceholder('请输入密码').fill(randomUUID())
    await page.getByPlaceholder('请输入验证码').fill('1')
    await page.getByRole('button', { name: '登录', exact: true }).click()
    const errors = page.locator('.el-message--error .el-message__content')
    await errors.nth(1).waitFor()
    assert.deepEqual(await errors.allInnerTexts(), ['密码错误', '验证码服务暂不可用'])
    await errors.first().waitFor({state:'hidden'})
    await page.route('**/sys/login/captchaImage', route => route.abort())
    await page.getByRole('button',{name:'重新获取'}).click()
    await errors.first().waitFor()
    assert.equal(await errors.count(),1)
    assert.match(await errors.innerText(),/网络/)
  } finally {
    await page.close()
  }
}

export async function checkSystem(page, runId) {
  await checkRequestErrors(page.context().browser(), new URL(page.url()).origin)
  const suffix = String(runId).replace(/[^a-zA-Z0-9]/g, '').slice(-12)
  const role = `验收角色${suffix}`, account = `ui${suffix}`
  const dialog = page.getByRole('dialog')
  const button = (name, scope = page) => scope.getByRole('button', { name, exact: true })
  const row = text => page.locator('.el-table__body tr').filter({ hasText: text })
  const search = async (testId, text) => {
    const input = page.locator(`input[data-testid="${testId}"], [data-testid="${testId}"] input`).first()
    await input.fill(text)
    await input.press('Enter')
    await row(text).waitFor()
  }
  const remove = async target => {
    await button('删除', target).click()
    await button('确认删除').click()
    await target.waitFor({ state: 'detached' })
  }
  await page.goto('/#/system/roles')
  await button('新增角色').click()
  await dialog.getByLabel('角色名称').fill(role)
  await dialog.getByLabel('角色标识').fill(`role${suffix}`)
  const menu = dialog.getByTestId('role-menus')
  const grant = label => menu.locator('.el-tree-node__content').filter({ has: page.getByText(label, { exact: true }) })
  const checkGrants = async () => {
    for (const label of ['系统管理', '用户管理', '用户详情', '角色管理']) {
      await grant(label).locator('.el-checkbox.is-checked').waitFor()
    }
    for (const label of ['新增用户', '角色详情', '新增角色']) {
      await grant(label).locator('.el-checkbox:not(.is-checked)').waitFor()
    }
  }
  await menu.getByText('系统管理', { exact: true }).click()
  await menu.getByText('用户管理', { exact: true }).click()
  const query = grant('用户详情')
  await query.locator('.el-checkbox').click()
  await grant('用户管理').locator('.el-checkbox.is-checked').click()
  await query.locator('.el-checkbox:not(.is-checked)').waitFor()
  await query.locator('.el-checkbox').click()
  await grant('角色管理').locator('.el-checkbox').click()
  await button('保存角色', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  await search('role-search', role)
  await button('编辑', row(role)).click()
  await checkGrants()
  await dialog.getByLabel('角色名称').fill(`${role}已改`)
  await button('保存角色', dialog).click()
  await row(`${role}已改`).waitFor()
  await dialog.waitFor({ state: 'hidden' })
  await button('编辑', row(`${role}已改`)).click()
  await checkGrants()
  await button('取消', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  await page.goto('/#/system/users')
  await button('新增用户').click()
  await dialog.getByLabel('登录账号').fill(account)
  await dialog.getByLabel('姓名').fill('验收用户')
  await dialog.getByLabel('初始密码').fill(randomUUID())
  await dialog.getByTestId('user-dept').click()
  await page.locator('.el-select-dropdown:visible .el-tree-node__content').first().click()
  await dialog.getByTestId('user-roles').click()
  await page.getByRole('option', { name: `${role}已改`, exact: true }).click()
  await page.keyboard.press('Escape')
  await button('保存用户', dialog).click()
  await dialog.waitFor({ state: 'hidden' })
  await search('user-search', account)
  await button('编辑', row(account)).click()
  await dialog.getByText(`${role}已改`, { exact: true }).waitFor()
  await dialog.getByLabel('姓名').fill('修改后用户')
  await button('保存用户', dialog).click()
  await row(account).getByText('修改后用户').waitFor()
  await button('重置密码', row(account)).click()
  await page.locator('.el-message-box input').fill(randomUUID())
  await button('确认重置').click()
  await page.getByText('密码已重置', { exact: true }).waitFor()
  await button('禁用', row(account)).click()
  await button('启用', row(account)).click()
  await button('禁用', row(account)).waitFor()
  await remove(row(account))
  await page.goto('/#/system/roles')
  await search('role-search', role)
  await remove(row(role))
}
