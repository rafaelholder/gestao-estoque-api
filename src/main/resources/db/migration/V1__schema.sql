-- Schema da gestão de estoque.
-- Invariantes de negócio repetidas no banco (defesa em profundidade): mesmo que a aplicação erre,
-- o banco recusa saldo negativo, reserva maior que a quantidade e aprovador igual ao solicitante.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE deposito (
    id          uuid PRIMARY KEY,
    codigo      varchar(20)  NOT NULL UNIQUE,
    nome        varchar(120) NOT NULL,
    ativo       boolean      NOT NULL DEFAULT true,
    criado_em   timestamptz  NOT NULL DEFAULT now()
);

-- Autorização por objeto (OWASP API1): quem pode agir em qual depósito.
CREATE TABLE usuario_deposito (
    usuario_id  varchar(64) NOT NULL,
    deposito_id uuid        NOT NULL REFERENCES deposito (id),
    PRIMARY KEY (usuario_id, deposito_id)
);
CREATE INDEX usuario_deposito_deposito_idx ON usuario_deposito (deposito_id);

CREATE TABLE produto (
    id                uuid PRIMARY KEY,
    sku               varchar(40)  NOT NULL UNIQUE CHECK (sku ~ '^[A-Z0-9][A-Z0-9-]{1,39}$'),
    nome              varchar(160) NOT NULL,
    unidade_medida    varchar(2)   NOT NULL CHECK (unidade_medida IN ('UN', 'G', 'ML')),
    ponto_reposicao   bigint       NOT NULL DEFAULT 0 CHECK (ponto_reposicao >= 0),
    controla_validade boolean      NOT NULL DEFAULT false,
    ativo             boolean      NOT NULL DEFAULT true,
    versao            bigint       NOT NULL DEFAULT 0,
    criado_em         timestamptz  NOT NULL DEFAULT now(),
    atualizado_em     timestamptz  NOT NULL DEFAULT now()
);
-- Busca por trecho do nome sem varrer a tabela (trigram).
CREATE INDEX produto_nome_trgm_idx ON produto USING gin (nome gin_trgm_ops);

CREATE TABLE lote (
    id          uuid PRIMARY KEY,
    produto_id  uuid        NOT NULL REFERENCES produto (id),
    codigo      varchar(40) NOT NULL,
    validade    date,
    criado_em   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT lote_codigo_unico UNIQUE (produto_id, codigo)
);

-- Saldo materializado: uma linha por (depósito, produto, lote). Ler o saldo custa uma linha.
CREATE TABLE saldo (
    id            uuid PRIMARY KEY,
    deposito_id   uuid        NOT NULL REFERENCES deposito (id),
    produto_id    uuid        NOT NULL REFERENCES produto (id),
    lote_id       uuid        NOT NULL REFERENCES lote (id),
    quantidade    bigint      NOT NULL DEFAULT 0,
    reservado     bigint      NOT NULL DEFAULT 0,
    atualizado_em timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT saldo_quantidade_nao_negativa CHECK (quantidade >= 0),
    CONSTRAINT saldo_reservado_valido CHECK (reservado >= 0 AND reservado <= quantidade),
    CONSTRAINT saldo_unico UNIQUE (deposito_id, produto_id, lote_id)
);
CREATE INDEX saldo_produto_idx ON saldo (produto_id);
CREATE INDEX saldo_lote_idx ON saldo (lote_id);

-- Livro-razão: append-only (gatilho em V3). A soma de sinal * quantidade de um
-- (depósito, produto, lote) é igual ao saldo.quantidade correspondente.
CREATE TABLE movimentacao (
    id           uuid PRIMARY KEY,
    operacao_id  uuid         NOT NULL,
    tipo         varchar(20)  NOT NULL
        CHECK (tipo IN ('ENTRADA', 'SAIDA', 'TRANSFERENCIA', 'AJUSTE', 'ESTORNO')),
    sinal        smallint     NOT NULL CHECK (sinal IN (-1, 1)),
    deposito_id  uuid         NOT NULL REFERENCES deposito (id),
    produto_id   uuid         NOT NULL REFERENCES produto (id),
    lote_id      uuid         NOT NULL REFERENCES lote (id),
    quantidade   bigint       NOT NULL CHECK (quantidade > 0),
    estorno_de   uuid         REFERENCES movimentacao (id),
    referencia   varchar(80),
    motivo       varchar(300),
    usuario_id   varchar(64)  NOT NULL,
    criado_em    timestamptz  NOT NULL DEFAULT now(),
    -- RN-04: cada movimentação só pode ser estornada uma vez.
    CONSTRAINT movimentacao_estorno_unico UNIQUE (estorno_de)
);
-- Histórico por depósito (e por produto), do mais novo ao mais velho, com paginação por cursor.
CREATE INDEX movimentacao_deposito_idx ON movimentacao (deposito_id, id DESC);
CREATE INDEX movimentacao_deposito_produto_idx ON movimentacao (deposito_id, produto_id, id DESC);
CREATE INDEX movimentacao_operacao_idx ON movimentacao (operacao_id);
CREATE INDEX movimentacao_produto_idx ON movimentacao (produto_id);
CREATE INDEX movimentacao_lote_idx ON movimentacao (lote_id);

CREATE TABLE reserva (
    id           uuid PRIMARY KEY,
    deposito_id  uuid        NOT NULL REFERENCES deposito (id),
    produto_id   uuid        NOT NULL REFERENCES produto (id),
    quantidade   bigint      NOT NULL CHECK (quantidade > 0),
    status       varchar(10) NOT NULL CHECK (status IN ('ATIVA', 'CONSUMIDA', 'CANCELADA', 'EXPIRADA')),
    referencia   varchar(80),
    usuario_id   varchar(64) NOT NULL,
    criado_em    timestamptz NOT NULL DEFAULT now(),
    expira_em    timestamptz NOT NULL,
    encerrada_em timestamptz
);
-- O job de expiração só olha reservas ativas: índice parcial pequeno.
CREATE INDEX reserva_expiracao_idx ON reserva (expira_em) WHERE status = 'ATIVA';
CREATE INDEX reserva_deposito_idx ON reserva (deposito_id);
CREATE INDEX reserva_produto_idx ON reserva (produto_id);

CREATE TABLE reserva_item (
    reserva_id uuid   NOT NULL REFERENCES reserva (id),
    saldo_id   uuid   NOT NULL REFERENCES saldo (id),
    lote_id    uuid   NOT NULL REFERENCES lote (id),
    quantidade bigint NOT NULL CHECK (quantidade > 0),
    PRIMARY KEY (reserva_id, saldo_id)
);
CREATE INDEX reserva_item_saldo_idx ON reserva_item (saldo_id);
CREATE INDEX reserva_item_lote_idx ON reserva_item (lote_id);

CREATE TABLE ajuste (
    id            uuid PRIMARY KEY,
    deposito_id   uuid         NOT NULL REFERENCES deposito (id),
    produto_id    uuid         NOT NULL REFERENCES produto (id),
    lote_id       uuid         NOT NULL REFERENCES lote (id),
    delta         bigint       NOT NULL CHECK (delta <> 0),
    motivo        varchar(300) NOT NULL CHECK (length(btrim(motivo)) >= 10),
    status        varchar(10)  NOT NULL CHECK (status IN ('PENDENTE', 'APLICADO', 'REJEITADO')),
    solicitante_id varchar(64) NOT NULL,
    aprovador_id  varchar(64),
    operacao_id   uuid,
    criado_em     timestamptz  NOT NULL DEFAULT now(),
    decidido_em   timestamptz,
    -- RN-05 (segregação de funções) também no banco.
    CONSTRAINT ajuste_aprovador_diferente CHECK (aprovador_id IS NULL OR aprovador_id <> solicitante_id)
);
CREATE INDEX ajuste_pendente_idx ON ajuste (deposito_id, criado_em) WHERE status = 'PENDENTE';
CREATE INDEX ajuste_produto_idx ON ajuste (produto_id);
CREATE INDEX ajuste_lote_idx ON ajuste (lote_id);

-- RN-08: a chave vale por usuário. A resposta fica guardada para ser devolvida igual.
CREATE TABLE idempotencia (
    usuario_id      varchar(64) NOT NULL,
    chave           varchar(80) NOT NULL,
    hash_requisicao char(64)    NOT NULL,
    status_http     smallint,
    resposta        text,
    criado_em       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (usuario_id, chave)
);
CREATE INDEX idempotencia_criado_idx ON idempotencia (criado_em);

-- Trilha de auditoria: append-only (gatilho em V3).
CREATE TABLE auditoria (
    id             uuid PRIMARY KEY,
    usuario_id     varchar(64) NOT NULL,
    acao           varchar(60) NOT NULL,
    entidade       varchar(40) NOT NULL,
    entidade_id    uuid,
    detalhe        jsonb       NOT NULL DEFAULT '{}'::jsonb,
    correlation_id varchar(64),
    criado_em      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX auditoria_entidade_idx ON auditoria (entidade, entidade_id);

-- Outbox transacional: eventos gravados na mesma transação da mudança.
CREATE TABLE outbox (
    id           uuid PRIMARY KEY,
    tipo         varchar(80) NOT NULL,
    agregado_id  uuid        NOT NULL,
    payload      jsonb       NOT NULL,
    criado_em    timestamptz NOT NULL DEFAULT now(),
    publicado_em timestamptz,
    tentativas   integer     NOT NULL DEFAULT 0
);
CREATE INDEX outbox_pendente_idx ON outbox (criado_em) WHERE publicado_em IS NULL;

-- Inbox do consumidor: cada evento produz efeito uma vez por consumidor.
CREATE TABLE evento_processado (
    evento_id     uuid        NOT NULL,
    consumidor    varchar(60) NOT NULL,
    processado_em timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (evento_id, consumidor)
);
