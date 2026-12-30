#requires -Version 7.4
[CmdletBinding(DefaultParameterSetName='Orders')]
param(
    [Parameter(Mandatory,ParameterSetName='Sample')][switch]$Sample,
    [Parameter(Mandatory,ParameterSetName='Orders')][ValidatePattern('^[A-Za-z0-9._:-]{1,100}$')][string]$SkuCode,
    [Parameter(Mandatory,ParameterSetName='Orders')][datetime]$EffectiveFrom,
    [Parameter(Mandatory,ParameterSetName='Orders')][datetime]$CompleteFrom,
    [ValidatePattern('^[A-Za-z0-9._:-]{1,64}$')][string]$ProductCode='CHRONOS-01',
    [ValidatePattern('^[A-Za-z0-9._:-]{1,64}$')][string]$WarehouseCode='B',
    [datetime]$Cutoff,
    [string]$OutputPath
)
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
. (Join-Path $PSScriptRoot 'acceptance/Environment.ps1')
Initialize-Acceptance -ReadOnly
$today = [datetime]::ParseExact((Invoke-DevSql 'SELECT CURRENT_DATE;'), 'yyyy-MM-dd', $null)
if (!$Cutoff) { $Cutoff = $today }
if ($Cutoff -gt $today -or $Cutoff.TimeOfDay.Ticks) { throw '截止日只能是数据库今天或之前的自然日（不含当天）' }
$stop = $Cutoff.ToString('yyyy-MM-dd')
$start = $Cutoff.AddDays(-56)
if ($Sample) {
    $SkuCode = 'SAMPLE-01'
    $EffectiveFrom = $CompleteFrom = $start
    $daily = @(0..55 | ForEach-Object { @(3,0,6,2,4,3,1)[$_ % 7] * @(1,2,1,2,2,1,2,1)[[math]::Floor($_ / 7)] })
} else {
    # Only materialize day totals. Each line has one parent; order transitions do not create new lines.
    $mapping = Invoke-DevSql @"
SELECT s.id, DATE(s.create_time) FROM mall_product_sku s JOIN mall_product m ON m.id=s.product_id
JOIN erp_product p ON p.product_code='$ProductCode' AND p.status=1
JOIN erp_warehouse w ON w.warehouse_code='$WarehouseCode' AND w.status=1
WHERE s.sku_code='$SkuCode' AND s.status=1 AND m.status=1
  AND m.unit IN ('件','pcs') AND p.unit IN ('件','pcs');
"@
    if (!$mapping) { throw 'SKU、商品或目标仓不存在、未启用或单位不是件（pcs）' }
    $sku, $created = $mapping -split "`t"
    $known = @($EffectiveFrom.Date, $CompleteFrom.Date, [datetime]::ParseExact($created, 'yyyy-MM-dd', $null).AddDays(1)) |
        Sort-Object -Descending | Select-Object -First 1
    $sales = @{}
    $rows = Invoke-DevSql @"
SELECT DATE(o.payment_time), SUM(s.product_quantity)
FROM mall_sub_order s JOIN mall_order o ON o.id=s.order_id
WHERE s.product_sku_id=$([long]$sku) AND o.status IN (1,2,3)
  AND o.payment_time >= DATE_SUB('$stop', INTERVAL 56 DAY) AND o.payment_time < '$stop'
GROUP BY DATE(o.payment_time);
"@
    foreach ($row in $rows) {
        $day, $quantity = $row -split "`t"
        $sales[$day] = [int]$quantity
    }
    $daily = @(0..55 | ForEach-Object {
        $day = $start.AddDays($_)
        if ($day -lt $known) { -1 } else { [int]$sales[$day.ToString('yyyy-MM-dd')] }
    })
}

$classes = "$script:ProjectRoot/storytelling-service/target/classes;$script:ProjectRoot/storytelling-common/target/classes"
$csv = & java -cp $classes com.chennian.storytelling.service.inventory.DemandStudy $stop ($daily -join ',')
if ($LASTEXITCODE) { throw '回测失败，请先完成 Java 构建并确认库存数量在范围内' }
$scores = @($csv | ConvertFrom-Csv | ForEach-Object {
    [ordered]@{start=$_.start; historyWeeks=[int]$_.historyWeeks; absoluteError=[long]$_.absoluteError
        bias=[long]$_.bias; shortage=[long]$_.shortage; remaining=[int]$_.remaining}
})
$snapshot = [ordered]@{
    source=if ($Sample) {'sample'} else {'mall'}
    skuCode=$SkuCode; productCode=$ProductCode; warehouseCode=$WarehouseCode; unit='件'
    effectiveFrom=$EffectiveFrom.ToString('yyyy-MM-dd'); completeFrom=$CompleteFrom.ToString('yyyy-MM-dd')
    cutoff=$stop; sales=$daily; scores=$scores
}
if (!$OutputPath) { $OutputPath = Join-Path $script:LocalDirectory "downloads/demand-$ProductCode-$WarehouseCode-$stop.json" }
$snapshot | ConvertTo-Json -Depth 5 | Set-Content -Path $OutputPath -Encoding UTF8
Write-Host "Demand snapshot: $OutputPath ($($scores.Count / 2) of 4 paired weeks)"
