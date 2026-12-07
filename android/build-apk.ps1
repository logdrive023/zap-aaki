# Monta o APK direto com as ferramentas do Android SDK (aapt2 + javac + d8 + apksigner),
# sem Gradle. Uso:  powershell -File android\build-apk.ps1
# Resultado: site\zapaaki.apk (o link de download da landing aponta para ele).
$ErrorActionPreference = "Stop"
$raiz = Split-Path -Parent $PSScriptRoot
$and = $PSScriptRoot
$sdk = $env:ANDROID_HOME
if (-not $sdk) {
  $prop = Get-Content "$and\local.properties" -ErrorAction SilentlyContinue | Where-Object { $_ -match '^sdk.dir=' }
  if ($prop) { $sdk = ($prop -replace '^sdk.dir=', '') -replace '\\:', ':' -replace '\\\\', '\' }
  else { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
}
$bt = Get-ChildItem "$sdk\build-tools" | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
$jar = "$sdk\platforms\android-36\android.jar"
$out = "$and\build-manual"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$out\res", "$out\gen", "$out\classes", "$out\assets\web" | Out-Null

# o editor é o mesmo do site
Copy-Item "$raiz\site\app.html", "$raiz\site\icon.svg" "$out\assets\web\"

$main = "$and\app\src\main"
# o manifesto segue o padrão do Gradle (sem "package"); aqui o aapt2 precisa dele
(Get-Content "$main\AndroidManifest.xml" -Raw -Encoding UTF8) -replace '<manifest ', '<manifest package="br.com.aaki.zap" ' |
  Set-Content "$out\AndroidManifest.xml" -Encoding UTF8
& "$bt\aapt2.exe" compile --dir "$main\res" -o "$out\res\res.zip"; if ($LASTEXITCODE) { throw "aapt2 compile" }
& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest "$out\AndroidManifest.xml" `
  --min-sdk-version 26 --target-sdk-version 36 --version-code 1 --version-name 1.0.0 `
  --java "$out\gen" "$out\res\res.zip"
if ($LASTEXITCODE) { throw "aapt2 link" }

$fontes = @(Get-ChildItem "$main\java", "$out\gen" -Recurse -Filter *.java | ForEach-Object FullName)
& javac -encoding UTF-8 --release 17 -nowarn -classpath $jar -d "$out\classes" @fontes
if ($LASTEXITCODE) { throw "javac" }

$classes = @(Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName)
& "$bt\d8.bat" --release --min-api 26 --lib $jar --output $out @classes
if ($LASTEXITCODE) { throw "d8" }

Push-Location $out
& jar uf base.apk classes.dex assets
Pop-Location
if ($LASTEXITCODE) { throw "jar" }

& "$bt\zipalign.exe" -f -p 4 "$out\base.apk" "$out\alinhado.apk"; if ($LASTEXITCODE) { throw "zipalign" }

# Chave de teste do PC (a mesma do Android Studio). Para a Play Store, use uma chave própria.
$ks = "$env:USERPROFILE\.android\debug.keystore"
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey `
  --out "$raiz\site\zapaaki.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw "apksigner" }
Remove-Item "$raiz\site\zapaaki.apk.idsig" -ErrorAction SilentlyContinue
Get-Item "$raiz\site\zapaaki.apk" | Select-Object Name, Length

