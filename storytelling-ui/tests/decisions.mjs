import assert from 'node:assert/strict'
import {readFile} from 'node:fs/promises'
import ts from 'typescript'

// 与 erp-pages 相同，用项目已有的编译器直接加载源码，兼容 Node 20。
async function load(path) {
  const source = await readFile(new URL(`../src/views/${path}.ts`,import.meta.url),'utf8')
  const js = ts.transpileModule(source,{
    compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}
  }).outputText
  return import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`)
}

const {forecast, cashDifference, compareRisks, forecastCsv, verifyGaps, reviewCsv} = await load('insights/projection')
const {schedule,compareSchedules} = await load('operations/capacity')
const {requestNumber, failureText} = await load('../utils/feedback')
const {validPage}=await load('../utils/paging')
assert.equal(validPage(3,30,15),2)
assert.equal(validPage(3,0,15),1)
assert.equal(validPage(3,42,15),3)
for (const path of ['mfg/mrp/runs','accounting/funds','scenarios/business']) {
  const number=requestNumber()
  const first=number.for(path,{qty:2})
  assert.equal(number.for(path,{qty:2}),first)
  const changed=number.for(path,{qty:3})
  assert.notEqual(changed,first)
  number.done()
  assert.notEqual(number.for(path,{qty:3}),changed)
}
assert.equal(failureText('凭证 PZ-123 已复核'), '凭证 PZ-123 已复核')
assert.equal(failureText('SQLSyntaxErrorException: SELECT * FROM users'), '操作失败，请稍后重试')
assert.equal(failureText('库存不足（请求编号：xyz）'), '库存不足')
assert.match(failureText(null,503),/服务暂不可用/)
assert.match(failureText(null,0,'ECONNABORTED'),/超时/)
assert.match(failureText(null,0,'ERR_NETWORK'),/网络/)
const base = {
  risks:['XS1','XS2'], delayed:2,
  days:[{day:1,cash:10,net:15,margin:0,shortage:0},{day:2,cash:-2,net:-12,margin:4,shortage:4},
    {day:3,cash:0,net:2,margin:4,shortage:4}]
}
const stress = {...base, risks:['XS2','XS3'], days:base.days.map(d => ({...d,cash:null}))}
const current = forecast(base,'基线'), unopened = forecast(stress,'压力情景')
assert.equal(current.firstNegative,0)
assert.equal(forecast({...base,days:[{...base.days[0],net:10},...base.days.slice(1)]},'基线').firstNegative,2)
assert.equal(current.firstShortage,2)
assert.deepEqual(current.days.map(d => d.added),[0,4,0])
assert.equal(unopened.firstNegative,null)
assert.equal(cashDifference(100,120.1),-20.1)
assert.equal(cashDifference(undefined,120.1),null)
assert.deepEqual(compareRisks(base,stress).map(r => r.status),['仅基线','两者共有','仅压力'])
const partial = compareRisks({...base,delayed:101},{...stress,delayed:102})
const many=Array.from({length:101},(_,i)=>({document:`XS${i}`,day:1,shortage:1}))
const truncated={...base,days:[{day:1,shortage:101}],risks:many.slice(0,100).map(g=>g.document),delayed:101}
assert.equal(verifyGaps(truncated,many).risks.length,101)
assert.equal(verifyGaps(truncated,many.slice(0,100)),undefined)
assert.equal(verifyGaps(truncated,[...many.slice(0,100),many[0]]),undefined)
assert.deepEqual(partial.map(r => r.status),['压力待核实','两者共有','基线待核实'])
const csv = forecastCsv([current,unopened],'snapshot').split('\r\n')
assert.equal(csv.length,7)
assert.equal(csv[5],'snapshot,压力情景,2,-12,,4,4,4')

const routing = {
  centers:[{id:'A',name:'装配',capacity:480},{id:'B',name:'包装',capacity:120}],
  steps:[{bom_id:'v1',seq:1,center_id:'A',title:'装配',minutes:60},
    {bom_id:'v2',seq:1,center_id:'A',title:'装配',minutes:30},
    {bom_id:'v2',seq:2,center_id:'B',title:'包装',minutes:20}]
}
const a = {id:'A',state:'READY',bom_id:'v1',qty:5,stage:1,due:'2026-12-31',created_at:'2026-12-01'}
const b = {...a,id:'B',state:'PLAN',qty:4}
const jobs = [b,a,...['CANCELLED','DONE','INSPECT'].map(state => ({...a,id:state,state}))]
const regular = schedule(jobs,routing,100)
assert.deepEqual(regular.orders.map(o => [o.job.id,o.finish]),[['A',0],['B',1]])
assert.deepEqual(regular.loads.map(l => l.used),[480,60])
assert.deepEqual(regular.loads[0].entries.map(e => e.minutes),[300,180])
assert.equal(schedule(jobs,routing,120).orders[1].finish,0)
const active = {...b,state:'RUNNING',due:'2027-01-04'}
assert.equal(schedule([a,active],routing,100).loads[0].entries[0].id,'B')
const c = {...a,id:'C',bom_id:'v2',qty:7}
const parallel = schedule([c,{...b,bom_id:'v2',stage:2}],routing,100)
assert.deepEqual(parallel.loads.map(l => [l.day,l.center,l.used]),[
  [0,'包装',80],[0,'装配',210],[1,'包装',120],[2,'包装',20]
])
const long = schedule([{...a,qty:721}],routing,100)
assert.equal(long.loads.length,90)
assert.equal(long.orders[0].finish,undefined)
assert.deepEqual(schedule([],routing,100).orders,[])
console.log('PASS P37–P40: risk dates, truncated lists, cash variance, CSV and finite capacity')

const machine={id:'D',name:'设备甲',center_id:'A',state:'READY',next_due:'2026-12-30'}
const shop={...routing,jobs,devices:[machine],needs:[]}
const pair=(source=shop,pct=100)=>compareSchedules(source,a.due,pct)
assert.deepEqual(pair().joint.loads.map(l=>l.used),[480,60])
assert.equal(pair(shop,120).joint.loads[0].used,540)
assert.equal(pair(shop,80).joint.loads[0].used,384)
const late={job_id:'B',ready_on:'2027-01-02',product:'原料',shortage:4}
const delayed=pair({...shop,needs:[late]})
assert.deepEqual(delayed.joint.loads.map(l=>[l.day,l.used]),[[0,300],[2,240]])
assert.equal(delayed.joint.orders[1].start,2)
assert.equal(delayed.capacity.orders[1].finish,1)
const down={...machine,state:'DOWN'}
const stopped=pair({...shop,devices:[down]}).joint
assert.equal(stopped.loads.length,0)
assert.match(stopped.orders[0].reason,/停机/)
assert.equal(stopped.orders[0].finish,undefined)
const mix=pair({...shop,jobs:[{...active,device_id:'D'},a],devices:[down,{...machine,id:'E'}]}).joint
assert.equal(mix.orders.find(o=>o.job.id==='B').finish,undefined)
assert.equal(mix.loads[0].used,240)
assert.equal(mix.loads[0].entries[0].id,'A')
const scarce=pair({...shop,needs:[{...late,ready_on:null,reason:'到货待确认'}]}).joint
assert.equal(scarce.orders[1].start,undefined)
assert.match(scarce.orders[1].reason,/待确认/)
assert.equal(pair({...shop,jobs:[c]}).joint.orders[0].finish,2)
assert.match(pair({...shop,jobs:[{...a,qty:721}]}).joint.orders[0].reason,/90/)
assert.deepEqual(pair(shop).joint,pair(shop).joint)
console.log('PASS P49: material dates, capacity comparison, device downtime, versions and 90-day limit')
const evidence={day:1,partial:true,from:'2026-12-31T08:00',until:'2026-12-31T09:00',asOf:'2026-12-31T09:00',
  expected:{cash:120.10},cash:100,revenue:0}
const actual={document:'XS-101',kind:'SALE',due:'2026-12-31',expected:4,actual:2,difference:-2,status:'进行中'}
const exported=reviewCsv(evidence,[actual])
assert.match(exported,/120\.10.*100\.00.*-20\.10/)
assert.match(exported,/XS-101.*4.*2.*-2.*进行中/)
assert.ok(!/null|undefined|NaN/.test(exported))
const missing=reviewCsv({...evidence,expected:{cash:null},cash:undefined},[])
assert.ok(missing.includes('未开账')&&!missing.includes('XS-101'))
console.log('PASS P50: review periods, missing values and CSV cents')
