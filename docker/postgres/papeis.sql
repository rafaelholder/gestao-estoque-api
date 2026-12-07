-- Papéis do banco. Roda uma vez, como superusuário, antes das migrações.
-- Variáveis (psql -v): senha_owner, senha_app, banco.
--   estoque_owner: dono do schema; só o Flyway usa.
--   estoque_app:   a API; sem DDL, sem superusuário, com limites de tempo por sessão.

CREATE ROLE estoque_owner LOGIN PASSWORD :'senha_owner' NOSUPERUSER NOCREATEDB NOCREATEROLE;
CREATE ROLE estoque_app LOGIN PASSWORD :'senha_app' NOSUPERUSER NOCREATEDB NOCREATEROLE;

-- Nenhuma consulta da API deve passar disso; uma trava esperada por mais de 2 s vira erro rápido
-- (melhor que fila crescendo), e transação esquecida aberta é encerrada.
ALTER ROLE estoque_app SET statement_timeout = '5s';
ALTER ROLE estoque_app SET lock_timeout = '2s';
ALTER ROLE estoque_app SET idle_in_transaction_session_timeout = '30s';

ALTER DATABASE :"banco" OWNER TO estoque_owner;
REVOKE ALL ON DATABASE :"banco" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"banco" TO estoque_app;
ALTER SCHEMA public OWNER TO estoque_owner;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
