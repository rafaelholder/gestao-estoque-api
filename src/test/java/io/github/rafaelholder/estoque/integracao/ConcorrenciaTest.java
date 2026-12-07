package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rafaelholder.estoque.aplicacao.ReservaServico;
import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Corridas de verdade contra o Postgres: todas as threads largam juntas (CountDownLatch) e o
 * resultado tem de ser o mesmo de uma execução em série.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class ConcorrenciaTest extends TesteDeIntegracao {

  @Autowired ReservaServico reservas;

  final Ator operador = ator(Papel.OPERADOR);

  /** Dispara n tarefas ao mesmo tempo e devolve quantas vezes cada resultado apareceu. */
  <T> Map<T, Integer> emParalelo(int n, Function<Integer, Callable<T>> tarefa) throws Exception {
    CountDownLatch largada = new CountDownLatch(1);
    List<Future<T>> futuros = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(n)) {
      for (int i = 0; i < n; i++) {
        Callable<T> c = tarefa.apply(i);
        futuros.add(
            pool.submit(() -> {
              largada.await();
              return c.call();
            }));
      }
      largada.countDown();
      Map<T, Integer> contagem = new TreeMap<>();
      for (Future<T> f : futuros) {
        contagem.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
      }
      return contagem;
    }
  }

  int status(org.springframework.test.web.servlet.ResultActions r) {
    return r.andReturn().getResponse().getStatus();
  }

  @Test
  void rn01_cinquentaSaidasSimultaneasDeUmSaldoDeTrinta() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", null, 30);

    Map<Integer, Integer> resultado =
        emParalelo(
            50,
            i ->
                () ->
                    status(
                        enviar(
                            operador,
                            "/api/v1/depositos/" + deposito + "/saidas",
                            corpo("produtoId", produto, "quantidade", 1))));

    assertThat(resultado).containsExactlyInAnyOrderEntriesOf(Map.of(201, 30, 422, 20));
    assertThat(disponivel(deposito, produto)).isZero();
  }

  @Test
  void rn02_saidasConcorrentesFefoNaoBaixamOMesmoLoteDuasVezes() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto(0, true);
    var hoje = java.time.LocalDate.now();
    for (int i = 1; i <= 4; i++) {
      entrada(operador, deposito, produto, "L" + i, hoje.plusDays(10L * i), 5);
    }
    Map<Integer, Integer> resultado =
        emParalelo(
            8,
            i ->
                () ->
                    status(
                        enviar(
                            operador,
                            "/api/v1/depositos/" + deposito + "/saidas",
                            corpo("produtoId", produto, "quantidade", 3))));
    // 20 unidades, saídas de 3: cabem 6.
    assertThat(resultado).containsExactlyInAnyOrderEntriesOf(Map.of(201, 6, 422, 2));
    assertThat(disponivel(deposito, produto)).isEqualTo(2);
  }

  @Test
  void rn03_transferenciasCruzadasNaoTravamNemPerdemSaldo() throws Exception {
    UUID a = novoDeposito(operador);
    UUID b = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, a, produto, "L1", null, 100);
    entrada(operador, b, produto, "L1", null, 100);

    Map<Integer, Integer> resultado =
        emParalelo(
            40,
            i ->
                () ->
                    status(
                        enviar(
                            operador,
                            "/api/v1/transferencias",
                            corpo(
                                "origemId",
                                i % 2 == 0 ? a : b,
                                "destinoId",
                                i % 2 == 0 ? b : a,
                                "produtoId",
                                produto,
                                "quantidade",
                                1))));

    assertThat(resultado).containsExactlyEntriesOf(Map.of(201, 40));
    assertThat(disponivel(a, produto) + disponivel(b, produto)).isEqualTo(200);
    assertThat(disponivel(a, produto)).isEqualTo(100);
  }

  @Test
  void rn08_vinteRequisicoesComAMesmaChaveGeramUmaMovimentacao() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    String chave = novaChave();

    Map<Integer, Integer> resultado =
        emParalelo(
            20,
            i ->
                () ->
                    status(
                        enviar(
                            operador,
                            "/api/v1/depositos/" + deposito + "/entradas",
                            chave,
                            corpo("produtoId", produto, "lote", "L1", "quantidade", 7))));

    assertThat(resultado.keySet()).containsOnly(201);
    assertThat(disponivel(deposito, produto)).isEqualTo(7);
    assertThat(
            DONO.sql("SELECT count(*) FROM movimentacao WHERE deposito_id = :d")
                .param("d", deposito)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void rn04_dezEstornosSimultaneosDaMesmaOperacaoViramUm() throws Exception {
    Ator gestor = ator(Papel.GESTOR);
    UUID deposito = novoDeposito(operador, gestor);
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

    Map<Integer, Integer> resultado =
        emParalelo(
            10,
            i ->
                () ->
                    status(
                        enviar(
                            gestor,
                            "/api/v1/operacoes/" + operacao + "/estorno",
                            corpo("motivo", "Saída lançada por engano"))));

    assertThat(resultado).containsExactlyInAnyOrderEntriesOf(Map.of(201, 1, 409, 9));
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
  }

  @Test
  void rn06_doisJobsDeExpiracaoAoMesmoTempoNaoProcessamAMesmaReserva() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    entrada(operador, deposito, produto, "L1", null, 100);
    for (int i = 0; i < 20; i++) {
      enviar(
          operador,
          "/api/v1/depositos/" + deposito + "/reservas",
          corpo("produtoId", produto, "quantidade", 2));
    }
    DONO.sql(
            "UPDATE reserva SET expira_em = now() - interval '1 minute'"
                + " WHERE deposito_id = :d AND status = 'ATIVA'")
        .param("d", deposito)
        .update();
    assertThat(disponivel(deposito, produto)).isEqualTo(60);

    List<Integer> porJob = new ArrayList<>();
    emParalelo(4, i -> () -> reservas.expirarVencidas(1000))
        .forEach((qtd, vezes) -> {
          for (int k = 0; k < vezes; k++) porJob.add(qtd);
        });

    // Outros testes podem ter deixado reservas vencidas; o que importa é este depósito.
    assertThat(porJob.stream().mapToInt(Integer::intValue).sum()).isGreaterThanOrEqualTo(20);
    assertThat(disponivel(deposito, produto)).isEqualTo(100);
    assertThat(
            DONO.sql("SELECT count(*) FROM reserva WHERE deposito_id = :d AND status = 'EXPIRADA'")
                .param("d", deposito)
                .query(Long.class)
                .single())
        .isEqualTo(20);
  }
}
