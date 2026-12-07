<#
.SYNOPSIS
  Pede um token de acesso ao Keycloak local para um usuário de teste e o escreve na saída.
.EXAMPLE
  $t = ./scripts/token.ps1 -Usuario gestor
  Invoke-RestMethod http://localhost:8080/api/v1/depositos -Headers @{ Authorization = "Bearer $t" }
.NOTES
  Usa o cliente estoque-cli-dev (password grant), que só existe no realm de desenvolvimento.
  A senha vem do .env gerado localmente; nunca use este fluxo com usuários reais.
#>
param(
  [ValidateSet('operador', 'gestor', 'gestor2', 'auditor')]
  [string]$Usuario = 'operador',
  [string]$Keycloak = 'http://localhost:8180'
)
$ErrorActionPreference = 'Stop'
$env = Join-Path (Split-Path -Parent $PSScriptRoot) '.env'
if (-not (Test-Path $env)) { throw '.env não encontrado. Rode scripts/gerar-env.ps1 primeiro.' }
$chave = "KC_SENHA_$($Usuario.ToUpper())"
$linha = Get-Content $env | Where-Object { $_ -like "$chave=*" } | Select-Object -First 1
if (-not $linha) { throw "$chave não está no .env." }
$resposta = Invoke-RestMethod -Method Post -Uri "$Keycloak/realms/estoque/protocol/openid-connect/token" `
  -ContentType 'application/x-www-form-urlencoded' `
  -Body @{ grant_type = 'password'; client_id = 'estoque-cli-dev'; username = $Usuario; password = $linha.Substring($chave.Length + 1) }
$resposta.access_token
