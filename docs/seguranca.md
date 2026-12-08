# Segurança

Modelo de ameaças curto (STRIDE) e cada controle com a ameaça que mitiga, a referência e o teste
que o prova. Referências: OWASP API Security Top 10 2023 (API1 a API10), OWASP ASVS 5.0 (V*),
CWE e LGPD.

## Ativos e fronteiras

- **Ativos:** saldo e histórico de estoque (integridade), trilha de auditoria (não repúdio),
  credenciais dos serviços, disponibilidade da API.
- **Atores:** operador, gestor, auditor (pessoas autenticadas no Keycloak); integrações; atacante
  externo sem conta; usuário legítimo agindo fora do seu escopo.
- **Fronteiras:** navegador ou cliente para a API (HTTP com Bearer), API para Postgres, API para
  RabbitMQ, API para Keycloak (JWKS). Só a API, o Keycloak e os painéis de RabbitMQ e Mailpit são
  publicados no host, e sempre em `127.0.0.1`.

## STRIDE

| Ameaça | Exemplo | Controles |
|---|---|---|
| **S**poofing | Token forjado ou de outro sistema | JWT validado por assinatura (JWKS), `iss`, `exp` e `aud = estoque-api`; tokens de 5 minutos; brute force protection no realm |
| **T**ampering | Alterar ou apagar histórico; mudar campo que não deveria (`sinal`, `usuarioId`) | Gatilhos de imutabilidade; `estoque_app` sem `DELETE` nem DDL; corpo com campo desconhecido é recusado; o usuário vem do token, nunca do corpo |
| **R**epudiation | "Não fui eu que ajustei" | Auditoria append-only com usuário (id do token), ação, antes e depois e `correlationId`; ajuste grande exige segundo gestor |
| **I**nformation disclosure | Ver estoque de outro depósito; erro com stack trace | Vínculo usuário-depósito checado em todo acesso, 404 fora do escopo; problem+json sem detalhe interno; actuator em porta separada |
| **D**enial of service | Rajada de requisições; consulta cara; transação presa | Bucket4j por usuário; paginação com limite máximo; `statement_timeout`, `lock_timeout` e `idle_in_transaction_session_timeout` |
| **E**levation of privilege | Operador ajustando estoque; usuário sem papel | `@PreAuthorize` por rota; deny by default no `SecurityFilterChain`; matriz rota x papel testada |

## Controles

| Controle | Ameaça | Referência | Teste |
|---|---|---|---|
| Resource server OIDC: assinatura, `iss`, `exp`, `aud` | Token forjado, adulterado ou de outro cliente | API2, V9 (tokens), CWE-287, CWE-347 | `KeycloakPontaAPontaTest` |
| 401 sem explicar o motivo, `WWW-Authenticate: Bearer` | Enumeração de motivo de falha | API2, V6 | `SegurancaTest.tokenMalFormado...` |
| Papéis do realm (`realm_access.roles`) + `@PreAuthorize` | Escalada de privilégio | API5 (BFLA), V8, CWE-285 | `SegurancaTest.papelSemPermissaoRecebe403` (matriz inteira) |
| Deny by default fora de `/api/**`, swagger e health | Rota esquecida exposta | API5, API9, V8 | `SegurancaTest.rotaForaDaApiEhNegadaPorPadrao` |
| Vínculo `usuario_deposito` em todo acesso; 404 fora do escopo | BOLA / IDOR | API1, V8, CWE-639 | `SegurancaTest.api1_bola_*` |
| Segregação de funções no ajuste (outro gestor aprova) | Fraude interna | V8 (regras de negócio), CWE-841 | `AjusteTest.rn05_*` |
| `fail-on-unknown-properties` + records com campos explícitos | Mass assignment | API3, CWE-915 | `SegurancaTest.api3_campoDesconhecidoEhRecusado` |
| Bean Validation com limites (tamanho, padrão, máximo) | Entrada maliciosa ou absurda | API8, V2, CWE-20 | `SegurancaTest.validacao...`, `quantidadeAbsurda...` |
| SQL só com parâmetros; `LIKE` com curingas escapados | Injeção de SQL | V1, CWE-89 | `ProdutoTest.curingasDoLike...` |
| Usuário de banco com privilégio mínimo, sem DDL nem `DELETE` no histórico | Injeção ou bug com efeito destrutivo | V13, CWE-250 | `BancoDeDadosTest` (a aplicação roda como `estoque_app` nos testes) |
| Gatilho de imutabilidade (vale até para o dono) | Adulteração do livro-razão | V7 (logs), CWE-284 | `BancoDeDadosTest.rn04_*` |
| Idempotency-Key por usuário, com hash do corpo | Repetição acidental ou maliciosa de comando | API6, CWE-837 | `IdempotenciaTest`, `ConcorrenciaTest` |
| Bucket4j por usuário, 429 com `Retry-After` | Abuso de recurso | API4, CWE-770 | `LimiteDeRequisicoesTest` |
| Timeouts por sessão no Postgres | Transação presa, consulta cara | API4, CWE-400 | `BancoDeDadosTest.aAplicacaoTemLimitesDeTempoPorSessao` |
| problem+json sem stack trace, `include-stacktrace: never` | Vazamento de detalhe interno | API8, V16, CWE-209 | `SegurancaTest.erroNaoVazaDetalheInterno` |
| `X-Correlation-Id` aceito só se `[A-Za-z0-9-]{8,64}` | Injeção em log | V16, CWE-117 | `SegurancaTest.correlationIdMalFormadoEhTrocado` |
| Cabeçalhos: CSP `default-src 'none'`, `nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store` | Clickjacking, sniffing, cache de dado | V3, API8 | `SegurancaTest.cabecalhosDeSeguranca...` |
| Actuator só `health` e `info`, na porta 8081 não publicada | Exposição de endpoint de gestão | API9, V13 | Compose (porta não publicada) |
| Contêineres: não-root, `read_only`, `cap_drop: ALL`, `no-new-privileges`; portas em `127.0.0.1` | Fuga de contêiner, exposição na rede | CIS Docker Benchmark 4.1, 5.3, 5.12, 5.25 | `docker compose exec app id` (uid 10001) |
| Segredos só no `.env` (fora do Git), gerados aleatoriamente; senhas do realm por variável | Vazamento de credencial | V13, CWE-798, CWE-312 | Gitleaks no pre-commit e no CI (histórico inteiro) com `.gitleaks.toml`; push protection do GitHub |
| Dados sintéticos; logs com id do usuário, nunca nome nem corpo | Exposição de dado pessoal | LGPD art. 6, III e VII; CWE-532 | Seed sintético; revisão |
| Dependências e imagem verificadas no CI (osv-scanner, Trivy, Semgrep, Gitleaks, SBOM) | Componente vulnerável | API10, V14, CWE-1104 | `.github/workflows/seguranca.yml` |

## O que fica de fora (e por quê)

- **TLS:** o Compose é ambiente local. Em produção, TLS termina no balanceador e o HSTS é ligado
  lá; a API não serve HTTP aberto para a internet.
- **Limite de requisições com várias instâncias:** o balde é por instância. Para limite global,
  trocar o Bucket4j em memória pelo backend Postgres ou Redis do próprio Bucket4j.
- **Cliente `estoque-cli-dev` (password grant):** existe só no realm de desenvolvimento, para
  scripts e testes. Em produção, só *authorization code* com PKCE.
- **CSRF:** a API é stateless, só aceita Bearer no cabeçalho e não usa cookie; não há sessão para sequestrar.
