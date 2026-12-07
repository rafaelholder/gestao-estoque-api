-- RN-04 no banco: movimentação e auditoria não se alteram nem se apagam, nem pelo dono do schema.
-- Correção de estoque é feita por estorno (nova linha), nunca por UPDATE.

CREATE FUNCTION impedir_alteracao() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'A tabela % é somente inclusão: % não é permitido', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'insufficient_privilege';
END
$$;

CREATE TRIGGER movimentacao_imutavel
    BEFORE UPDATE OR DELETE ON movimentacao
    FOR EACH ROW EXECUTE FUNCTION impedir_alteracao();

CREATE TRIGGER movimentacao_sem_truncate
    BEFORE TRUNCATE ON movimentacao
    FOR EACH STATEMENT EXECUTE FUNCTION impedir_alteracao();

CREATE TRIGGER auditoria_imutavel
    BEFORE UPDATE OR DELETE ON auditoria
    FOR EACH ROW EXECUTE FUNCTION impedir_alteracao();

CREATE TRIGGER auditoria_sem_truncate
    BEFORE TRUNCATE ON auditoria
    FOR EACH STATEMENT EXECUTE FUNCTION impedir_alteracao();
