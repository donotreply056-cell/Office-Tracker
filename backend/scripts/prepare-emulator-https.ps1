$ErrorActionPreference = 'Stop'

$backendDirectory = Split-Path -Parent $PSScriptRoot
$certificateDirectory = Join-Path $backendDirectory '.dev-certs'
$rawResourceDirectory = Join-Path $backendDirectory '..\android-app\app\src\debug\res\raw'

$opensslCommand = Get-Command openssl.exe -ErrorAction SilentlyContinue
if ($opensslCommand) {
    $opensslPath = $opensslCommand.Source
} else {
    $opensslPath = Join-Path $env:ProgramFiles 'Git\usr\bin\openssl.exe'
    if (-not (Test-Path -LiteralPath $opensslPath)) {
        throw 'OpenSSL was not found. Install Git for Windows or OpenSSL.'
    }
}

New-Item -ItemType Directory -Force -Path $certificateDirectory | Out-Null
New-Item -ItemType Directory -Force -Path $rawResourceDirectory | Out-Null

$caKey = Join-Path $certificateDirectory 'emulator-ca.key.pem'
$caCertificate = Join-Path $certificateDirectory 'emulator-ca.crt.pem'
$serverKey = Join-Path $certificateDirectory 'emulator-server.key.pem'
$serverRequest = Join-Path $certificateDirectory 'emulator-server.csr.pem'
$serverCertificate = Join-Path $certificateDirectory 'emulator-server.crt.pem'
$serverExtensions = Join-Path $certificateDirectory 'emulator-server.ext'
$androidCa = Join-Path $rawResourceDirectory 'officetrack_emulator_ca.crt'

function Invoke-OpenSsl {
    & $opensslPath @args
    if ($LASTEXITCODE -ne 0) {
        throw "OpenSSL failed with exit code $LASTEXITCODE."
    }
}

Invoke-OpenSsl genrsa -out $caKey 3072
Invoke-OpenSsl req -x509 -new -key $caKey -sha256 -days 3650 `
    -out $caCertificate `
    -subj '/CN=OfficeTrack Emulator Development CA' `
    -addext 'basicConstraints=critical,CA:TRUE,pathlen:0' `
    -addext 'keyUsage=critical,keyCertSign,cRLSign' `
    -addext 'subjectKeyIdentifier=hash'

Invoke-OpenSsl genrsa -out $serverKey 2048
Invoke-OpenSsl req -new -key $serverKey -out $serverRequest -subj '/CN=localhost'

@'
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=@alt_names

[alt_names]
DNS.1=localhost
IP.1=127.0.0.1
IP.2=10.0.2.2
'@ | Set-Content -LiteralPath $serverExtensions -Encoding ascii

Invoke-OpenSsl x509 -req -in $serverRequest `
    -CA $caCertificate -CAkey $caKey -CAcreateserial `
    -out $serverCertificate -days 825 -sha256 -extfile $serverExtensions
Invoke-OpenSsl verify -CAfile $caCertificate $serverCertificate
Invoke-OpenSsl x509 -in $serverCertificate -noout -checkhost localhost

Copy-Item -LiteralPath $caCertificate -Destination $androidCa -Force
Write-Output 'Emulator HTTPS certificates are ready.'
Write-Output "Private keys remain under $certificateDirectory (git-ignored)."
Write-Output "Android debug trust certificate: $androidCa"
