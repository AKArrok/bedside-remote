param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$BuildTools = "36.0.0",
    [switch]$Preview,
    [switch]$Release,
    [string]$Keystore
)
$ErrorActionPreference = "Stop"
$tools = Join-Path $Sdk "build-tools\$BuildTools"
$platform = Join-Path $Sdk 'platforms\android-36\android.jar'
$java = Join-Path $Jdk 'bin\java.exe'
$build = Join-Path $PSScriptRoot 'build'
$stage = Join-Path $build ([guid]::NewGuid().ToString('N'))
$classes = Join-Path $stage 'classes'
$key = Join-Path $build 'local-debug.jks'
$apk = Join-Path $build 'Bedside-debug.apk'
$password = 'pass:android'
if ($Preview -and $Release) { throw "Preview builds use the local debug signature" }
if ($Preview) { $apk = Join-Path $build 'Bedside-preview.apk' }
if ($Release) {
    if (!$Keystore -or !$env:BEDSIDE_STORE_PASSWORD) {
        throw "Release requires -Keystore and BEDSIDE_STORE_PASSWORD"
    }
    $key = (Resolve-Path -LiteralPath $Keystore).Path
    $password = 'env:BEDSIDE_STORE_PASSWORD'
    $apk = Join-Path $build 'Bedside-release.apk'
}
function Invoke-BuildStep([string]$program) {
    & $program @args
    if ($LASTEXITCODE -ne 0) { throw "$program failed: $LASTEXITCODE" }
}
New-Item -Path $classes -ItemType Directory -Force | Out-Null
Push-Location $stage
try {
    Invoke-BuildStep "$tools\aapt2.exe" compile --dir ..\..\res -o resources.zip
    $manifest = '..\..\AndroidManifest.xml'
    $linkArgs = @()
    if ($Preview) {
        $linkArgs = @('--rename-manifest-package', 'local.bedside.remote.preview')
        $xml = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'AndroidManifest.xml')).Replace('android:label="Bedside"', 'android:label="Bedside Preview"')
        $manifest = 'AndroidManifest.xml'
        [IO.File]::WriteAllText((Join-Path $stage $manifest), $xml)
    }
    Invoke-BuildStep "$tools\aapt2.exe" link -I $platform --manifest $manifest @linkArgs --java . -o app.apk resources.zip
    $sources = Get-ChildItem "$PSScriptRoot\src" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
    Invoke-BuildStep "$Jdk\bin\javac.exe" -encoding UTF-8 --release 8 -classpath $platform -d $classes @sources 'local\bedside\remote\R.java'
    Invoke-BuildStep "$Jdk\bin\jar.exe" cf classes.jar -C $classes .
    Invoke-BuildStep $java -cp "$tools\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $platform --output . classes.jar
    Invoke-BuildStep "$Jdk\bin\jar.exe" uf app.apk classes.dex
    Invoke-BuildStep "$tools\zipalign.exe" -f 4 app.apk aligned.apk
    if (!$Release -and !(Test-Path -LiteralPath $key)) {
        Invoke-BuildStep "$Jdk\bin\keytool.exe" -genkeypair -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 3650 -keystore $key -storepass android -keypass android -dname "CN=Bedside Local Debug"
    }
    Invoke-BuildStep $java -jar "$tools\lib\apksigner.jar" sign --ks $key --ks-pass $password --out $apk aligned.apk
    Invoke-BuildStep $java -jar "$tools\lib\apksigner.jar" verify --verbose $apk
    Write-Output $apk
} finally { Pop-Location }
