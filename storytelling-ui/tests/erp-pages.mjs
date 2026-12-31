import assert from 'node:assert/strict'
import { readFile, readdir } from 'node:fs/promises'
import ts from 'typescript'

// Route files may use small factory functions. Load only their metadata,
// leaving Vue components to Vite in the real browser.
async function catalog() {
  const base = new URL('../src/views/', import.meta.url)
  const dirs = await readdir(base, { withFileTypes: true })
  const entries = []
  for (const dir of dirs.filter(d => d.isDirectory())) {
    const file = new URL(`${dir.name}/routes.ts`, base)
    let source
    try { source = await readFile(file, 'utf8') }
    catch (e) { if (e.code === 'ENOENT') continue; throw e }
    const js = ts.transpileModule(source, {
      compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 }
    }).outputText
    const routes = (await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`)).default
    for (const {path, title, permission} of routes) {
      assert.match(path, /^\/[a-z0-9/-]+$/, 'Non-static business route')
      assert.ok(title && permission, `Missing metadata for ${path}`)
      entries.push({path, title})
    }
  }
  assert.ok(entries.length > 0, 'Missing ERP route files')
  assert.equal(new Set(entries.map(e=>e.path)).size, entries.length, 'Duplicate business route')
  return entries
}

async function settled(page) {
  await page.locator('.app-main .el-loading-mask:visible').first().waitFor({ state: 'hidden' })
  await page.evaluate(async () => {
    await document.fonts.ready
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  })
}

export async function checkDecisions(page, runId, viewports, capture, record) {
  const tag = `P37-${runId}`
  const main = page.locator('.app-main')
  const button = name => page.getByRole('button',{name,exact:true})
  await page.setViewportSize(viewports[0])
  const jobs = page.waitForResponse(r => r.url().endsWith('/erp/mfg/work-orders'))
  await page.goto('/#/mfg/plans')
  const {data} = await (await jobs).json()
  const job = data.rows.find(j => j.product_name === tag && j.qty === 4)
  assert.ok(job,'Missing second order for capacity preview')
  await page.goto('/#/insights/business')
  await main.getByText('风险日',{exact:true}).waitFor()
  const daily = main.locator('.el-tab-pane:visible .el-table__body tr')
  for (const n of [90,7]) {
    const response = page.waitForResponse(r => r.url().endsWith(`/erp/insights/overview?horizon=${n}`))
    await main.getByText(`${n} 天`,{exact:true}).click()
    assert.equal((await (await response).json()).data.days.length,n)
    await settled(page)
    assert.equal(await daily.count(),n)
  }
  await button('新建推演').click()
  const dialog = page.getByRole('dialog',{name:'新建经营推演'})
  await dialog.getByPlaceholder('例如：旺季备货').fill(tag)
  await dialog.getByText('7 天',{exact:true}).click()
  await button('保存快照并对比').click()
  await main.getByText(/第 1 天复盘/).waitFor()
  await settled(page)
  const before = await daily.allTextContents()
  assert.equal(before.length,7)
  const replay = page.waitForResponse(r => r.url().endsWith('/run'))
  await button('按快照重算').click()
  assert.equal(String((await (await replay).json()).code),'200')
  await settled(page)
  assert.deepEqual(await daily.allTextContents(),before)
  await main.locator('.switch').getByText('新增缺料',{exact:true}).click()
  await page.locator('.el-message:visible').first().waitFor({state:'hidden'})
  await capture(page,'business-review')
  await main.getByText('仅看日末现金为负或新增缺料的日期').click()
  const downloaded = page.waitForEvent('download')
  await button('导出全部逐日明细').click()
  const rows = (await readFile(await (await downloaded).path(),'utf8')).split(/\r?\n/)
  assert.equal(rows.length,15)
  assert.match(rows[1],/,基线,1,/)
  assert.match(rows[14],/,压力情景,7,/)
  record('P37/P40: switch horizons, replay a snapshot and export both unfiltered weeks')

  await main.getByRole('tab',{name:'缺料与延期'}).click()
  await main.getByPlaceholder('搜索风险单号').fill(job.id)
  const link = main.getByRole('link',{name:job.id})
  await link.waitFor()
  await page.setViewportSize(viewports[2])
  await settled(page)
  await link.evaluate(el => el.scrollIntoView({block:'center'}))
  assert.ok(await main.evaluate(el => el.scrollWidth <= el.clientWidth+1))
  await capture(page,'business-risks-mobile')
  await link.click()
  await main.getByRole('heading',{name:'生产计划'}).waitFor()
  await settled(page)
  assert.equal(await main.getByPlaceholder('按名称、编号搜索').inputValue(),job.id)
  await main.getByText(job.id.slice(0,8).toUpperCase(),{exact:true}).waitFor()
  await button('产能试排').click()
  const preview = page.getByRole('dialog',{name:'产能试排'})
  await preview.getByText(/仅列出匹配.*1 单/).waitFor()
  assert.ok(await preview.evaluate(el => el.scrollWidth <= el.clientWidth+1))
  await page.setViewportSize(viewports[0])
  await preview.getByRole('tab',{name:'逐日负荷'}).click()
  const loads = preview.locator('.el-tab-pane:visible tr').filter({hasText:tag})
  await loads.getByText('480 / 480',{exact:true}).waitFor()
  await loads.getByText('60 / 480',{exact:true}).waitFor()
  await capture(page,'capacity-load')
  await preview.getByText('120%',{exact:true}).click()
  await loads.getByText('540 / 576',{exact:true}).waitFor()
  assert.equal(await loads.count(),1)
  await page.keyboard.press('Escape')
  await preview.waitFor({state:'hidden'})
  record('P38/P39: mobile risk drilldown, shared capacity at 100% and 120% despite a single matching order')
}

export async function checkNewPages(page, viewports, capture, record) {
  const routes = await catalog()
  const runtime = new Set()
  const report = error => {
    const stack = error.stack?.split('\n').slice(1,6).map(line=>line.replace(/\?.*?(?=:\d+:\d+\)?$)/,'')).join('\n')
    const message = `${new URL(page.url()).hash}: ${error.name}: ${error.message.split('\n')[0].replace(/(token|password|authorization|captcha).*/ig,'[redacted]').slice(0,140)}`
    if(!runtime.has(message))console.error(message,stack)
    runtime.add(message)
  }
  page.on('pageerror',report)
  const failures = []
  const pending = new Set()
  const observe = response => {
    const path = new URL(response.url()).pathname
    if (!path.startsWith('/api/')) return
    if (!response.ok()) { failures.push(`${path} HTTP ${response.status()}`); return }
    if (!response.headers()['content-type']?.includes('application/json')) return
    const read = response.json().then(result => {
      if (result.code != null && String(result.code) !== '200') failures.push(`${path} code ${result.code}`)
    }).catch(()=>failures.push(`${path} invalid JSON`)).finally(()=>pending.delete(read))
    pending.add(read)
  }
  page.on('response', observe)
  try {
    for (const {path,title} of routes) {
      await page.setViewportSize(viewports[0])
      const link = page.locator(`nav a[href="#${path}"]`)
      await link.waitFor({state:'visible'})
      assert.equal(await link.count(),1,`Duplicate menu for ${path}`)
      await link.click()
      await page.waitForURL(`**/#${path}`)
      await page.locator('.app-main h2').first().waitFor()
      await page.waitForFunction(text => document.title.startsWith(text),title)
      await page.waitForLoadState('networkidle')
      await settled(page)
      await Promise.all([...pending])
      assert.equal(new URL(page.url()).hash,`#${path}`,`Unexpected redirect ${path}`)
      assert.ok((await page.locator('.app-main').innerText()).trim().length>title.length,`Blank page ${path}`)
      assert.equal(await page.locator('vite-error-overlay,.el-alert--error:visible,.el-message--error:visible').count(),0,`Error at ${path}`)
      assert.deepEqual(failures,[],`API failures at ${path}: ${failures.join(', ')}`)
      for(const viewport of viewports){
        await page.setViewportSize(viewport)
        await settled(page)
        const overflow=await page.evaluate(()=>document.documentElement.scrollWidth-window.innerWidth)
        assert.ok(overflow<=1,`Page overflow ${path} at ${viewport.width}: ${overflow}px`)
        await capture(page,'erp'+path.replaceAll('/','-'))
      }
      record(`${path} — menu, content and ${viewports.length} viewports`)
    }
    await Promise.all([...pending])
    assert.deepEqual(failures,[],`API failures: ${failures.join(', ')}`)
    return routes
  } finally { page.off('response',observe);page.off('pageerror',report) }
}
