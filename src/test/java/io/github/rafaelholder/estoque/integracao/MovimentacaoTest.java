package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class MovimentacaoTest extends TesteDeIntegracao {

  final Ator operador = ator(Papel.OPERADOR);
  final Ator gestor = ator(Papel.GESTOR);
  final LocalDate hoje = LocalDate.now();

  @Test
  void entradaCriaLoteESaldo() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("produtoId", produto, "lote", "L-100", "quantidade", 40, "referencia", "NF 123"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.operacaoId").exists())
        .andExpect(jsonPath("$.movimentacoes[0].tipo").value("ENTRADA"))
        .andExpect(jsonPath("$.movimentacoes[0].lote").value("L-100"))
        .andExpect(jsonPath("$.movimentacoes[0].quantidade").value(40));
    assertThat(disponivel(deposito, produto)).isEqualTo(40);
  }

  @Test
  void rn09_produtoQueControlaValidadeExigeValidade() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto(0, true);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("produtoId", produto, "lote", "L1", "quantidade", 1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.regra").value("RN-09"))
        .andExpect(jsonPath("$.codigo").value("validade-obrigatoria"));
  }

  @Test
  void rn09_mesmoLoteComOutraValidadeEhRecusado() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", hoje.plusDays(10), 1);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo(
                "produtoId",
                produto,
                "lote",
                "L1",
                "validade",
                hoje.plusDays(20).toString(),
                "quantidade",
                1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.codigo").value("lote-validade-divergente"));
  }

  @Test
  void rn02_saidaConsomeFefoEmVariosLotes() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    UUID tardio = entrada(operador, deposito, produto, "TARDIO", hoje.plusDays(60), 10);
    UUID cedo = entrada(operador, deposito, produto, "CEDO", hoje.plusDays(3), 4);
    JsonNode r =
        corpoDe(
            enviar(
                    operador,
                    "/api/v1/depositos/" + deposito + "/saidas",
                    corpo("produtoId", produto, "quantidade", 6))
                .andExpect(status().isCreated()));
    assertThat(r.path("movimentacoes")).hasSize(2);
    assertThat(quantidadeNoLote(deposito, cedo)).isZero();
    assertThat(quantidadeNoLote(deposito, tardio)).isEqualTo(8);
  }

  @Test
  void rn01_saidaMaiorQueODisponivelEhRecusadaComMensagemAcionavel() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", null, 12);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/saidas",
            corpo("produtoId", produto, "quantidade", 30))
        .andExpect(status().isUnprocessableContent())
        .andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
        .andExpect(jsonPath("$.type").value("urn:estoque:problema:saldo-insuficiente"))
        .andExpect(jsonPath("$.regra").value("RN-01"))
        .andExpect(jsonPath("$.detail").value("Saldo disponível 12; solicitado 30"))
        .andExpect(jsonPath("$.correlationId").exists());
    assertThat(disponivel(deposito, produto)).isEqualTo(12);
  }

  @Test
  void rn09_loteVencidoNaoSai() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "VENCIDO", hoje.minusDays(2), 50);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/saidas",
            corpo("produtoId", produto, "quantidade", 1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            jsonPath("$.detail")
                .value(
                    "Saldo disponível 0; solicitado 1 (50 em lotes vencidos, bloqueados pela RN-09)"));
  }

  @Test
  void rn03_transferenciaMoveOsLotesEntreDepositos() throws Exception {
    UUID origem = novoDeposito(operador);
    UUID destino = novoDeposito(operador);
    UUID produto = novoProduto();
    UUID lote = entrada(operador, origem, produto, "L1", hoje.plusDays(5), 10);
    enviar(
            operador,
            "/api/v1/transferencias",
            corpo("origemId", origem, "destinoId", destino, "produtoId", produto, "quantidade", 7))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.movimentacoes.length()").value(2));
    assertThat(quantidadeNoLote(origem, lote)).isEqualTo(3);
    assertThat(quantidadeNoLote(destino, lote)).isEqualTo(7);
  }

  @Test
  void rn03_transferenciaSemSaldoNaoMexeEmNada() throws Exception {
    UUID origem = novoDeposito(operador);
    UUID destino = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, origem, produto, "L1", null, 2);
    enviar(
            operador,
            "/api/v1/transferencias",
            corpo("origemId", origem, "destinoId", destino, "produtoId", produto, "quantidade", 3))
        .andExpect(status().isUnprocessableContent());
    assertThat(disponivel(origem, produto)).isEqualTo(2);
    assertThat(disponivel(destino, produto)).isZero();
  }

  @Test
  void rn03_transferenciaParaOMesmoDepositoEhRecusada() throws Exception {
    UUID deposito = novoDeposito(operador);
    enviar(
            operador,
            "/api/v1/transferencias",
            corpo(
                "origemId",
                deposito,
                "destinoId",
                deposito,
                "produtoId",
                novoProduto(),
                "quantidade",
                1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.regra").value("RN-03"));
  }

  @Test
  void rn04_estornoDesfazASaidaEOcorreUmaVezSo() throws Exception {
    Ator chefe = ator(Papel.GESTOR);
    UUID deposito = novoDeposito(operador, chefe);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", null, 10);
    String operacao =
        corpoDe(
                enviar(
                    operador,
                    "/api/v1/depositos/" + deposito + "/saidas",
                    corpo("produtoId", produto, "quantidade", 4)))
            .path("operacaoId")
            .asString();
    assertThat(disponivel(deposito, produto)).isEqualTo(6);

    JsonNode estorno =
        corpoDe(
            enviar(
                    chefe,
                    "/api/v1/operacoes/" + operacao + "/estorno",
                    corpo("motivo", "Saída lançada em duplicidade"))
                .andExpect(status().isCreated()));
    assertThat(estorno.path("movimentacoes").get(0).path("tipo").asString()).isEqualTo("ESTORNO");
    assertThat(estorno.path("movimentacoes").get(0).path("sinal").asInt()).isEqualTo(1);
    assertThat(disponivel(deposito, produto)).isEqualTo(10);

    enviar(
            chefe,
            "/api/v1/operacoes/" + operacao + "/estorno",
            corpo("motivo", "Tentando estornar de novo"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.codigo").value("estorno-ja-realizado"));
    String operacaoEstorno = estorno.path("operacaoId").asString();
    enviar(
            chefe,
            "/api/v1/operacoes/" + operacaoEstorno + "/estorno",
            corpo("motivo", "Estorno do estorno"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.codigo").value("estorno-de-estorno"));
  }

  @Test
  void rn04_estornoDeEntradaJaConsumidaEhRecusado() throws Exception {
    Ator chefe = ator(Papel.GESTOR);
    UUID deposito = novoDeposito(operador, chefe);
    UUID produto = novoProduto();
    String entradaOp =
        corpoDe(
                enviar(
                    operador,
                    "/api/v1/depositos/" + deposito + "/entradas",
                    corpo("produtoId", produto, "lote", "L1", "quantidade", 5)))
            .path("operacaoId")
            .asString();
    enviar(
        operador,
        "/api/v1/depositos/" + deposito + "/saidas",
        corpo("produtoId", produto, "quantidade", 3));
    enviar(
            chefe,
            "/api/v1/operacoes/" + entradaOp + "/estorno",
            corpo("motivo", "Nota fiscal cancelada"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.regra").value("RN-01"));
  }

  @Test
  void historicoPaginaPorCursorDoMaisNovoAoMaisVelho() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    for (int i = 0; i < 5; i++) {
      entrada(operador, deposito, produto, "L" + i, null, 1);
    }
    JsonNode p1 =
        corpoDe(
            consultar(operador, "/api/v1/depositos/" + deposito + "/movimentacoes?limite=3")
                .andExpect(status().isOk()));
    assertThat(p1.path("itens")).hasSize(3);
    assertThat(p1.path("itens").get(0).path("lote").asString()).isEqualTo("L4");
    String cursor = p1.path("proximoCursor").asString();
    JsonNode p2 =
        corpoDe(
            consultar(
                operador,
                "/api/v1/depositos/" + deposito + "/movimentacoes?limite=3&cursor=" + cursor));
    assertThat(p2.path("itens")).hasSize(2);
    assertThat(p2.path("proximoCursor").isNull()).isTrue();
  }

  @Test
  void consultaDeSaldoMostraDisponivelPorLote() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", hoje.plusDays(1), 3);
    consultar(operador, "/api/v1/depositos/" + deposito + "/saldos?produtoId=" + produto)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].lote").value("L1"))
        .andExpect(jsonPath("$[0].disponivel").value(3));
  }
}
