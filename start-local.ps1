param([switch]$Rebuild, [switch]$NoBrowser)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$tools = Get-Content '.local/tools.json' -Raw | ConvertFrom-Json
$env:JAVA_HOME = $tools.JavaHome
$env:Path = "$($tools.JavaHome)\bin;$env:Path"
$java = Join-Path $tools.JavaHome 'bin/java.exe'
$mysqlAdmin = Join-Path $tools.MysqlBin 'mysqladmin.exe'
$mysqlDefaults = '--defaults-file=' + (Join-Path $PSScriptRoot '.local/mysql-admin.cnf')
function Test-Database {
    $ErrorActionPreference = 'Continue'
    & $mysqlAdmin $mysqlDefaults ping 2>$null | Out-Null
    return ($LASTEXITCODE -eq 0)
}
function Test-Web {
    try {
        $r = Invoke-WebRequest 'http://127.0.0.1:18080/login' -UseBasicParsing -TimeoutSec 3
        return ($r.StatusCode -eq 200 -and $r.Content -match 'loginProcess')
    } catch { return $false }
}
if (!(Test-Database)) {
    Write-Host 'Starting project MySQL on 127.0.0.1:13306...'
    $mysqlConfig = '--defaults-file="' + (Join-Path $PSScriptRoot '.local/mysql.ini') + '"'
    Start-Process (Join-Path $tools.MysqlBin 'mysqld.exe') -ArgumentList $mysqlConfig -WindowStyle Hidden | Out-Null
    $ready = $false
    for ($i=0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 1
        if (Test-Database) { $ready=$true; break }
    }
    if (!$ready) { throw 'MySQL startup failed. See .local/mysql.log.' }
}
if ($Rebuild -and (Test-Web)) { throw 'Stop JavaGoat before rebuilding with stop-local.cmd.' }
if ($Rebuild -or !(Test-Path 'target/JavaGoat.jar')) {
    Write-Host 'Building JavaGoat with JDK 8...'
    & $tools.Maven "-Dmaven.repo.local=$($tools.MavenRepository)" -B -DskipTests package *> '.local/build.log'
    if ($LASTEXITCODE -ne 0) { Get-Content '.local/build.log' -Tail 30; throw 'Build failed. See .local/build.log.' }
}
if (!(Test-Web)) {
    Write-Host 'Starting JavaGoat on http://127.0.0.1:18080 ...'
    $arguments = @('-Dfile.encoding=UTF-8','-jar','target/JavaGoat.jar','--spring.profiles.active=local','--spring.config.additional-location=file:./.local/')
    $app = Start-Process $java -ArgumentList $arguments -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -RedirectStandardOutput '.local/app.stdout.log' -RedirectStandardError '.local/app.stderr.log' -PassThru
    @{ Id=$app.Id; Started=$app.StartTime.ToUniversalTime().ToString('o') } | ConvertTo-Json | Set-Content '.local/app-process.json' -Encoding UTF8
    $ready = $false
    for ($i=0; $i -lt 90; $i++) {
        Start-Sleep -Seconds 1
        if ($app.HasExited) { throw 'JavaGoat exited. See .local/app.stdout.log and .local/app.stderr.log.' }
        if (Test-Web) { $ready=$true; break }
    }
    if (!$ready) { throw 'Startup timed out. See .local/app.stdout.log.' }
}
Write-Host 'JavaGoat is ready: http://127.0.0.1:18080/login'
Write-Host 'Login: admin / admin (enter the displayed captcha).'
if (!$NoBrowser) { Start-Process 'http://127.0.0.1:18080/login' }

