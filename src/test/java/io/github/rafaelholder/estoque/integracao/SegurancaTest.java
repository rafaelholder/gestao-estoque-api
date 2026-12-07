package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;

/** Autenticação, matriz de papéis, BOLA, mass assignment, validação e cabeçalhos. */
class SegurancaTest extends TesteDeIntegracao {

  static final UUID QUALQUER = UUID.fromString("00000000-0000-7000-8000-000000000000");

  // ---------- 401: sem token ou token inválido ----------

  @Test
  void semTokenDevolve401EmProblemJson() throws Exception {
    mvc.perform(get("/api/v1/depositos"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", "Bearer"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.codigo").value("nao-autenticado"));
  }

  @Test
  void tokenMalFormadoDevolve401SemExplicarOMotivo() throws Exception {
    mvc.perform(get("/api/v1/depositos").header("Authorization", "Bearer isto.nao.eh-um-jwt"))
        .andExpect(status().isUnauthorized())
        .andExpect(
            jsonPath("$.detail")
                .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Jwt"))));
  }

  @Test
  void rotaForaDaApiEhNegadaPorPadrao() throws Exception {
    mvc.perform(get("/qualquer-coisa").with(token(ator(Papel.GESTOR))))
        .andExpect(status().isForbidden());
    mvc.perform(get("/actuator/env").with(token(ator(Papel.GESTOR))))
        .andExpect(status().isForbidden());
  }

  // ---------- 403: matriz rota x papel ----------

  record Rota(String metodo, String url, Map<String, Object> corpo, List<Papel> permitidos) {}

  static Stream<Arguments> rotasNegadas() {
    String d = "/api/v1/depositos/" + QUALQUER;
    Map<String, Object> entrada = Map.of("produtoId", QUALQUER, "lote", "L1", "quantidade", 1);
    Map<String, Object> saida = Map.of("produtoId", QUALQUER, "quantidade", 1);
    List<Rota> rotas =
        List.of(
            new Rota("POST", d + "/entradas", entrada, List.of(Papel.OPERADOR, Papel.GESTOR)),
            new Rota("POST", d + "/saidas", saida, List.of(Papel.OPERADOR, Papel.GESTOR)),
            new Rota(
                "POST",
                "/api/v1/transferencias",
                Map.of(
                    "origemId",
                    QUALQUER,
                    "destinoId",
                    UUID.randomUUID(),
                    "produtoId",
                    QUALQUER,
                    "quantidade",
                    1),
                List.of(Papel.OPERADOR, Papel.GESTOR)),
            new Rota("POST", d + "/reservas", saida, List.of(Papel.OPERADOR, Papel.GESTOR)),
            new Rota(
                "POST",
                "/api/v1/reservas/" + QUALQUER + "/consumo",
                null,
                List.of(Papel.OPERADOR, Papel.GESTOR)),
            new Rota(
                "POST",
                "/api/v1/operacoes/" + QUALQUER + "/estorno",
                Map.of("motivo", "Motivo descritivo"),
                List.of(Papel.GESTOR)),
            new Rota(
                "POST",
                d + "/ajustes",
                Map.of(
                    "produtoId",
                    QUALQUER,
                    "loteId",
                    QUALQUER,
                    "delta",
                    1,
                    "motivo",
                    "Contagem física"),
                List.of(Papel.GESTOR)),
            new Rota(
                "POST",
                "/api/v1/ajustes/" + QUALQUER + "/decisao",
                Map.of("aprovar", true),
                List.of(Papel.GESTOR)),
            new Rota(
                "POST",
                "/api/v1/produtos",
                Map.of(
                    "sku",
                    "SKU-1",
                    "nome",
                    "Nome",
                    "unidadeMedida",
                    "UN",
                    "pontoReposicao",
                    0,
                    "controlaValidade",
                    false),
                List.of(Papel.GESTOR)),
            new Rota("GET", "/api/v1/auditoria", null, List.of(Papel.AUDITOR)),
            new Rota(
                "GET",
                "/api/v1/depositos",
                null,
                List.of(Papel.OPERADOR, Papel.GESTOR, Papel.AUDITOR)));
    return rotas.stream()
        .flatMap(r ->
            Stream.of(Papel.values())
                .filter(p -> !r.permitidos().contains(p))
                .map(p -> Arguments.of(p, r.metodo(), r.url(), r.corpo())));
  }

  @ParameterizedTest(name = "{0} em {1} {2} = 403")
  @MethodSource("rotasNegadas")
  void papelSemPermissaoRecebe403(Papel papel, String metodo, String url, Map<String, Object> corpo)
      throws Exception {
    var req = ("GET".equals(metodo) ? get(url) : post(url)).with(token(ator(papel)));
    if (!"GET".equals(metodo)) {
      req.header("Idempotency-Key", novaChave()).contentType(MediaType.APPLICATION_JSON);
      if (corpo != null) {
        req.content(json.writeValueAsString(corpo));
      }
    }
    mvc.perform(req)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.codigo").value("acesso-negado"));
  }

  @Test
  void tokenSemNenhumPapelNaoFazNada() throws Exception {
    consultar(ator(), "/api/v1/depositos").andExpect(status().isForbidden());
  }

  // ---------- 404: BOLA (papel certo, depósito errado) ----------

  Ator dono;
  Ator intruso;
  UUID deposito;
  UUID produto;

  @BeforeEach
  void doisOperadores() throws Exception {
    dono = ator(Papel.OPERADOR);
    intruso = ator(Papel.OPERADOR);
    deposito = novoDeposito(dono);
    novoDeposito(intruso);
    produto = novoProduto();
    entrada(dono, deposito, produto, "L1", null, 10);
  }

  @Test
  void api1_bola_operadorDeOutroDepositoNaoLeNemMovimenta() throws Exception {
    consultar(intruso, "/api/v1/depositos/" + deposito + "/saldos")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.codigo").value("nao-encontrado"));
    consultar(intruso, "/api/v1/depositos/" + deposito + "/movimentacoes")
        .andExpect(status().isNotFound());
    enviar(
            intruso,
            "/api/v1/depositos/" + deposito + "/saidas",
            corpo("produtoId", produto, "quantidade", 1))
        .andExpect(status().isNotFound());
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
    assertThat(corpoDe(consultar(intruso, "/api/v1/depositos")).toString())
        .doesNotContain(deposito.toString());
  }

  @Test
  void api1_bola_reservaDeOutroDepositoNaoEhConsumida() throws Exception {
    String reserva =
        corpoDe(
                enviar(
                    dono,
                    "/api/v1/depositos/" + deposito + "/reservas",
                    corpo("produtoId", produto, "quantidade", 2)))
            .path("id")
            .asString();
    enviar(intruso, "/api/v1/reservas/" + reserva + "/consumo", null)
        .andExpect(status().isNotFound());
    enviar(intruso, "/api/v1/reservas/" + reserva + "/cancelamento", null)
        .andExpect(status().isNotFound());
    assertThat(disponivel(deposito, produto)).isEqualTo(8);
  }

  @Test
  void api1_bola_operacaoDeOutroDepositoNaoEhLida() throws Exception {
    String operacao =
        corpoDe(
                enviar(
                    dono,
                    "/api/v1/depositos/" + deposito + "/saidas",
                    corpo("produtoId", produto, "quantidade", 1)))
            .path("operacaoId")
            .asString();
    consultar(dono, "/api/v1/operacoes/" + operacao).andExpect(status().isOk());
    consultar(intruso, "/api/v1/operacoes/" + operacao).andExpect(status().isNotFound());
  }

  // ---------- 400: mass assignment e validação ----------

  @Test
  void api3_campoDesconhecidoEhRecusado() throws Exception {
    enviar(
            dono,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("produtoId", produto, "lote", "L2", "quantidade", 5, "sinal", -1))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.codigo").value("corpo-invalido"));
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
  }

  @Test
  void validacaoListaCadaCampoComMensagemEmPortugues() throws Exception {
    enviar(
            dono,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("lote", "lote com espaço", "quantidade", -3))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.codigo").value("dados-invalidos"))
        .andExpect(jsonPath("$.erros.length()").value(3))
        .andExpect(jsonPath("$.erros[?(@.campo == 'produtoId')]").exists())
        .andExpect(jsonPath("$.erros[?(@.campo == 'quantidade')]").exists());
  }

  @Test
  void quantidadeAbsurdaEhRecusadaAntesDeChegarAoBanco() throws Exception {
    enviar(
            dono,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("produtoId", produto, "lote", "L2", "quantidade", Long.MAX_VALUE))
        .andExpect(status().isBadRequest());
  }

  @Test
  void idNaUrlMalFormadoDevolve400() throws Exception {
    consultar(dono, "/api/v1/depositos/nao-eh-uuid/saldos").andExpect(status().isBadRequest());
  }

  // ---------- cabeçalhos e correlação ----------

  @Test
  void cabecalhosDeSegurancaNasRespostasDaApi() throws Exception {
    consultar(dono, "/api/v1/depositos")
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(
            header()
                .string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
  }

  @Test
  void correlationIdVoltaNoCabecalhoENoErro() throws Exception {
    mvc.perform(
            get("/api/v1/depositos/" + UUID.randomUUID() + "/saldos")
                .with(token(dono))
                .header("X-Correlation-Id", "pedido-12345678"))
        .andExpect(header().string("X-Correlation-Id", "pedido-12345678"))
        .andExpect(jsonPath("$.correlationId").value("pedido-12345678"));
  }

  @Test
  void correlationIdMalFormadoEhTrocado() throws Exception {
    String devolvido =
        mvc.perform(
                get("/api/v1/depositos")
                    .with(token(dono))
                    .header("X-Correlation-Id", "x\" OR 1=1 --"))
            .andReturn()
            .getResponse()
            .getHeader("X-Correlation-Id");
    assertThat(devolvido).matches("[0-9a-f-]{36}");
  }

  @Test
  void erroNaoVazaDetalheInterno() throws Exception {
    String corpo =
        enviar(
                dono,
                "/api/v1/depositos/" + deposito + "/saidas",
                corpo("produtoId", produto, "quantidade", 999))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(corpo).doesNotContain("Exception", "org.springframework", "SQL", "saldo_id");
  }
}
