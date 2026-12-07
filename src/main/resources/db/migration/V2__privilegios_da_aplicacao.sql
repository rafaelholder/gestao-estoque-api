-- A aplicação conecta como estoque_app, que NÃO é dona de nada. As migrações rodam como estoque_owner.
-- Consequência: mesmo com uma injeção de SQL, a aplicação não cria tabela, não apaga histórico e
-- não lê o histórico de migrações. Os papéis são criados em docker/postgres/papeis.sql.

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'estoque_app') THEN
        RAISE EXCEPTION 'O papel estoque_app não existe. Rode docker/postgres/papeis.sql antes das migrações.';
    END IF;
END
$$;

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO estoque_app;

-- Cadastros que a API só lê.
GRANT SELECT ON deposito, usuario_deposito TO estoque_app;

-- Cadastro com lock otimista e tabelas de estado (SELECT ... FOR UPDATE exige UPDATE).
GRANT SELECT, INSERT, UPDATE ON produto, saldo, reserva, ajuste, outbox TO estoque_app;

-- Somente inclusão: histórico, auditoria, lotes e inbox. Sem UPDATE e sem DELETE.
GRANT SELECT, INSERT ON lote, movimentacao, auditoria, reserva_item, evento_processado TO estoque_app;

-- Idempotência é a única tabela com limpeza (chaves antigas).
GRANT SELECT, INSERT, UPDATE, DELETE ON idempotencia TO estoque_app;

-- Tabelas futuras NÃO recebem privilégio automático: cada migração concede o que precisa.
