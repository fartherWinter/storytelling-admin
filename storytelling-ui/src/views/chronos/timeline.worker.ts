export type Checkpoint = { revision:number; end:number; balances:Record<number,number> }
export type Timeline = { stride:number; points:Checkpoint[] }

self.onmessage = ({ data }:MessageEvent<Float64Array>) => {
  const latest = data[data.length-3] ?? 0
  let stride = 1
  while (latest > stride*800) stride *= 2
  const points:Checkpoint[] = [{revision:0,end:0,balances:{}}]
  const balances:Record<number,number> = {}
  for (let i=0;i<data.length;i+=3) {
    const revision = data[i]
    balances[data[i+1]] = data[i+2]
    // A checkpoint includes both warehouse movements of a transfer.
    if (revision!==data[i+3] && (revision%stride===0 || revision===latest)) {
      points.push({revision,end:i/3+1,balances:{...balances}})
    }
  }
  self.postMessage({stride,points})
}
