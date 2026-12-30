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
