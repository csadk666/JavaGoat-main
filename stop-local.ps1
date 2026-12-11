$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$tools = Get-Content '.local/tools.json' -Raw | ConvertFrom-Json
if (Test-Path '.local/app-process.json') {
    $saved = Get-Content '.local/app-process.json' -Raw | ConvertFrom-Json
    $app = Get-Process -Id $saved.Id -ErrorAction SilentlyContinue
    if ($app -and $app.ProcessName -eq 'java' -and $app.StartTime.ToUniversalTime().ToString('o') -eq $saved.Started) {
        Stop-Process -Id $app.Id
        $app.WaitForExit(15000) | Out-Null
        Write-Host 'JavaGoat stopped.'
    }
    Remove-Item -LiteralPath '.local/app-process.json'
}
$mysqlAdmin = Join-Path $tools.MysqlBin 'mysqladmin.exe'
$mysqlDefaults = '--defaults-file=' + (Join-Path $PSScriptRoot '.local/mysql-admin.cnf')
$ErrorActionPreference = 'Continue'
& $mysqlAdmin $mysqlDefaults ping 2>$null | Out-Null
$pingResult = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($pingResult -eq 0) {
    & $mysqlAdmin $mysqlDefaults shutdown
    if ($LASTEXITCODE -ne 0) { throw 'Project MySQL shutdown failed.' }
    Write-Host 'Project MySQL stopped. Data has been retained.'
}

