$ErrorActionPreference = "Stop"

if (-not (Test-Path "app/src/privileged")) {
    Write-Error "app/src/privileged does not exist."
}

if (Test-Path "privileged.tar.gz") { Remove-Item "privileged.tar.gz" -Force }
if (Test-Path "privileged.tar.gz.gpg") { Remove-Item "privileged.tar.gz.gpg" -Force }

tar -czf privileged.tar.gz app/src/privileged
& "C:\Program Files\Git\usr\bin\gpg.exe" --symmetric --cipher-algo AES256 -o privileged.tar.gz.gpg privileged.tar.gz
Remove-Item "privileged.tar.gz" -Force

git add privileged.tar.gz.gpg
Write-Host "Encrypted and staged privileged.tar.gz.gpg" -ForegroundColor Green
