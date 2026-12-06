# Runs the pure-JVM checks for wire logic and the language parser.
param([string]$Jdk = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $Jdk) { $Jdk = Join-Path $root '..\..\.build\jdk\jdk-17.0.21.1+2' }
if (-not (Test-Path $Jdk)) { throw "JDK not found: $Jdk (pass -Jdk or set JAVA_HOME)" }
$env:JAVA_HOME = $Jdk
$env:PATH = "$Jdk\bin;$env:PATH"

$out = Join-Path $root '..\..\.build\test-classes'
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $out | Out-Null

$sources = @(
    (Join-Path $root '..\app\src\main\java\com\planwol\app\Wol.java'),
    (Join-Path $root '..\app\src\main\java\com\planwol\app\LangText.java'),
    (Join-Path $root 'TestWol.java'),
    (Join-Path $root 'TestLang.java')
)
& javac -encoding UTF-8 -d $out $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

& java -cp $out TestWol
if ($LASTEXITCODE -ne 0) { throw 'Wol tests failed' }

& java -cp $out com.planwol.app.TestLang
if ($LASTEXITCODE -ne 0) { throw 'Lang tests failed' }
