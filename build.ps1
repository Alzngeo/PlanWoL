# Builds a signed, installable APK without Gradle.
# Needs: JDK 17 (JAVA_HOME or -Jdk), Android SDK with build-tools and one platform.
param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Sdk = $env:ANDROID_SDK_ROOT,
    [string]$BuildTools = '36.0.0',
    [string]$Platform = 'android-37.0'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $Jdk) { $Jdk = Join-Path $root '..\.build\jdk\jdk-17.0.21.1+2' }
if (-not $Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }

$env:JAVA_HOME = $Jdk
$env:PATH = "$Jdk\bin;$env:PATH"

$bt = Join-Path $Sdk "build-tools\$BuildTools"
$androidJar = Join-Path $Sdk "platforms\$Platform\android.jar"
$main = Join-Path $root 'app\src\main'
$build = Join-Path $root '.build'
$apk = Join-Path $root 'WOLScheduler.apk'
$keystore = Join-Path $root 'signing\wolsched.keystore'
$storePass = 'wolsched'

foreach ($path in @($bt, $androidJar, $main)) {
    if (-not (Test-Path $path)) { throw "missing required path: $path" }
}

function Invoke-Tool {
    param([string]$Exe, [string[]]$Arguments)
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$([System.IO.Path]::GetFileName($Exe)) failed with exit code $LASTEXITCODE" }
}

if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force $build | Out-Null

# 1. Compile and link resources.
Invoke-Tool (Join-Path $bt 'aapt2.exe') @(
    'compile', '--dir', (Join-Path $main 'res'), '-o', (Join-Path $build 'res.zip')
)
Invoke-Tool (Join-Path $bt 'aapt2.exe') @(
    'link',
    '-I', $androidJar,
    '--manifest', (Join-Path $main 'AndroidManifest.xml'),
    '-o', (Join-Path $build 'base.apk'),
    '--java', (Join-Path $build 'gen'),
    '--min-sdk-version', '26',
    '--target-sdk-version', '33',
    '--version-code', '1',
    '--version-name', '1.0.0',
    (Join-Path $build 'res.zip')
)

# 2. Compile Java against the platform jar.
$sources = @(Get-ChildItem (Join-Path $main 'java') -Recurse -Filter *.java | ForEach-Object FullName)
$sources += @(Get-ChildItem (Join-Path $build 'gen') -Recurse -Filter *.java | ForEach-Object FullName)
New-Item -ItemType Directory -Force (Join-Path $build 'classes') | Out-Null
Invoke-Tool 'javac' (@(
    '-encoding', 'UTF-8', '--release', '8',
    '-classpath', $androidJar,
    '-d', (Join-Path $build 'classes')
) + $sources)

# 3. Dex.
$classes = @(Get-ChildItem (Join-Path $build 'classes') -Recurse -Filter *.class | ForEach-Object FullName)
New-Item -ItemType Directory -Force (Join-Path $build 'dex') | Out-Null
Invoke-Tool (Join-Path $bt 'd8.bat') (@(
    '--min-api', '26', '--lib', $androidJar,
    '--output', (Join-Path $build 'dex')
) + $classes)

# 4. Put classes.dex into the resource APK.
$unsigned = Join-Path $build 'unsigned.apk'
Copy-Item (Join-Path $build 'base.apk') $unsigned
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsigned, 'Update')
try {
    [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, (Join-Path $build 'dex\classes.dex'), 'classes.dex',
        [System.IO.Compression.CompressionLevel]::Optimal)
    # aapt2 -A writes backslash entry names on Windows, which AssetManager
    # cannot open, so package assets explicitly with forward slashes.
    $assetDir = Join-Path $main 'assets'
    if (Test-Path $assetDir) {
        Get-ChildItem $assetDir -Recurse -File | ForEach-Object {
            $relative = $_.FullName.Substring($assetDir.Length + 1).Replace('\', '/')
            [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip, $_.FullName, "assets/$relative",
                [System.IO.Compression.CompressionLevel]::Optimal)
        }
    }
} finally {
    $zip.Dispose()
}

# 5. Align, then sign.
Invoke-Tool (Join-Path $bt 'zipalign.exe') @('-p', '-f', '4', $unsigned, (Join-Path $build 'aligned.apk'))

New-Item -ItemType Directory -Force (Split-Path $keystore) | Out-Null
if (-not (Test-Path $keystore)) {
    Invoke-Tool 'keytool' @(
        '-genkeypair', '-keystore', $keystore, '-storepass', $storePass, '-keypass', $storePass,
        '-alias', 'wolsched', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
        '-dname', 'CN=WOL Scheduler, O=Local, C=CN'
    )
}
Invoke-Tool (Join-Path $bt 'apksigner.bat') @(
    'sign', '--ks', $keystore, '--ks-pass', "pass:$storePass", '--key-pass', "pass:$storePass",
    '--out', $apk, (Join-Path $build 'aligned.apk')
)
Invoke-Tool (Join-Path $bt 'apksigner.bat') @('verify', '--print-certs', $apk)

Write-Host ""
Write-Host "APK: $apk ($([math]::Round((Get-Item $apk).Length / 1KB, 1)) KiB)"
