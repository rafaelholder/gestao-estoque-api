package io.github.rafaelholder.estoque.integracao;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.Papel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Base dos testes de integração: Postgres, RabbitMQ e Mailpit reais (Testcontainers), um contêiner
 * de cada para a suíte inteira. A API roda como estoque_app, igual à produção; o Flyway roda como
 * estoque_owner. Cada teste cria seus próprios depósitos, produtos e usuários (ids aleatórios),
 * então os testes não dependem de ordem nem de limpeza.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ContagemDeQueries.class)
public abstract class TesteDeIntegracao {

  static final String SENHA_OWNER = "owner_teste";
  static final String SENHA_APP = "app_teste";

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");
  static final GenericContainer<?> MAILPIT =
      new GenericContainer<>("axllent/mailpit:latest").withExposedPorts(1025, 8025);

  static {
    Startables.deepStart(POSTGRES, RABBIT, MAILPIT).join();
    criarPapeis();
  }

  /** Mesmo script do Docker Compose (docker/postgres/papeis.sql), com senhas de teste. */
  private static void criarPapeis() {
    try {
      String sql =
          Files.readString(Path.of("docker/postgres/papeis.sql"))
              .replace(":'senha_owner'", "'" + SENHA_OWNER + "'")
              .replace(":'senha_app'", "'" + SENHA_APP + "'")
              .replace(":\"banco\"", "\"" + POSTGRES.getDatabaseName() + "\"");
      try (Connection c =
              DriverManager.getConnection(
                  POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
          Statement s = c.createStatement()) {
        s.execute(sql);
      }
    } catch (IOException | SQLException e) {
      throw new IllegalStateException("Falha ao criar os papéis do banco de teste", e);
    }
  }

  @DynamicPropertySource
  static void propriedades(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    r.add("spring.datasource.username", () -> "estoque_app");
    r.add("spring.datasource.password", () -> SENHA_APP);
    r.add("spring.flyway.enabled", () -> "true");
    r.add("spring.flyway.url", POSTGRES::getJdbcUrl);
    r.add("spring.flyway.user", () -> "estoque_owner");
    r.add("spring.flyway.password", () -> SENHA_OWNER);
    r.add("spring.rabbitmq.host", RABBIT::getHost);
    r.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
    r.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
    r.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    r.add("spring.mail.host", MAILPIT::getHost);
    r.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
  }

  /**
   * Conexão de dono do schema, para preparar dados que a API não pode criar (depósitos, vínculos).
   */
  protected static final JdbcClient DONO =
      JdbcClient.create(
          new DriverManagerDataSource(POSTGRES.getJdbcUrl(), "estoque_owner", SENHA_OWNER));

  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper json;

  /** Um usuário de teste: sub aleatório e papéis. */
  protected record Ator(String id, Papel... papeis) {}

  protected static Ator ator(Papel... papeis) {
    return new Ator("teste-" + UUID.randomUUID(), papeis);
  }

  protected static RequestPostProcessor token(Ator ator) {
    return jwt()
        .jwt(j -> j.subject(ator.id()).claim("aud", "estoque-api"))
        .authorities(
            Arrays.stream(ator.papeis())
                .<GrantedAuthority>map(p -> new SimpleGrantedAuthority("ROLE_" + p))
                .toList());
  }

  protected static UUID novoDeposito(Ator... comAcesso) {
    UUID id = Ids.novo();
    DONO.sql("INSERT INTO deposito (id, codigo, nome) VALUES (:id, :codigo, :nome)")
        .param("id", id)
        .param("codigo", "D-" + id.toString().substring(24))
        .param("nome", "Depósito de teste " + id)
        .update();
    for (Ator a : comAcesso) {
      vincular(a, id);
    }
    return id;
  }

  protected static void vincular(Ator ator, UUID depositoId) {
    DONO.sql("INSERT INTO usuario_deposito (usuario_id, deposito_id) VALUES (:u, :d)")
        .param("u", ator.id())
        .param("d", depositoId)
        .update();
  }

  protected static UUID novoProduto(long pontoReposicao, boolean controlaValidade) {
    UUID id = Ids.novo();
    DONO.sql(
            """
            INSERT INTO produto (id, sku, nome, unidade_medida, ponto_reposicao, controla_validade)
            VALUES (:id, :sku, :nome, 'UN', :ponto, :controla)
            """)
        .param("id", id)
        .param("sku", "T-" + id.toString().substring(19).toUpperCase())
        .param("nome", "Produto de teste " + id)
        .param("ponto", pontoReposicao)
        .param("controla", controlaValidade)
        .update();
    return id;
  }

  protected static UUID novoProduto() {
    return novoProduto(0, false);
  }

  protected static String novaChave() {
    return UUID.randomUUID().toString();
  }

  protected static Map<String, Object> corpo(Object... chavesEValores) {
    Map<String, Object> mapa = new LinkedHashMap<>();
    for (int i = 0; i < chavesEValores.length; i += 2) {
      mapa.put((String) chavesEValores[i], chavesEValores[i + 1]);
    }
    return mapa;
  }

  protected ResultActions enviar(Ator ator, String url, Object corpo) throws Exception {
    return enviar(ator, url, novaChave(), corpo);
  }

  protected ResultActions enviar(Ator ator, String url, String chave, Object corpo)
      throws Exception {
    MockHttpServletRequestBuilder req =
        post(url).with(token(ator)).contentType(MediaType.APPLICATION_JSON);
    if (chave != null) {
      req.header("Idempotency-Key", chave);
    }
    if (corpo != null) {
      req.content(json.writeValueAsString(corpo));
    }
    return mvc.perform(req);
  }

  protected ResultActions consultar(Ator ator, String url) throws Exception {
    return mvc.perform(get(url).with(token(ator)));
  }

  protected JsonNode corpoDe(ResultActions resultado) throws Exception {
    return json.readTree(resultado.andReturn().getResponse().getContentAsString());
  }

  /** Entrada via API; devolve o id do lote criado. */
  protected UUID entrada(
      Ator ator, UUID deposito, UUID produto, String lote, LocalDate validade, long quantidade)
      throws Exception {
    ResultActions r =
        enviar(
            ator,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo(
                "produtoId", produto,
                "lote", lote,
                "validade", validade == null ? null : validade.toString(),
                "quantidade", quantidade));
    if (r.andReturn().getResponse().getStatus() != 201) {
      throw new AssertionError(
          "Entrada falhou: " + r.andReturn().getResponse().getContentAsString());
    }
    return UUID.fromString(corpoDe(r).path("movimentacoes").get(0).path("loteId").asString());
  }

  protected static long disponivel(UUID deposito, UUID produto) {
    return DONO.sql(
            "SELECT COALESCE(SUM(quantidade - reservado), 0) FROM saldo"
                + " WHERE deposito_id = :d AND produto_id = :p")
        .param("d", deposito)
        .param("p", produto)
        .query(Long.class)
        .single();
  }

  protected static long quantidadeNoLote(UUID deposito, UUID lote) {
    return DONO.sql(
            "SELECT COALESCE(SUM(quantidade), 0) FROM saldo WHERE deposito_id = :d AND lote_id = :l")
        .param("d", deposito)
        .param("l", lote)
        .query(Long.class)
        .single();
  }

  /**
   * Invariante do livro-razão: para cada saldo, quantidade = soma de sinal * quantidade das
   * movimentações. Checado depois de cada teste de integração, na base inteira.
   */
  @AfterEach
  void livroRazaoConfere() {
    long divergentes =
        DONO.sql(
                """
                SELECT count(*) FROM saldo s
                 WHERE s.quantidade <> COALESCE((
                   SELECT SUM(m.sinal * m.quantidade) FROM movimentacao m
                    WHERE m.deposito_id = s.deposito_id AND m.produto_id = s.produto_id
                      AND m.lote_id = s.lote_id), 0)
                """)
            .query(Long.class)
            .single();
    if (divergentes != 0) {
      throw new AssertionError(divergentes + " saldos divergem do livro-razão");
    }
  }
}
