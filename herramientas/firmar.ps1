# Compila la app, la firma con tu clave y, con -Instalar, la pone en el móvil.
# La contraseña la escribes tú con el teclado: no se guarda en ningún archivo ni pasa por Gradle.
param([switch]$Instalar)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot
$android = Join-Path $env:USERPROFILE 'Android'
$env:JAVA_HOME = Join-Path $android 'jdk'
$clave = Join-Path $env:USERPROFILE 'Claves\radar-tensiones.jks'
$sinFirmar = Join-Path $raiz 'app\build\outputs\apk\release\app-release.apk'
$final = Join-Path $raiz 'entrega\radar-de-tensiones.apk'

if (-not (Test-Path $clave)) {
    New-Item -ItemType Directory -Force (Split-Path $clave) | Out-Null
    Write-Host "`nCreo tu clave de firma. Elige una contraseña de 6 caracteres o más y apúntala: no se puede recuperar.`n"
    & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $clave -storetype PKCS12 -alias radar -keyalg RSA -keysize 4096 -validity 20000 -dname 'CN=Radar de tensiones'
    if ($LASTEXITCODE -ne 0) { throw 'No se ha creado la clave.' }
}
Push-Location $raiz
try { & .\gradlew.bat :app:assembleRelease -q; if ($LASTEXITCODE -ne 0) { throw 'La compilación ha fallado.' } } finally { Pop-Location }

New-Item -ItemType Directory -Force (Split-Path $final) | Out-Null
Write-Host "`nEscribe la contraseña de tu clave para firmar.`n"
$firmador = Join-Path $android 'Sdk\build-tools\37.0.0\apksigner.bat'
& $firmador sign --ks $clave --ks-key-alias radar --out $final $sinFirmar
if ($LASTEXITCODE -ne 0) { throw 'No se ha firmado.' }
& $firmador verify $final
if ($LASTEXITCODE -ne 0) { throw 'La firma no es válida.' }
Write-Host "`nFirmada: $final"
Write-Host "Guarda una copia de $clave fuera de este PC."

if ($Instalar) {
    $ErrorActionPreference = 'Continue' # adb escribe sus fallos como errores y cortaría el aviso de abajo
    $salida = & "$android\Sdk\platform-tools\adb.exe" -d install --user 0 -r $final 2>&1 | Out-String
    Write-Host $salida
    if ($salida -match 'UPDATE_INCOMPATIBLE') {
        Write-Host 'El móvil tiene una versión con otra firma. Desinstálala una vez, también del Espacio privado si lo usas, y repite. No pierdes nada: los datos se vuelven a descargar.'
    }
}
