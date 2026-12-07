<#
.SYNOPSIS
  Cria o .env a partir do .env.example, trocando cada "troque-me" por uma senha aleatória.
.DESCRIPTION
  As senhas valem só para o ambiente local. O .env fica fora do Git (.gitignore).
  Não sobrescreve um .env existente sem -Forcar (trocar as senhas exige recriar os volumes:
  docker compose down -v).
#>
param([switch]$Forcar)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
$destino = Join-Path $raiz '.env'
if ((Test-Path $destino) -and -not $Forcar) {
  Write-Host ".env já existe; nada foi alterado. Use -Forcar para gerar de novo (e depois docker compose down -v)."
  exit 0
}
$alfabeto = [char[]]'abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
function New-SenhaAleatoria([int]$tamanho = 24) {
  $bytes = [System.Security.Cryptography.RandomNumberGenerator]::GetBytes($tamanho)
  -join ($bytes | ForEach-Object { $alfabeto[$_ % $alfabeto.Length] })
}
$linhas = Get-Content (Join-Path $raiz '.env.example') -Encoding utf8 | ForEach-Object {
  if ($_ -match '^([A-Z0-9_]+)=troque-me$') { "$($Matches[1])=$(New-SenhaAleatoria)" } else { $_ }
}
# Sem BOM e com LF: o Docker Compose lê o arquivo do mesmo jeito em qualquer sistema.
[System.IO.File]::WriteAllText($destino, (($linhas -join "`n") + "`n"), [System.Text.UTF8Encoding]::new($false))
Write-Host ".env criado com senhas aleatórias. Próximo passo: docker compose up -d --wait"
