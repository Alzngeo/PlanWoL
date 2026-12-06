# Runs the push-transport checks against the Node fakes in this directory.
param([string]$Jdk = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $Jdk) { $Jdk = Join-Path $root '..\..\.build\jdk\jdk-17.0.21.1+2' }
if (-not (Test-Path $Jdk)) { throw "JDK not found: $Jdk" }

$build = Join-Path $root '..\..\.build\push-check'
if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force $build | Out-Null
$smtpCapture = Join-Path $build 'smtp.txt'
$httpCapture = Join-Path $build 'http.jsonl'

$smtp = Start-Process node -ArgumentList @((Join-Path $root 'fake-smtp.mjs'), '2525', $smtpCapture) -PassThru -NoNewWindow
$http = Start-Process node -ArgumentList @((Join-Path $root 'fake-http.mjs'), '19080', $httpCapture) -PassThru -NoNewWindow
try {
    Start-Sleep -Seconds 2
    & "$Jdk\bin\javac.exe" -encoding UTF-8 -d $build `
        (Join-Path $root '..\app\src\main\java\com\planwol\app\SmtpSender.java') `
        (Join-Path $root '..\app\src\main\java\com\planwol\app\HttpSender.java') `
        (Join-Path $root 'TestPush.java')
    if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
    & "$Jdk\bin\java.exe" -cp $build com.planwol.app.TestPush
    if ($LASTEXITCODE -ne 0) { throw 'TestPush failed' }

    $smtpText = Get-Content $smtpCapture -Raw
    if ($smtpText -notmatch 'Subject: =\?UTF-8\?B\?' -or $smtpText -notmatch 'Content-Transfer-Encoding: base64') {
        throw 'SMTP message missing expected headers'
    }
    $httpText = Get-Content $httpCapture -Raw
    foreach ($needle in @('"url":"/wecom"', '"url":"/serverchan"', '"authorization":"Bearer token-1"', 'msgtype')) {
        if ($httpText -notmatch [regex]::Escape($needle)) { throw "HTTP capture missing $needle" }
    }
    Write-Host 'push checks passed'
} finally {
    Stop-Process -Id $smtp.Id, $http.Id -Force -ErrorAction SilentlyContinue
}
