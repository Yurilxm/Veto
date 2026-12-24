<#
Gera o APK de release assinado do Veto.

Na primeira vez, cria a chave de assinatura em %USERPROFILE%\.veto, fora do repositório.
A senha é pedida aqui no terminal e não é salva em lugar nenhum.

Uso: powershell -ExecutionPolicy Bypass -File scripts\gerar-release.ps1
#>
param([string]$KeyDir = (Join-Path $env:USERPROFILE '.veto'))

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$keystore = Join-Path $KeyDir 'veto-release.keystore'
$properties = Join-Path $KeyDir 'keystore.properties'
$alias = 'veto'

function Read-Secret([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    (New-Object System.Net.NetworkCredential('', $secure)).Password
}

$previousPassword = $env:VETO_STORE_PASSWORD
$previousProperties = $env:VETO_KEYSTORE_PROPERTIES
try {
    $isNew = -not (Test-Path $keystore)
    if (-not $env:VETO_STORE_PASSWORD) {
        if ($isNew) {
            Write-Host 'Primeira vez: vamos criar a chave de assinatura do Veto.'
            Write-Host 'Escolha uma senha forte e guarde em um gerenciador de senhas.'
            $password = Read-Secret 'Senha nova (minimo 6 caracteres)'
            if ($password.Length -lt 6) { throw 'A senha precisa ter pelo menos 6 caracteres.' }
            if ($password -cne (Read-Secret 'Repita a senha')) { throw 'As senhas sao diferentes. Nada foi criado.' }
        } else {
            $password = Read-Secret 'Senha da chave de assinatura'
        }
        $env:VETO_STORE_PASSWORD = $password
    }

    if (-not $env:JAVA_HOME) { throw 'Defina JAVA_HOME com a pasta do JDK 17.' }
    $keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'

    if ($isNew) {
        New-Item -ItemType Directory -Force $KeyDir | Out-Null
        # :env evita que a senha apareca na lista de processos ou no historico
        & $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias $alias -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=Veto' -storepass:env VETO_STORE_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'O keytool nao conseguiu criar a chave.' }
        Write-Host "Chave criada em $keystore"
        Write-Host 'FACA UMA COPIA dela: sem o arquivo e a senha, nao da para atualizar o app instalado.'
    }
    if (-not (Test-Path $properties)) {
        $content = "storeFile=$($keystore -replace '\\', '/')`nkeyAlias=$alias`n"
        [System.IO.File]::WriteAllText($properties, $content)
    }

    $env:VETO_KEYSTORE_PROPERTIES = $properties
    Push-Location $root
    try { & .\gradlew.bat :app:assembleRelease --console=plain } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw 'O build falhou. Se a mensagem citar "keystore password was incorrect", a senha esta errada.' }

    $apk = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
    Write-Host ''
    Write-Host "Pronto: $apk"
} finally {
    $env:VETO_STORE_PASSWORD = $previousPassword
    $env:VETO_KEYSTORE_PROPERTIES = $previousProperties
}
