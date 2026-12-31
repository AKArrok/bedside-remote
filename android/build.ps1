param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$BuildTools = "36.0.0",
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
    Invoke-BuildStep "$tools\aapt2.exe" compile --dir "$PSScriptRoot\res" -o resources.zip
    Invoke-BuildStep "$tools\aapt2.exe" link -I $platform --manifest "$PSScriptRoot\AndroidManifest.xml" --java . -o app.apk resources.zip
    $sources = Get-ChildItem "$PSScriptRoot\src" -Filter '*.java' | Select-Object -ExpandProperty FullName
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
