# Builds screen.apk. Run on G7: powershell -File screen\build.ps1
$ErrorActionPreference = 'Stop'
$sdk = 'D:\Tools\android-sdk'; $bt = "$sdk\build-tools\35.0.0"; $jar = "$sdk\platforms\android-35\android.jar"
$env:JAVA_HOME = (Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Filter 'jdk-21*' | Select-Object -First 1).FullName
$here = $PSScriptRoot; $out = Join-Path $here 'build'
Remove-Item "$out\screen.apk*", "$out\classes" -Recurse -Force -ErrorAction SilentlyContinue # aapt2 will not write over a signed one
New-Item -ItemType Directory -Force "$out\gen", "$out\classes" | Out-Null
function Must($what) { if ($LASTEXITCODE) { throw "$what failed" } }
& "$bt\aapt2.exe" compile --dir "$here\res" -o "$out\res.zip"; Must 'aapt2 compile'
& "$bt\aapt2.exe" link -o "$out\screen.apk" --manifest "$here\AndroidManifest.xml" -I $jar --java "$out\gen" --min-sdk-version 21 --target-sdk-version 28 "$out\res.zip"; Must 'aapt2 link'
$src = Get-ChildItem "$here\src", "$out\gen" -Recurse -Filter *.java | ForEach-Object FullName
$ErrorActionPreference = 'Continue'
& "$env:JAVA_HOME\bin\javac.exe" -nowarn -source 1.8 -target 1.8 -classpath $jar -d "$out\classes" $src 2>&1 | ForEach-Object { "$_" }; Must 'javac'
$cls = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
& "$bt\d8.bat" --min-api 21 --output $out --lib $jar $cls; Must 'd8'
Push-Location $out; & "$bt\aapt.exe" add screen.apk classes.dex; Pop-Location; Must 'aapt add'
$ks = 'D:\Tools\greg-kiosk-signing\debug.keystore'
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --min-sdk-version 21 "$out\screen.apk"; Must 'sign'
Get-Item "$out\screen.apk" | Select-Object FullName, Length
