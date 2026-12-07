#!/usr/bin/env bash
# Teste de fumaça contra o Docker Compose em execução (usado no CI; precisa de curl e jq).
# Mesmos passos do smoke.ps1. Sai com código 1 na primeira falha.
set -euo pipefail
API=${API:-http://localhost:8080}
KC=${KC:-http://localhost:8180}
MAILPIT=${MAILPIT:-http://localhost:8025}
raiz=$(cd "$(dirname "$0")/.." && pwd)

senha() { grep -E "^KC_SENHA_$1=" "$raiz/.env" | cut -d= -f2-; }
token() {
  curl -fsS "$KC/realms/estoque/protocol/openid-connect/token" \
    --data-urlencode grant_type=password --data-urlencode client_id=estoque-cli-dev \
    --data-urlencode "username=$1" --data-urlencode "password=$(senha "${1^^}")" | jq -r .access_token
}
OPERADOR=$(token operador)
GESTOR=$(token gestor)

# api <token> <método> <caminho> [corpo] -> imprime "status<TAB>corpo"
api() {
  local args=(-sS -o /tmp/smoke-corpo -w '%{http_code}' -X "$2" -H "Authorization: Bearer $1")
  if [[ "$2" == POST ]]; then args+=(-H "Idempotency-Key: $(cat /proc/sys/kernel/random/uuid)"); fi
  if [[ $# -ge 4 ]]; then args+=(-H 'Content-Type: application/json' -d "$4"); fi
  local st; st=$(curl "${args[@]}" "$API$3")
  printf '%s\t%s' "$st" "$(cat /tmp/smoke-corpo)"
}
confirmar() { if eval "$2"; then echo "OK: $1"; else echo "FALHOU: $1"; exit 1; fi; }
status() { cut -f1 <<<"$1"; }
corpo() { cut -f2- <<<"$1"; }

deps=$(corpo "$(api "$OPERADOR" GET /api/v1/depositos)")
CD=$(jq -r '.[] | select(.codigo=="CD-RECIFE") | .id' <<<"$deps")
LOJA=$(jq -r '.[] | select(.codigo=="LOJA-BOAV") | .id' <<<"$deps")
confirmar 'operador vê os depósitos vinculados (seed)' '[[ -n "$CD" && -n "$LOJA" ]] && ! grep -q LOJA-OLIN <<<"$deps"'

SKU="SMOKE-$RANDOM$RANDOM"
r=$(api "$GESTOR" POST /api/v1/produtos "{\"sku\":\"$SKU\",\"nome\":\"Produto do teste de fumaça\",\"unidadeMedida\":\"UN\",\"pontoReposicao\":10,\"controlaValidade\":false}")
confirmar 'gestor cadastra produto (201)' '[[ $(status "$r") == 201 ]]'
PRODUTO=$(corpo "$r" | jq -r .id)

r=$(api "$OPERADOR" POST "/api/v1/depositos/$CD/entradas" "{\"produtoId\":\"$PRODUTO\",\"lote\":\"SMOKE1\",\"quantidade\":12}")
confirmar 'entrada de 12 no CD (201)' '[[ $(status "$r") == 201 ]]'
r=$(api "$OPERADOR" POST "/api/v1/depositos/$CD/saidas" "{\"produtoId\":\"$PRODUTO\",\"quantidade\":50}")
confirmar 'saída maior que o saldo: 422 em pt-BR (RN-01)' '[[ $(status "$r") == 422 ]] && corpo "$r" | jq -e ".detail | startswith(\"Saldo disponível 12\")" >/dev/null'
r=$(api "$OPERADOR" POST "/api/v1/depositos/$CD/saidas" "{\"produtoId\":\"$PRODUTO\",\"quantidade\":5}")
confirmar 'saída de 5 (201)' '[[ $(status "$r") == 201 ]]'
r=$(api "$OPERADOR" POST /api/v1/transferencias "{\"origemId\":\"$CD\",\"destinoId\":\"$LOJA\",\"produtoId\":\"$PRODUTO\",\"quantidade\":2}")
confirmar 'transferência de 2 para a loja (201)' '[[ $(status "$r") == 201 ]]'
r=$(api "$OPERADOR" GET "/api/v1/depositos/$LOJA/saldos")
confirmar 'saldo da loja mostra as 2 unidades' '[[ $(corpo "$r" | jq "[.[] | select(.produtoId==\"$PRODUTO\") | .disponivel] | add") == 2 ]]'

r=$(api "$OPERADOR" POST "/api/v1/depositos/$CD/ajustes" "{\"produtoId\":\"$PRODUTO\",\"loteId\":\"$PRODUTO\",\"delta\":1,\"motivo\":\"Contagem do smoke test\"}")
confirmar 'operador não ajusta estoque (403)' '[[ $(status "$r") == 403 ]]'
OLINDA=$(corpo "$(api "$GESTOR" GET /api/v1/depositos)" | jq -r '.[] | select(.codigo=="LOJA-OLIN") | .id')
r=$(api "$OPERADOR" GET "/api/v1/depositos/$OLINDA/saldos")
confirmar 'operador não vê depósito sem vínculo (404, BOLA)' '[[ $(status "$r") == 404 ]]'
confirmar 'sem token: 401' '[[ $(curl -s -o /dev/null -w "%{http_code}" "$API/api/v1/depositos") == 401 ]]'

for _ in $(seq 30); do
  n=$(curl -fsS -G "$MAILPIT/api/v1/search" --data-urlencode "query=subject:$SKU" | jq .messages_count)
  [[ "$n" -ge 1 ]] && break
  sleep 1
done
confirmar 'e-mail de reposição chegou ao Mailpit (RN-07)' '[[ "$n" -ge 1 ]]'
echo 'Smoke test concluído.'
