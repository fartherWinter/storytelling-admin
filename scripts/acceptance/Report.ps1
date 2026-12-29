function Test-DownloadedReport($format, $file, $included, $excluded) {
    switch ($format) {
        csv {
            $rows = Import-Csv $file -Encoding utf8
            return $included -in $rows.客户名称 -and $excluded -notin $rows.客户名称
        }
        xlsx {
            $archive = [IO.Compression.ZipFile]::OpenRead($file)
            try {
                $reader = [IO.StreamReader]::new($archive.GetEntry('xl/sharedStrings.xml').Open())
                try { $strings = $reader.ReadToEnd() } finally { $reader.Dispose() }
                return $archive.GetEntry('xl/worksheets/sheet1.xml').Length -gt 0 -and $strings.Contains('客户名称') -and $strings.Contains($included) -and !$strings.Contains($excluded)
            } finally { $archive.Dispose() }
        }
        pdf {
            $jar = [IO.Compression.ZipFile]::OpenRead((Get-AppPath report))
            $lib = "$script:LocalDirectory/apps/itextpdf.jar"
            try {
                $dep = $jar.Entries | Where-Object { $_.FullName -like 'BOOT-INF/lib/itextpdf-*.jar' } | Select-Object -First 1
                [IO.Compression.ZipFileExtensions]::ExtractToFile($dep, $lib, $true)
            } finally { $jar.Dispose() }
            & java '-Dfile.encoding=UTF-8' -cp $lib "$PSScriptRoot/CheckReport.java" $file $included $excluded
            return $LASTEXITCODE -eq 0
        }
    }
}
function Invoke-ReportChecks($Token) {
    $root = '/report/api'
    $tag = 'R' + [guid]::NewGuid().ToString('N').Substring(0,10)
    $reader = Get-AcceptanceToken reader $script:DevCredentials.ReaderPassword
    $template = @{templateName=$tag;templateType='customer';dataSourceType='customer'}
    try {
        Invoke-DevSql "INSERT INTO erp_customer(customer_code,customer_name,status) VALUES ('$tag','$tag',1),('${tag}x','${tag}x',0);" | Out-Null
        $denied = Invoke-Api "$root/templates" POST $reader $template
        Assert-Check ($denied.HttpStatus -eq 403) 'Report reader cannot create templates'
        $created = Invoke-Api "$root/templates" POST $Token $template
        $id = $created.data.id
        Assert-Check ($created.code -eq '200' -and $id -gt 0) 'Report template created'
        $updated = Invoke-Api "$root/templates/$id" PUT $Token @{description='客户统计'}
        Assert-Check ($updated.data.description -eq '客户统计') 'Report template edited'
        $base = "$root/reports/generate?templateId=$id&reportName=$tag&reportFormat="
        foreach ($format in 'xlsx','csv','pdf') {
            $result = Invoke-Api "$base$format" POST $Token @{status=1}
            $record = $result.data
            Assert-Check ($record.id -and $record.status -eq '1' -and $record.fileSize -gt 0) "Report $format generated"
            $path = "$root/reports/$($record.id)"
            $url = "$script:ApiBaseURL$path/download"
            $file = "$script:LocalDirectory/downloads/$tag.$format"
            $download = Invoke-WebRequest $url -Headers @{token=$Token} -OutFile $file -PassThru -TimeoutSec 60
            Assert-Check ($download.StatusCode -eq 200 -and $download.Headers['Content-Disposition'][0].Contains($tag) -and (Get-Item $file).Length -eq $record.fileSize) "Report $format name and byte size"
            Assert-Check (Test-DownloadedReport $format $file $tag "${tag}x") "Report $format contains matching customer and excludes inactive row"
            $detail = Invoke-Api $path GET $Token
            Assert-Check ($detail.data.downloadCount -eq 1) "Report $format download recorded"
            $denied = Invoke-WebRequest $url -Headers @{token=$reader} -SkipHttpErrorCheck -TimeoutSec 30
            Assert-Check ($denied.StatusCode -in 403,404) "Report $format owner enforced"
        }
        $bad = Invoke-Api "${base}csv" POST $Token @{unknown='invalid'}
        $failed = Invoke-Api "$root/reports?templateId=$id&status=2" GET $Token
        Assert-Check ($bad.HttpStatus -eq 400 -and $failed.data.Count -eq 1 -and $failed.data[0].errorMsg -and !$failed.data[0].fileSize) 'Report failed generation keeps error metadata'
        foreach ($source in 'product','inventory') {
            $change = Invoke-Api "$root/templates/$id" PUT $Token @{dataSourceType=$source}
            $generated = Invoke-Api "${base}csv" POST $Token @{}
            Assert-Check ($change.data.dataSourceType -eq $source -and $generated.data.fileSize -gt 0) "Report $source source queried"
        }
        $removed = Invoke-Api "$root/templates/$id" DELETE $Token
        $remaining = Invoke-Api "$root/templates?templateName=$tag" GET $Token
        Assert-Check ($removed.code -eq '200' -and $remaining.data.Count -eq 0) 'Report template removed'
    } finally {
        $paths = Invoke-DevSql "SELECT file_path FROM report_record WHERE report_name='$tag' AND file_path IS NOT NULL;"
        foreach ($path in $paths) {
            if ([IO.Path]::GetDirectoryName($path) -eq $env:REPORT_STORAGE_PATH -and [IO.Path]::GetFileName($path) -match '^report_\d+_\d+\.(pdf|xlsx|csv)$') {
                Remove-Item -LiteralPath $path -ErrorAction SilentlyContinue
            }
        }
        Invoke-DevSql "DELETE FROM report_record WHERE report_name='$tag'; DELETE FROM report_template WHERE template_name='$tag'; DELETE FROM erp_customer WHERE customer_code IN ('$tag','${tag}x');" | Out-Null
        Invoke-Api /sys/login/logout POST $reader | Out-Null
    }
}
