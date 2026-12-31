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

export async function checkRecovery(context, runId, record, capture) {
  const page=await context.newPage()
  page.setDefaultTimeout(12000)
  const issues=[], failures=[]
  page.on('pageerror',e=>issues.push(e.name))
  page.on('console',msg=>{
    if(['error','warning'].includes(msg.type())&&!/^Failed to load resource: (net::ERR_FAILED|the server responded with a status of 503)/.test(msg.text()))issues.push(msg.type())
  })
  page.on('requestfailed',r=>failures.push(new URL(r.url()).pathname))
  const button=name=>page.getByRole('button',{name,exact:true})
  const alert=page.locator('.el-alert--error:visible')
  const messages=page.locator('.el-message--error:visible')
  const tag=`retry-${runId}`
  try {
    await page.goto('/#/desk/inbox')
    const search=page.getByRole('textbox',{name:'搜索单据'})
    await search.waitFor()
    await settled(page)
    await page.route('**/erp/search?**',route=>route.fulfill({status:503,json:{message:'SQLSyntaxErrorException'}}),{times:1})
    await search.fill(tag)
    await search.press('Enter')
    await page.getByText('服务暂不可用，请稍后重试').waitFor()
    assert.equal(await messages.count(),0)
    await button('重试').click()
    await page.getByText('没有符合条件的单据').waitFor()
    assert.equal(await search.inputValue(),tag)
    record('P42/P47: search failure shows one retry and preserves the filter')
    const ids=[]
    let failRead=false,committed=false
    await page.route('**/erp/scenarios/business',async route=>{
      if(route.request().method()==='POST'){
        ids.push(route.request().postDataJSON().id)
        if(ids.length===1){
          const response=await route.fetch()
          committed=String((await response.json()).code)==='200'
          return route.abort()
        }
        failRead=true
      }else if(failRead){
        failRead=false
        return route.fulfill({status:503,json:{message:'SQLSyntaxErrorException'}})
      }
      await route.continue()
    })
    await page.goto('/#/insights/business')
    await button('新建推演').click()
    const title=page.getByPlaceholder('例如：旺季备货')
    await title.fill(tag)
    const save=button('保存快照并对比')
    await save.evaluate(el=>{el.click();el.click()})
    await messages.first().waitFor()
    assert.ok(committed)
    assert.match(await messages.innerText(),/网络/)
    assert.equal(await title.inputValue(),tag)
    assert.equal(await alert.count(),0)
    assert.equal(ids.length,1)
    await save.click()
    await alert.getByText('保存已成功，可重新加载').waitFor()
    assert.deepEqual(ids,[ids[0],ids[0]])
    await button('刷新').click()
    await page.getByText(/第 1 天复盘/).waitFor()
    assert.equal(await alert.count(),0)
    assert.deepEqual(failures,['/api/erp/scenarios/business'])
    record('P42/P47: committed response lost, one retry, saved refresh failure and recovery')
    await messages.first().waitFor({state:'hidden'})
    const rejected=[]
    const refuse=async route=>{
      rejected.push(route.request().postDataJSON().id)
      await route.fulfill({headers:{'X-Request-Id':runId},json:{code:500,msg:'请核对业务单号 PZ-123'}})
    }
    await page.route('**/erp/mfg/mrp/runs',refuse)
    await page.goto('/#/mfg/plans')
    await page.getByRole('heading',{name:'生产计划'}).waitFor()
    await settled(page)
    await button('新建生产计划').click()
    const form=page.getByRole('dialog')
    await button('创建计划').click()
    await form.locator('.el-form-item__error').first().waitFor()
    for(const field of ['bomId','warehouseId']){
      const input=form.locator(`[data-field="${field}"] .el-select input`)
      await input.focus()
      await input.press('ArrowDown')
      const choice=page.locator('.el-select-dropdown__item:visible').filter({hasText:field==='bomId'?`P37-${runId}`:'A 仓'}).first()
      await choice.click()
      await choice.waitFor({state:'hidden'})
    }
    const retryEdit=async (name,quantity)=>{
      for(const n of [2,2,3]){
        await quantity.fill(String(n))
        await quantity.press('Tab')
        await button(name).click()
        await messages.first().waitFor()
        assert.equal(await messages.innerText(),'请核对业务单号 PZ-123')
        assert.equal(await alert.count(),0)
        assert.equal(Number(await quantity.inputValue()),n)
        await messages.first().waitFor({state:'hidden'})
      }
      assert.equal(rejected.length,3)
      assert.equal(rejected[0],rejected[1])
      assert.notEqual(rejected[1],rejected[2])
      rejected.length=0
      await button('取消').click()
    }
    await retryEdit('创建计划',form.getByRole('spinbutton'))
    await page.route('**/erp/accounting/settings',route=>route.fulfill({json:{code:200,data:{
      book:{period:'2026-12',today:'2026-12-31'},periods:[{period:'2026-12'}],accounts:[],centers:[]
    }}}))
    await page.route('**/erp/accounting/funds',route=>route.request().method()==='POST'?refuse(route):
      route.fulfill({json:{code:200,data:{funds:[],partners:[{kind:'SALE',name:'表单验收',id:1}],orders:[],payments:[]}}}))
    await page.goto('/#/accounting/cash')
    await button('收付与转账').click()
    await button('确认').click()
    await form.getByText('请选择往来单位').waitFor()
    await form.locator('.el-select').nth(1).click()
    await page.locator('.el-select-dropdown__item:visible').filter({hasText:'表单验收'}).click()
    await retryEdit('确认',form.getByRole('spinbutton'))
    record('P42: production and cash field errors, one prompt, preserved input and edited retry')
    await page.route('**/erp/scenarios/business/*/compare',route=>route.fulfill({json:{code:401}}))
    await page.route('**/erp/scenarios/business/*/review',route=>route.fulfill({json:{code:402}}))
    await page.goBack()
    await page.goBack()
    await page.getByRole('button',{name:'重新登录'}).waitFor()
    assert.equal(await page.locator('.el-message-box:visible').count(),1)
    assert.equal(await messages.count(),0)
    await page.keyboard.press('Escape')
    await page.locator('.el-message-box:visible').waitFor({state:'hidden'})
    record('P42: simultaneous session expiry produces one prompt')
  } catch(e) {
    await capture(page,'recovery-failure')
    throw e
  } finally {
    await page.close()
    assert.deepEqual(issues,[])
  }
}

export async function checkDecisions(page, runId, viewports, capture, record) {
  const tag = `P37-${runId}`
  const main = page.locator('.app-main')
  const button = name => page.getByRole('button',{name,exact:true})
  await page.setViewportSize(viewports[0])
  const jobs = page.waitForResponse(r => r.url().includes('/erp/mfg/work-orders?page='))
  await page.goto('/#/mfg/plans')
  const {data} = await (await jobs).json()
  assert.ok(data.rows.length<=15&&!data.reports&&!data.moves&&!data.lots)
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

  await button('基线第1天缺料明细').click()
  const basis=main.locator('.evidence article').filter({hasText:job.id})
  await basis.getByText(/需求 4 .*分配 0 .*缺口 4/).waitFor()
  await basis.getByText(/工单缺原料/).waitFor()
  await settled(page)
  await basis.evaluate(el=>el.scrollIntoView({block:'center'}))
  await capture(page,'shortage-evidence')
  await button('收起明细').click()
  await main.getByRole('tab',{name:'缺料与延期'}).click()
  await main.getByPlaceholder('搜索风险单号').fill(job.id)
  const link = main.getByRole('link',{name:job.id})
  await link.waitFor()
  await page.setViewportSize(viewports[2])
  await settled(page)
  await link.evaluate(el => el.scrollIntoView({block:'center'}))
  assert.ok(await main.evaluate(el => el.scrollWidth <= el.clientWidth+1))
  const evidence=button('明细')
  assert.ok(await evidence.evaluate(el=>el.getBoundingClientRect().right<=innerWidth),'Mobile risk details are clipped')
  await capture(page,'business-risks-mobile')
  await evidence.click()
  await basis.first().getByText(/缺口 4/).waitFor()
  await button('收起明细').click()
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
  await preview.getByText('联合试排',{exact:true}).click()
  await preview.getByText('窗口内未排完 2 单',{exact:true}).waitFor()
  assert.equal(await loads.count(),0)
  await preview.getByRole('tab',{name:'工单交期'}).click()
  await preview.locator('.el-tab-pane:visible').getByText(/到货待确认/).first().waitFor()
  await settled(page)
  await capture(page,'joint-schedule')
  record('P49: same filtered orders, no minutes without material and no invented finish')
  await page.keyboard.press('Escape')
  await preview.waitFor({state:'hidden'})
  record('P38/P39: mobile risk drilldown, shared capacity at 100% and 120% despite a single matching order')
  for(const size of viewports){
    await page.setViewportSize(size)
    const back=button('返回经营推演')
    await back.focus()
    await page.keyboard.press('Enter')
    await link.waitFor()
    await settled(page)
    assert.equal(await main.getByPlaceholder('搜索风险单号').inputValue(),job.id)
    await main.getByText(/第 1 天复盘/).waitFor()
    await link.focus()
    await page.keyboard.press('Enter')
    await back.waitFor()
    await settled(page)
    const id=main.getByText(job.id.slice(0,8).toUpperCase(),{exact:true})
    await id.click()
    await main.getByText(job.id,{exact:true}).waitFor()
    await id.click()
    if(size.width===390){
      const detail=page.waitForResponse(r=>r.url().endsWith('/work-orders/'+job.id))
      await button('查看明细').click()
      const facts=(await (await detail).json()).data
      assert.equal(facts.job.id,job.id)
      assert.equal(facts.needs[0].shortage,4)
      await main.getByText('净缺口',{exact:true}).waitFor()
      await button('转采购需求').click()
      await page.getByRole('dialog',{name:'转采购需求'}).waitFor()
      await page.keyboard.press('Escape')
      await button('收起明细').click()
      record('P45: mobile lazy detail and confirmation reachable without creating a request')
    }
  }
  record('P43: keyboard return, snapshot, filter and full work order number at 3 viewports')
  await button('查看明细').click()
  await button('转采购需求').click()
  const confirmation=page.getByRole('dialog',{name:'转采购需求'})
  await confirmation.getByText(new RegExp(job.id)).waitFor()
  const sent=page.waitForResponse(r=>r.url().endsWith('/mrp/supply'))
  await confirmation.getByRole('button',{name:'转采购需求'}).click()
  assert.equal(String((await (await sent).json()).code),'200')
  await settled(page)
  await button('查看明细').click()
  await main.getByText('已转采购需求',{exact:true}).waitFor()
  assert.equal(await button('转采购需求').count(),0)
  await button('返回经营推演').click()
  await link.waitFor()
  await button('明细').click()
  await basis.first().getByText(/缺口 4/).waitFor()
  record('P48: inspect day, confirm a live request once, return to frozen shortage')
  await basis.first().getByRole('button',{name:'查看履约复盘'}).click()
  const execution=main.locator('.execution')
  await execution.getByText(/尚未实际完成/).waitFor()
  await execution.getByText(/采购需求/).first().waitFor()
  assert.equal(await execution.getByRole('textbox',{name:'复盘单号'}).inputValue(),job.id)
  await page.locator('.el-message:visible').first().waitFor({state:'hidden'})
  await settled(page)
  await execution.evaluate(el=>el.scrollIntoView({block:'center'}))
  await capture(page,'execution-review')
  const exported=page.waitForEvent('download')
  await button('导出复盘明细').click()
  const audit=await readFile(await (await exported).path(),'utf8')
  assert.ok(audit.includes(job.id)&&audit.includes('进行中')&&audit.includes('到货待确认'))
  assert.ok(!audit.includes('undefined')&&!audit.includes('null'))
  const original=execution.getByRole('link',{name:job.id})
  await original.focus()
  const originY=await page.evaluate(()=>window.scrollY)
  await page.keyboard.press('Enter')
  await button('查看明细').click()
  await button('查看在途与关联单').click()
  await page.getByRole('link',{name:'查看待转采购需求'}).click()
  await button('返回生产计划').click()
  await button('返回经营推演').click()
  await execution.getByText(/尚未实际完成/).waitFor()
  await settled(page)
  assert.ok(Math.abs(await page.evaluate(()=>window.scrollY)-originY)<5,'Scroll restored after nested purchase navigation')
  assert.ok(await original.evaluate(el=>document.activeElement===el),'Keyboard focus returned to the same order')
  assert.equal(await execution.getByRole('textbox',{name:'复盘单号'}).inputValue(),job.id)
  record('P50: risk to live estimate, real request, review CSV and filtered round trip')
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
