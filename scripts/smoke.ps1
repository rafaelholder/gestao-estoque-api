<#
.SYNOPSIS
  Teste de fumaça contra o Docker Compose em execução: autenticação real, fluxo principal,
  e-mail de reposição no Mailpit e os controles de acesso. Sai com código 1 na primeira falha.
#>
param([string]$Api = 'http://localhost:8080', [string]$Mailpit = 'http://localhost:8025')
$ErrorActionPreference = 'Stop'
$token = @{}
foreach ($u in 'operador', 'gestor') { $token[$u] = & "$PSScriptRoot/token.ps1" -Usuario $u }

function Invoke-Api([string]$Usuario, [string]$Metodo, [string]$Caminho, $Corpo) {
  $h = @{ Authorization = "Bearer $($token[$Usuario])" }
  if ($Metodo -eq 'POST') { $h['Idempotency-Key'] = [guid]::NewGuid().ToString() }
  $params = @{ Method = $Metodo; Uri = "$Api$Caminho"; Headers = $h; SkipHttpErrorCheck = $true; StatusCodeVariable = 'sc' }
  if ($null -ne $Corpo) { $params.Body = ($Corpo | ConvertTo-Json -Compress); $params.ContentType = 'application/json' }
  $r = Invoke-RestMethod @params
  [pscustomobject]@{ Status = [int]$sc; Corpo = $r }
}
function Confirmar([string]$Descricao, [bool]$Condicao) {
  if (-not $Condicao) { Write-Host "FALHOU: $Descricao"; exit 1 }
  Write-Host "OK: $Descricao"
}

$deps = (Invoke-Api operador GET '/api/v1/depositos').Corpo
$cd = ($deps | Where-Object codigo -eq 'CD-RECIFE').id
$loja = ($deps | Where-Object codigo -eq 'LOJA-BOAV').id
Confirmar 'operador vê os depósitos vinculados (seed)' ($cd -and $loja -and -not ($deps | Where-Object codigo -eq 'LOJA-OLIN'))

$sku = 'SMOKE-' + (Get-Random -Maximum 999999)
$p = Invoke-Api gestor POST '/api/v1/produtos' @{ sku = $sku; nome = 'Produto do teste de fumaça'; unidadeMedida = 'UN'; pontoReposicao = 10; controlaValidade = $false }
Confirmar 'gestor cadastra produto (201)' ($p.Status -eq 201)
$produto = $p.Corpo.id

Confirmar 'entrada de 12 no CD (201)' ((Invoke-Api operador POST "/api/v1/depositos/$cd/entradas" @{ produtoId = $produto; lote = 'SMOKE1'; quantidade = 12 }).Status -eq 201)
$s = Invoke-Api operador POST "/api/v1/depositos/$cd/saidas" @{ produtoId = $produto; quantidade = 50 }
Confirmar 'saída maior que o saldo: 422 em pt-BR (RN-01)' ($s.Status -eq 422 -and $s.Corpo.detail -like 'Saldo disponível 12*')
Confirmar 'saída de 5 (201)' ((Invoke-Api operador POST "/api/v1/depositos/$cd/saidas" @{ produtoId = $produto; quantidade = 5 }).Status -eq 201)
Confirmar 'transferência de 2 para a loja (201)' ((Invoke-Api operador POST '/api/v1/transferencias' @{ origemId = $cd; destinoId = $loja; produtoId = $produto; quantidade = 2 }).Status -eq 201)
$saldos = (Invoke-Api operador GET "/api/v1/depositos/$loja/saldos").Corpo
Confirmar 'saldo da loja mostra as 2 unidades' ((($saldos | Where-Object produtoId -eq $produto).disponivel | Measure-Object -Sum).Sum -eq 2)

Confirmar 'operador não ajusta estoque (403)' ((Invoke-Api operador POST "/api/v1/depositos/$cd/ajustes" @{ produtoId = $produto; loteId = $produto; delta = 1; motivo = 'Contagem do smoke test' }).Status -eq 403)
$olinda = ((Invoke-Api gestor GET '/api/v1/depositos').Corpo | Where-Object codigo -eq 'LOJA-OLIN').id
Confirmar 'operador não vê depósito sem vínculo (404, BOLA)' ((Invoke-Api operador GET "/api/v1/depositos/$olinda/saldos").Status -eq 404)
$semToken = Invoke-WebRequest "$Api/api/v1/depositos" -SkipHttpErrorCheck
Confirmar 'sem token: 401' ($semToken.StatusCode -eq 401)

# RN-07: 12 - 5 - 2 = 5, abaixo do ponto 10 -> evento -> RabbitMQ -> e-mail.
$achou = $false
foreach ($i in 1..30) {
  $busca = Invoke-RestMethod "$Mailpit/api/v1/search?query=$([uri]::EscapeDataString("subject:$sku"))"
  if ($busca.messages_count -ge 1) { $achou = $true; break }
  Start-Sleep -Seconds 1
}
Confirmar 'e-mail de reposição chegou ao Mailpit (RN-07)' $achou
Write-Host 'Smoke test concluído.'
