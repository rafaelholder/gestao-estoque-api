package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.aplicacao.ReservaServico;
import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ReservaTest extends TesteDeIntegracao {

  @Autowired ReservaServico reservas;

  final Ator operador = ator(Papel.OPERADOR);
  UUID deposito;
  UUID produto;

  @BeforeEach
  void estoqueInicial() throws Exception {
    deposito = novoDeposito(operador);
    produto = novoProduto();
    entrada(operador, deposito, produto, "L1", null, 10);
  }

  String reservar(long quantidade) throws Exception {
    return corpoDe(
            enviar(
                    operador,
                    "/api/v1/depositos/" + deposito + "/reservas",
                    corpo("produtoId", produto, "quantidade", quantidade, "referencia", "PED-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ATIVA")))
        .path("id")
        .asString();
  }

  void vencer(String reservaId) {
    DONO.sql("UPDATE reserva SET expira_em = now() - interval '1 minute' WHERE id = :id")
        .param("id", UUID.fromString(reservaId))
        .update();
  }

  @Test
  void rn10_reservaSaiDoDisponivelEProtegeOEstoque() throws Exception {
    reservar(6);
    assertThat(disponivel(deposito, produto)).isEqualTo(4);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/saidas",
            corpo("produtoId", produto, "quantidade", 5))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.detail").value("Saldo disponível 4; solicitado 5"));
  }

  @Test
  void rn06_consumoBaixaOReservado() throws Exception {
    String id = reservar(6);
    enviar(operador, "/api/v1/reservas/" + id + "/consumo", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CONSUMIDA"))
        .andExpect(jsonPath("$.operacaoId").exists());
    assertThat(disponivel(deposito, produto)).isEqualTo(4);
    assertThat(
            DONO.sql("SELECT SUM(quantidade) FROM saldo WHERE deposito_id = :d")
                .param("d", deposito)
                .query(Long.class)
                .single())
        .isEqualTo(4);
    enviar(operador, "/api/v1/reservas/" + id + "/consumo", null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.codigo").value("reserva-nao-ativa"));
  }

  @Test
  void rn06_cancelamentoDevolveAoDisponivel() throws Exception {
    String id = reservar(6);
    enviar(operador, "/api/v1/reservas/" + id + "/cancelamento", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELADA"));
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
  }

  @Test
  void rn06_reservaVencidaNaoPodeSerConsumidaEOJobDevolveOEstoque() throws Exception {
    String id = reservar(6);
    vencer(id);
    enviar(operador, "/api/v1/reservas/" + id + "/consumo", null)
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("Reserva expirou em")));
    assertThat(reservas.expirarVencidas(1000)).isGreaterThanOrEqualTo(1);
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
    assertThat(
            DONO.sql("SELECT status FROM reserva WHERE id = :id")
                .param("id", UUID.fromString(id))
                .query(String.class)
                .single())
        .isEqualTo("EXPIRADA");
  }

  @Test
  void reservaDeOutroDepositoNaoAparece() throws Exception {
    String id = reservar(1);
    Ator estranho = ator(Papel.OPERADOR);
    novoDeposito(estranho);
    enviar(estranho, "/api/v1/reservas/" + id + "/cancelamento", null)
        .andExpect(status().isNotFound());
  }
}
