-- Dados SINTÉTICOS para o ambiente de desenvolvimento (Docker Compose). Nada aqui é dado real.
-- Só o serviço "migrate" do Compose aplica esta pasta; os testes usam apenas db/migration.
--
-- Conteúdo: 3 depósitos, 50 produtos, lotes com validades variadas (alguns vencidos, para a
-- RN-09), entradas e saídas espalhadas nos últimos 60 dias e saldo coerente com o livro-razão.
-- Alguns produtos ficam abaixo do ponto de reposição, para a RN-07 aparecer na primeira saída.
--
-- Idempotente: se o depósito CD-RECIFE já existe, nada é feito (o Flyway reaplica migrações
-- repetíveis quando o arquivo muda, e o seed não pode duplicar o estoque).
--
-- Os usuários são os do realm docker/keycloak/realm-estoque.json (ids fixos):
--   ...0001 operador (OPERADOR)   ...0002 gestor (GESTOR)
--   ...0003 gestor2  (GESTOR)     ...0004 auditor (AUDITOR)

DO $seed$
DECLARE
    operador  CONSTANT varchar := '5b0c4a52-6f1e-4b8e-9c1a-000000000001';
    gestor    CONSTANT varchar := '5b0c4a52-6f1e-4b8e-9c1a-000000000002';
    gestor2   CONSTANT varchar := '5b0c4a52-6f1e-4b8e-9c1a-000000000003';
    auditor   CONSTANT varchar := '5b0c4a52-6f1e-4b8e-9c1a-000000000004';
    dep       record;
    prod      record;
    v_lote    uuid;
    v_saldo   uuid;
    n_lotes   int;
    v_entrada  bigint;
    v_saida    bigint;
    v_dias     int;
    v_validade date;
BEGIN
    IF EXISTS (SELECT 1 FROM deposito WHERE codigo = 'CD-RECIFE') THEN
        RAISE NOTICE 'Seed sintético já aplicado; nada a fazer.';
        RETURN;
    END IF;

    PERFORM setseed(0.42);  -- mesma base a cada "docker compose down -v && up"

    INSERT INTO deposito (id, codigo, nome) VALUES
        (uuidv7(), 'CD-RECIFE',  'Centro de distribuição Recife'),
        (uuidv7(), 'LOJA-BOAV',  'Loja Boa Viagem'),
        (uuidv7(), 'LOJA-OLIN',  'Loja Olinda');

    -- operador: CD e Boa Viagem (Olinda fica fora, para mostrar o 404 de BOLA)
    INSERT INTO usuario_deposito (usuario_id, deposito_id)
    SELECT operador, id FROM deposito WHERE codigo IN ('CD-RECIFE', 'LOJA-BOAV');
    INSERT INTO usuario_deposito (usuario_id, deposito_id)
    SELECT u, d.id FROM deposito d CROSS JOIN unnest(ARRAY[gestor, gestor2, auditor]) AS u;

    INSERT INTO produto (id, sku, nome, unidade_medida, ponto_reposicao, controla_validade)
    SELECT uuidv7(), p.sku, p.nome, p.um, p.ponto, p.com_validade
      FROM (VALUES
        ('ALI-0001', 'Arroz branco tipo 1 5 kg',            'UN', 40, true),
        ('ALI-0002', 'Feijão carioca 1 kg',                  'UN', 60, true),
        ('ALI-0003', 'Feijão preto 1 kg',                    'UN', 30, true),
        ('ALI-0004', 'Macarrão espaguete 500 g',             'UN', 50, true),
        ('ALI-0005', 'Farinha de mandioca 1 kg',             'UN', 25, true),
        ('ALI-0006', 'Açúcar cristal 2 kg',                  'UN', 40, true),
        ('ALI-0007', 'Café torrado e moído 500 g',           'UN', 45, true),
        ('ALI-0008', 'Óleo de soja 900 mL',                  'UN', 35, true),
        ('ALI-0009', 'Sal refinado 1 kg',                    'UN', 20, true),
        ('ALI-0010', 'Flocos de milho 500 g',                'UN', 30, true),
        ('ALI-0011', 'Leite UHT integral 1 L',               'UN', 80, true),
        ('ALI-0012', 'Leite em pó integral 400 g',           'UN', 25, true),
        ('ALI-0013', 'Biscoito cream cracker 400 g',         'UN', 30, true),
        ('ALI-0014', 'Biscoito maisena 400 g',               'UN', 30, true),
        ('ALI-0015', 'Extrato de tomate 340 g',              'UN', 20, true),
        ('ALI-0016', 'Sardinha em óleo 125 g',               'UN', 20, true),
        ('ALI-0017', 'Achocolatado em pó 400 g',             'UN', 15, true),
        ('ALI-0018', 'Margarina com sal 500 g',              'UN', 20, true),
        ('ALI-0019', 'Queijo coalho (granel)',               'G',  5000, true),
        ('ALI-0020', 'Castanha de caju (granel)',            'G',  3000, true),
        ('BEB-0001', 'Água mineral sem gás 500 mL',          'UN', 120, true),
        ('BEB-0002', 'Suco de caju concentrado 500 mL',      'UN', 30, true),
        ('BEB-0003', 'Refrigerante de guaraná 2 L',          'UN', 48, true),
        ('BEB-0004', 'Água de coco 1 L',                     'UN', 24, true),
        ('BEB-0005', 'Polpa de acerola (granel)',            'G',  4000, true),
        ('LIM-0001', 'Detergente neutro 500 mL',             'UN', 40, false),
        ('LIM-0002', 'Água sanitária 2 L',                   'UN', 30, false),
        ('LIM-0003', 'Sabão em pó 1 kg',                     'UN', 25, false),
        ('LIM-0004', 'Desinfetante lavanda 2 L',             'UN', 20, false),
        ('LIM-0005', 'Esponja dupla face (pacote com 4)',    'UN', 30, false),
        ('LIM-0006', 'Saco de lixo 50 L (rolo)',             'UN', 25, false),
        ('LIM-0007', 'Álcool 70% 1 L',                       'UN', 30, false),
        ('LIM-0008', 'Limpador multiuso (granel)',           'ML', 10000, false),
        ('HIG-0001', 'Papel higiênico folha dupla (fardo 12)','UN', 30, false),
        ('HIG-0002', 'Sabonete em barra 85 g',               'UN', 60, true),
        ('HIG-0003', 'Creme dental 90 g',                    'UN', 40, true),
        ('HIG-0004', 'Xampu 350 mL',                         'UN', 20, true),
        ('HIG-0005', 'Desodorante aerosol 150 mL',           'UN', 20, true),
        ('HIG-0006', 'Escova de dentes macia',               'UN', 25, false),
        ('HIG-0007', 'Fralda infantil M (pacote)',           'UN', 15, false),
        ('UTI-0001', 'Pilha alcalina AA (cartela com 4)',    'UN', 20, false),
        ('UTI-0002', 'Lâmpada LED 9 W',                      'UN', 15, false),
        ('UTI-0003', 'Fita adesiva transparente',            'UN', 10, false),
        ('UTI-0004', 'Vela de aniversário (pacote)',         'UN', 10, false),
        ('UTI-0005', 'Copo descartável 200 mL (pacote 100)', 'UN', 20, false),
        ('UTI-0006', 'Guardanapo de papel (pacote 50)',      'UN', 20, false),
        ('UTI-0007', 'Papel-alumínio 30 cm x 7,5 m',         'UN', 10, false),
        ('UTI-0008', 'Filme plástico 28 cm x 30 m',          'UN', 10, false),
        ('UTI-0009', 'Fósforo (pacote com 10)',              'UN', 10, false),
        ('UTI-0010', 'Carvão vegetal 3 kg',                  'UN', 15, false)
      ) AS p(sku, nome, um, ponto, com_validade);

    -- Produto inativo: aparece na listagem, mas recusa movimentação (CAD-02).
    UPDATE produto SET ativo = false, nome = nome || ' (descontinuado)' WHERE sku = 'UTI-0009';

    FOR dep IN SELECT id, codigo FROM deposito ORDER BY codigo LOOP
        FOR prod IN SELECT id, sku, ponto_reposicao, controla_validade, ativo FROM produto ORDER BY sku LOOP
            CONTINUE WHEN dep.codigo <> 'CD-RECIFE' AND random() < 0.25;  -- lojas não têm tudo
            n_lotes := CASE WHEN prod.controla_validade THEN 1 + floor(random() * 3)::int ELSE 1 END;
            FOR i IN 1..n_lotes LOOP
                v_validade := CASE
                    WHEN NOT prod.controla_validade THEN NULL
                    WHEN random() < 0.08 THEN current_date - (1 + floor(random() * 20)::int)  -- vencido
                    ELSE current_date + (15 + floor(random() * 300)::int)
                END;
                INSERT INTO lote (id, produto_id, codigo, validade)
                VALUES (uuidv7(), prod.id, 'S' || to_char(current_date, 'YYMM') || '-' || i, v_validade)
                ON CONFLICT (produto_id, codigo) DO NOTHING;
                SELECT id INTO v_lote FROM lote
                 WHERE produto_id = prod.id AND codigo = 'S' || to_char(current_date, 'YYMM') || '-' || i;

                -- Quantidades na unidade mínima; o CD recebe mais que as lojas.
                v_entrada := greatest(prod.ponto_reposicao, 10)
                         * CASE WHEN dep.codigo = 'CD-RECIFE' THEN 3 ELSE 1 END
                         * (1 + floor(random() * 3)::int) / n_lotes;
                -- ~15% dos itens saem quase tudo e ficam abaixo do ponto de reposição.
                v_saida := CASE WHEN random() < 0.15 THEN v_entrada - floor(random() * greatest(prod.ponto_reposicao / n_lotes, 1))::bigint
                              ELSE floor(v_entrada * random() * 0.6)::bigint END;
                v_saida := least(greatest(v_saida, 0), v_entrada);
                IF NOT prod.ativo THEN v_saida := 0; END IF;
                v_dias := 20 + floor(random() * 40)::int;

                v_saldo := uuidv7();
                INSERT INTO saldo (id, deposito_id, produto_id, lote_id, quantidade)
                VALUES (v_saldo, dep.id, prod.id, v_lote, v_entrada - v_saida);

                INSERT INTO movimentacao (id, operacao_id, tipo, sinal, deposito_id, produto_id, lote_id,
                                          quantidade, referencia, usuario_id, criado_em)
                VALUES (uuidv7(-make_interval(days => v_dias)), uuidv7(-make_interval(days => v_dias)),
                        'ENTRADA', 1, dep.id, prod.id, v_lote, v_entrada,
                        'NF-' || lpad((floor(random() * 99999))::text, 5, '0'), operador,
                        now() - make_interval(days => v_dias));
                IF v_saida > 0 THEN
                    v_dias := floor(random() * v_dias)::int;
                    INSERT INTO movimentacao (id, operacao_id, tipo, sinal, deposito_id, produto_id, lote_id,
                                              quantidade, referencia, usuario_id, criado_em)
                    VALUES (uuidv7(-make_interval(days => v_dias)), uuidv7(-make_interval(days => v_dias)),
                            'SAIDA', -1, dep.id, prod.id, v_lote, v_saida,
                            'PED-' || lpad((floor(random() * 99999))::text, 5, '0'), operador,
                            now() - make_interval(days => v_dias));
                END IF;
            END LOOP;
        END LOOP;
    END LOOP;

    INSERT INTO auditoria (id, usuario_id, acao, entidade, detalhe)
    VALUES (uuidv7(), 'seed', 'SEED_SINTETICO', 'sistema',
            jsonb_build_object('depositos', 3, 'produtos', (SELECT count(*) FROM produto)));
END
$seed$;
