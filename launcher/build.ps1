<#
  Builds Ambient without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
  Needs JDK 17, build-tools 34 and the android-28 platform: ..\scripts\setup-tools.ps1 gets them.
  Output: build\ambient.apk
#>
param(
    [string]$Sdk = '',
    # Keep this key: with a different one, updates do not install over the old version. Created if missing.
    [string]$KeyStore = '',
    [string]$KeyPass = 'ambient'
)
. "$PSScriptRoot\..\scripts\common.ps1"
if (-not $Sdk) { $Sdk = "$(Get-ToolsDir)\sdk" }
if (-not $KeyStore) { $KeyStore = "$(Get-ToolsDir)\ambient.keystore" }
$Here = $PSScriptRoot
$BT   = "$Sdk\android\build-tools\34.0.0"
$Jar  = "$Sdk\android\platforms\android-28\android.jar"
$env:JAVA_HOME = "$Sdk\jdk"
$env:Path = "$Sdk\jdk\bin;$env:Path"

function Step($name, [scriptblock]$cmd) {
    Write-Host "== $name" -ForegroundColor Cyan
    & $cmd
    if ($LASTEXITCODE -ne 0) { Write-Host "FAILED: $name" -ForegroundColor Red; exit 1 }
}

foreach ($p in @("$BT\aapt2.exe", $Jar, "$Sdk\jdk\bin\javac.exe")) {
    if (-not (Test-Path $p)) { Write-Host "Missing $p. Run scripts\setup-tools.ps1" -ForegroundColor Red; exit 1 }
}

$Out = "$Here\build"
if (Test-Path $Out) { Remove-Item -Recurse -Force $Out }
New-Item -ItemType Directory -Force "$Out\gen", "$Out\classes", "$Out\dex" | Out-Null

Step 'resources' { & "$BT\aapt2.exe" compile --dir "$Here\res" -o "$Out\res.zip" }
Step 'link' {
    & "$BT\aapt2.exe" link -I $Jar --manifest "$Here\AndroidManifest.xml" `
        --min-sdk-version 22 --target-sdk-version 28 `
        -A "$Here\assets" --java "$Out\gen" -o "$Out\unsigned.apk" "$Out\res.zip"
}

# relative paths: javac's argument file breaks on spaces and non-ASCII folder names
Push-Location $Here
$src = @(Get-ChildItem -Recurse "$Here\src", "$Out\gen" -Filter *.java | ForEach-Object { '"' + $_.FullName.Substring($Here.Length + 1).Replace('\', '/') + '"' })
$src | Set-Content -Encoding ascii "$Out\sources.txt"
Step 'javac' {
    & "$Sdk\jdk\bin\javac.exe" -source 8 -target 8 -encoding UTF-8 -Xlint:-options -nowarn `
        -bootclasspath "$Jar;$BT\core-lambda-stubs.jar" -d "$Out\classes" '@build/sources.txt'
}
Pop-Location
Step 'jar' { & "$Sdk\jdk\bin\jar.exe" cf "$Out\classes.jar" -C "$Out\classes" . }
Step 'd8' { & "$BT\d8.bat" --release --min-api 22 --lib $Jar --output "$Out\dex" "$Out\classes.jar" }

Push-Location "$Out\dex"
Step 'dex into apk' { & "$BT\aapt.exe" add "$Out\unsigned.apk" classes.dex | Out-Null }
Pop-Location

Step 'zipalign' { & "$BT\zipalign.exe" -f -p 4 "$Out\unsigned.apk" "$Out\aligned.apk" }

if (-not (Test-Path $KeyStore)) {
    Step 'new signing key' {
        & "$Sdk\jdk\bin\keytool.exe" -genkeypair -keystore $KeyStore -storepass $KeyPass -keypass $KeyPass `
            -alias ambient -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Ambient' 2>&1 | Out-Null
    }
    Write-Host "   $KeyStore : back it up, updates need the same key" -ForegroundColor Yellow
}
Step 'sign' {
    & "$BT\apksigner.bat" sign --ks $KeyStore --ks-pass "pass:$KeyPass" --key-pass "pass:$KeyPass" `
        --out "$Out\ambient.apk" "$Out\aligned.apk"
}
$size = [math]::Round((Get-Item "$Out\ambient.apk").Length / 1KB)
Write-Host "OK: $Out\ambient.apk ($size KB)" -ForegroundColor Green
