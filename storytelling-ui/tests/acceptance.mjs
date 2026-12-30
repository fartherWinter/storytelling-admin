import { chromium } from 'playwright'
import { execFileSync } from 'node:child_process'
import { readFileSync, existsSync } from 'node:fs'
import { mkdir, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import assert from 'node:assert/strict'

// Run through scripts/acceptance/Browser.ps1. No auth state, traces or passwords are written to disk.
const { runId, baseURL, compose, reportDir, screenDir, users, only, ledger } = JSON.parse(readFileSync(0, 'utf8').replace(/^\uFEFF/, ''))
if (new URL(baseURL).hostname !== '127.0.0.1' || process.env.COMPOSE_PROJECT_NAME !== 'storytelling-acceptance') {
  throw new Error('Browser checks require the isolated local acceptance environment')
}
const viewports = [{ width: 1440, height: 900 }, { width: 1366, height: 768 }, { width: 390, height: 844 }]
const pages = [
  ['dashboard', 'dashboard/index', '.chronos h2'],
  ['users', 'system/users', '.users .el-table'],
  ['roles', 'system/roles', '.roles .el-table'],
  ['conference', 'conference/create', '.meeting-hub'],
  ['customer', 'erp/customer', '[data-testid=customer-totals]'],
  ['supplier', 'erp/supplier', '[data-testid=supplier-table]'],
  ['product', 'erp/product', '[data-testid=product-table]'],
  ['inventory', 'erp/inventory', '[data-testid=stock-table]'],
  ['chronos', 'erp/chronos', '[data-testid=chronos]'],
  ['transfers', 'workflow/transfers', '.inbox h2'],
  ['workflow', 'workflow/admin', '.approval-desk h2'],
  ['report', 'report/center', '[data-testid=report-records]']
]
const results = { runId, baseURL, viewports, checks: [], screenshots: [], errors: [], warnings: [], passed: false }
const selected = name => !only.length || only.includes(name)
const output = join(reportDir, ledger ? `ledger-browser-${ledger.size}.json` : 'browser-results.json')
await Promise.all([mkdir(reportDir, { recursive: true }), mkdir(screenDir, { recursive: true })])
const browser = await chromium.launch({
  channel: process.env.PLAYWRIGHT_CHANNEL || (existsSync(chromium.executablePath()) ? 'chromium' : 'chrome'),
  headless: true,
  args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream']
})
results.browser = browser.version()
const accounts = new Map()

function record(name) {
  results.checks.push(name)
  console.log(`PASS browser: ${name}`)
}

async function capture(page, name) {
  const { width, height } = page.viewportSize()
  const filename = `${name}-${width}x${height}.png`
  await page.screenshot({
    path: join(screenDir, filename), animations: 'disabled', fullPage: false,
    maskColor: '#e8edf5',
    mask: [page.locator('input[type=password]:not(:placeholder-shown)'), page.locator('.captcha-image')]
  })
  results.screenshots.push(filename)
}

async function verifyPage(page, path, selector) {
  await page.waitForURL(`**/#/${path}`)
  await page.locator(selector).first().waitFor()
  await page.locator('.el-loading-mask:visible').first().waitFor({ state: 'hidden' })
  assert.equal(new URL(page.url()).hash, `#/${path}`, `Unexpected redirect: ${path}`)
  assert.ok((await page.title()).trim(), `Missing page title at ${path}`)
  assert.equal(await page.locator('vite-error-overlay, webpack-dev-server-client-overlay').count(), 0, `Error overlay: ${path}`)
  assert.ok((await page.locator('#app').innerText()).trim().length > 5, `Blank page: ${path}`)
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1), false,
    `Viewport overflow: ${path}`)
}

async function login(name) {
  const context = await browser.newContext({
    baseURL, locale: 'zh-CN', acceptDownloads: true, viewport: viewports[0], permissions: ['camera', 'microphone']
  })
  const page = await context.newPage()
  accounts.set(name, page)
  page.setDefaultTimeout(15000)
  page.on('pageerror', e => results.errors.push(`${name}: ${e.name} at ${new URL(page.url()).hash}`))
  page.on('console', msg => {
    const type = msg.type()
    if (!['error', 'warning'].includes(type)) return
    // Do not retain arbitrary API bodies or authentication details.
    const text = msg.text().split('\n')[0].replace(/(token|password|authorization|captcha).*/ig, '[redacted]').slice(0, 150)
    const issue = `${new URL(page.url()).hash}: ${text}`
    const issues = type === 'error' ? results.errors : results.warnings
    if (!issues.includes(issue)) issues.push(issue)
  })
  const challenge = page.waitForResponse(r => r.url().endsWith('/sys/login/captchaImage'))
  await page.goto('/#/login')
  await verifyPage(page, 'login', '.captcha-image')
  if (name === 'admin') {
    for (const size of (selected('layouts') ? viewports : [viewports[0]])) {
      await page.setViewportSize(size)
      await capture(page, 'login')
    }
    await page.setViewportSize(viewports[0])
  }
  const { data } = await (await challenge).json()
  assert.match(data.uuid, /^[A-Za-z0-9-]+$/)
  // Same local test fixture as Get-AcceptanceToken: the API creates and validates the real challenge.
  const code = JSON.parse(execFileSync('docker', ['compose', '-f', compose, 'exec', '-T', 'redis',
    'sh', '-c', 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "$1"', 'sh', `captcha_codes:${data.uuid}`],
  { encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] }))
  assert.ok(code && users[name], `Missing local fixture for ${name}`)
  await page.getByPlaceholder('请输入用户名').fill(name)
  await page.getByPlaceholder('请输入密码').fill(users[name])
  await page.getByPlaceholder('请输入验证码').fill(String(code))
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.locator('.app-main').waitFor()
  await page.locator('.user-name').filter({ hasText: /\S/ }).waitFor()
  record(`${name} signed in through the login form`)
  return page
}

async function restricted() {
  for (const [name, allowed, selector] of [
    ['operator', 'erp/customer', '[data-testid=customer-totals]'],
    ['keeper', 'erp/inventory', '[data-testid=stock-table]'],
    ['approver', 'workflow/admin', '.approval-desk h2'],
    ['reader', 'report/center', '[data-testid=report-records]']
  ]) {
    const page = accounts.get(name) || await login(name)
    await page.goto(`/#/${allowed}`)
    await verifyPage(page, allowed, selector)
    if (name === 'reader') assert.equal(await page.getByRole('button', { name: '生成报表' }).count(), 0)
    if (name === 'approver') assert.equal(await page.getByRole('button', { name: '部署流程' }).count(), 0)
    await capture(page, name)
    await page.goto('/#/system/users')
    await verifyPage(page, 'forbidden', '.el-result')
    assert.equal(await page.locator('.users').count(), 0)
    record(`${name} allowed ${allowed}, denied system/users`)
  }
}

async function layouts(page) {
  for (const size of viewports) {
    await page.setViewportSize(size)
    for (const [name, path, selector] of pages) {
      await page.goto(`/#/${path}`)
      await verifyPage(page, path, selector)
      await page.evaluate(() => Promise.all(document.getAnimations()
        .filter(a => a.effect?.getTiming().iterations === 1).map(a => a.finished.catch(() => {}))))
      await capture(page, name)
    }
    record(`${size.width}x${size.height} — ${pages.length} routes rendered`)
  }
}

let phase = 'login'
try {
  const page = await login(ledger ? 'keeper' : 'admin')
  if (ledger) {
    phase = 'ledger'
    const { checkLedger } = await import('./ledger.mjs')
    await checkLedger(page, ledger, reportDir)
    record(`Ledger V${ledger.size} balances and worker memory`)
  }
  for (const name of ['system', 'conference', 'erp', 'workflow', 'report', 'roles', 'layouts']) {
    if (!selected(name)) continue
    phase = name
    if (name === 'roles') await restricted()
    else if (name === 'layouts') await layouts(page)
    else {
      const scenario = await import(`./${name}.mjs`)
      const run = scenario[`check${name[0].toUpperCase()}${name.slice(1)}`]
      if (name === 'conference') await run(page, runId, await login('operator'), capture)
      else if (name === 'erp') await run(page, runId, await login('approver'), capture, viewports, reportDir)
      else await run(page, runId)
      await capture(page, `after-${name}`)
    }
    record(`${name} interactions`)
  }
  phase = 'console'
  assert.equal(results.errors.length, 0, 'Unexpected application errors')
  results.passed = true
} catch (error) {
  const summary = phase === 'login' || /password|captcha|token|fill\(/i.test(error.message) ? error.name :
    error.message.split('\n').slice(0, 3).join(' ').slice(0, 300)
  results.failure = { phase, summary }
  console.error(`FAIL browser: ${phase}: ${summary}`)
  for (const [account, page] of accounts) {
    if (!page.isClosed()) await capture(page, `failed-${phase}-${account}`).catch(() => {})
  }
  process.exitCode = 1
} finally {
  await browser.close()
  await writeFile(output, JSON.stringify(results, null, 2), 'utf8')
}
