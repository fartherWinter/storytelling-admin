import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { join } from 'node:path'

// Sample the dedicated worker's isolate after rendering, without forcing a GC.
async function workerMemory(page) {
  const client = await page.context().newCDPSession(page)
  try {
    const { targetInfos } = await client.send('Target.getTargets')
    const worker = targetInfos.find(t=>t.type==='worker' && t.url.includes('timeline.worker'))
    assert.ok(worker,'Timeline worker not found')
    const { sessionId } = await client.send('Target.attachToTarget',{targetId:worker.targetId,flatten:false})
    const result = new Promise((resolve,reject)=>{
      const timeout = setTimeout(()=>reject(new Error('Worker heap timeout')),5000)
      client.on('Target.receivedMessageFromTarget',event=>{
        if (event.sessionId!==sessionId) return
        const reply = JSON.parse(event.message)
        if (reply.id!==1) return
        clearTimeout(timeout)
        if (reply.error) reject(new Error(reply.error.message))
        else resolve(reply.result)
      })
    })
    await client.send('Target.sendMessageToTarget',{sessionId,message:JSON.stringify({id:1,method:'Runtime.getHeapUsage'})})
    return await result
  } finally { await client.detach() }
}

export async function checkLedger(page,{product,size,expected},reportDir) {
  page.setDefaultTimeout(45000)
  const samples = []
  const slider = page.getByRole('slider',{name:'库存版本'})
  const at = n=>page.getByText(`版本 V${n} · 仓库结余`,{exact:true}).waitFor()
  // The keeper lands on Chronos. Changing only the hash query would reuse that mounted component.
  await page.goto('/#/erp/inventory')
  await page.getByTestId('stock-table').waitFor()
  for (let i=0;i<3;i++) {
    if (!i) await page.goto(`/#/erp/chronos?product=${product}`)
    else await page.reload()
    await page.getByText(`当前库存 · V${size}`,{exact:true}).waitFor()
    await slider.press('ArrowLeft')
    await at(size-1)
    const timing = await page.evaluate(id=>{
      const resource = performance.getEntriesByType('resource').findLast(r=>r.name.includes('/erp/inventory/timeline?') &&
        new URL(r.name).searchParams.get('productId')===String(id))
      return { interactionMs:Math.round(performance.now()-resource.startTime),
        bodyBytes:resource.encodedBodySize,transferBytes:resource.transferSize }
    }, product)
    assert.ok(timing.bodyBytes>0)
    const heap = await workerMemory(page)
    samples.push({...timing,workerHeapBytes:heap.usedSize,workerBackingBytes:heap.backingStorageSize})
  }
  for (const {revision,a,b} of expected) {
    await slider.fill(String(revision))
    await at(revision)
    const balances = page.locator('.ch-history .ch-row')
    for (const [name,quantity] of [['A 仓',a],['B 仓',b]]) {
      assert.equal(await balances.filter({hasText:name}).locator('b').innerText(),`${quantity} 件`,`V${revision} ${name}`)
    }
    if (revision===256) {
      await page.getByText(/A 仓 · 255 → 254/).waitFor()
      await page.getByText(/B 仓 · 0 → 1/).waitFor()
    }
  }
  const median = key=>samples.map(s=>s[key]).sort((a,b)=>a-b)[1]
  const result = {interactionMs:median('interactionMs'),bodyBytes:median('bodyBytes'),
    workerHeapBytes:median('workerHeapBytes'),samples,checked:expected.map(e=>e.revision)}
  await writeFile(join(reportDir,`ledger-${size}.json`),JSON.stringify(result,null,2),'utf8')
  console.log(`V${size}: ${result.interactionMs} ms, ${result.bodyBytes} bytes, worker heap ${result.workerHeapBytes} bytes`)
}
