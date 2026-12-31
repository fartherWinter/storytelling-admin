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

const {forecast, cashDifference, compareRisks, forecastCsv} = await load('insights/projection')
const {schedule} = await load('operations/capacity')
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
