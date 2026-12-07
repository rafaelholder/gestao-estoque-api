-- Mede os planos das consultas principais (docs/arquitetura.md). Nada fica gravado: tudo roda
-- numa transação desfeita no fim. Uso, com o Compose de pé:
--   docker compose exec -T postgres psql -U postgres -d estoque -q < scripts/explain.sql
\pset pager off
BEGIN;
-- Volume sintético temporário (desfeito no ROLLBACK): 100 mil produtos, 300 mil movimentações
-- e 20 mil saldos num depósito.
INSERT INTO produto (id, sku, nome, unidade_medida)
SELECT uuidv7(), 'X-' || lpad(g::text, 7, '0'), 'Item sintético ' || md5(g::text), 'UN'
  FROM generate_series(1, 100000) g;
INSERT INTO lote (id, produto_id, codigo)
SELECT uuidv7(), id, 'LX' FROM produto WHERE sku LIKE 'X-%' AND sku <= 'X-0020000';
INSERT INTO saldo (id, deposito_id, produto_id, lote_id, quantidade)
SELECT uuidv7(), (SELECT id FROM deposito WHERE codigo = 'CD-RECIFE'), l.produto_id, l.id, 100
  FROM lote l WHERE l.codigo = 'LX';
INSERT INTO movimentacao (id, operacao_id, tipo, sinal, deposito_id, produto_id, lote_id, quantidade, usuario_id)
SELECT uuidv7(), uuidv7(), 'ENTRADA', 1, s.deposito_id, s.produto_id, s.lote_id, 1, 'explain'
  FROM saldo s CROSS JOIN generate_series(1, 15) WHERE s.lote_id IN (SELECT id FROM lote WHERE codigo = 'LX');
ANALYZE produto; ANALYZE lote; ANALYZE saldo; ANALYZE movimentacao;
SET plan_cache_mode = force_generic_plan;
SELECT id AS cd FROM deposito WHERE codigo = 'CD-RECIFE' \gset
SELECT id AS prod FROM produto WHERE sku = 'X-0012345' \gset

PREPARE historico1(uuid, int) AS
SELECT m.id, m.operacao_id, m.tipo, m.sinal, m.deposito_id, m.produto_id, p.sku,
       m.lote_id, l.codigo AS lote, m.quantidade, m.estorno_de, m.referencia, m.motivo,
       m.usuario_id, m.criado_em
  FROM movimentacao m JOIN produto p ON p.id = m.produto_id JOIN lote l ON l.id = m.lote_id
 WHERE m.deposito_id = $1
 ORDER BY m.id DESC LIMIT $2;
PREPARE historico(uuid, uuid, uuid, int) AS
SELECT m.id, m.operacao_id, m.tipo, m.sinal, m.deposito_id, m.produto_id, p.sku,
       m.lote_id, l.codigo AS lote, m.quantidade, m.estorno_de, m.referencia, m.motivo,
       m.usuario_id, m.criado_em
  FROM movimentacao m JOIN produto p ON p.id = m.produto_id JOIN lote l ON l.id = m.lote_id
 WHERE m.deposito_id = $1 AND m.id < $3
 ORDER BY m.id DESC LIMIT $4;
\echo '=== 1. Histórico do depósito, primeira página de 50 (keyset) ==='
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF, SUMMARY ON) EXECUTE historico1(:'cd', 50);
\echo '=== 2. Histórico, página seguinte a partir de um cursor no meio ==='
SELECT id AS cursor FROM movimentacao WHERE usuario_id = 'explain' ORDER BY id LIMIT 1 OFFSET 150000 \gset
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF, SUMMARY ON) EXECUTE historico(:'cd', NULL, :'cursor', 50);

\echo '=== 3. Saldos de um produto no depósito ==='
PREPARE saldos(uuid, uuid) AS
SELECT s.id AS saldo_id, s.produto_id, p.sku, s.lote_id, l.codigo AS lote, l.validade,
       s.quantidade, s.reservado, s.quantidade - s.reservado AS disponivel
  FROM saldo s JOIN produto p ON p.id = s.produto_id JOIN lote l ON l.id = s.lote_id
 WHERE s.deposito_id = $1 AND s.produto_id = $2 AND s.quantidade > 0
 ORDER BY p.sku, l.validade NULLS LAST, l.codigo;
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF, SUMMARY ON) EXECUTE saldos(:'cd', :'prod');

\echo '=== 4. Busca de produto por trecho do nome ou do SKU (trigram) ==='
SET plan_cache_mode = auto;
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF, SUMMARY ON)
SELECT id, sku, nome FROM produto WHERE nome ILIKE '%caf%' OR sku ILIKE '%caf%' ORDER BY sku LIMIT 21;

\echo '=== 5. Trava FEFO dos saldos de um produto (FOR UPDATE, ordem por id) ==='
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON)
SELECT s.id FROM saldo s WHERE s.deposito_id = :'cd'
   AND s.produto_id = :'prod' ORDER BY s.id FOR UPDATE;
ROLLBACK;
