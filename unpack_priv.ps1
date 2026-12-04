$ErrorActionPreference = "Stop"

if (-not (Test-Path "privileged.tar.gz.gpg")) {
    Write-Error "privileged.tar.gz.gpg not found."
}

if (Test-Path "privileged.tar.gz") { Remove-Item "privileged.tar.gz" -Force }

& "C:\Program Files\Git\usr\bin\gpg.exe" --decrypt -o privileged.tar.gz privileged.tar.gz.gpg
tar -xzf privileged.tar.gz
Remove-Item "privileged.tar.gz" -Force

Write-Host "Restored app/src/privileged/" -ForegroundColor Green
