# 0005: Emissor público validado, chaves pelo endereço interno

**Situação:** aceita.

## Contexto

No Docker Compose, o navegador e os scripts falam com o Keycloak em `http://localhost:8180`, e o
token sai com `iss = http://localhost:8180/realms/estoque`. Dentro da rede do Compose, a API só
alcança o Keycloak como `http://keycloak:8080`. Se a API usar o *issuer-uri* para descobrir tudo,
ou ela não alcança `localhost:8180`, ou valida um `iss` que nenhum token tem.

## Decisão

- Keycloak com `KC_HOSTNAME=http://localhost:8180` (o emissor é sempre o público) e
  `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true` (aceita chamadas internas por `keycloak:8080`).
- A API valida `iss` igual a `OIDC_ISSUER` (público) e busca as chaves em `OIDC_JWK_SET_URI` (interno).
- A API também exige `estoque-api` na audiência (`aud`): um token do mesmo Keycloak emitido para
  outro sistema é recusado. Os clientes do realm têm um *audience mapper* para isso.

## Consequências

- `KeycloakPontaAPontaTest` usa o mesmo realm do Compose com tokens reais e cobre: token válido,
  token adulterado (assinatura), token de outro emissor e sem a audiência, senha errada.
- Em produção, com TLS e um único nome público, as duas variáveis apontam para o mesmo host.
