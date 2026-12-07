package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Defesa em profundidade no banco: privilégios mínimos, imutabilidade e invariantes. */
class BancoDeDadosTest extends TesteDeIntegracao {

  /** Este JdbcClient é o da aplicação: conecta como estoque_app. */
  @Autowired JdbcClient app;

  @Test
  void aAplicacaoConectaComoUsuarioSemPrivilegios() {
    assertThat(app.sql("SELECT current_user").query(String.class).single())
        .isEqualTo("estoque_app");
    assertThat(
            app.sql("SELECT rolsuper FROM pg_roles WHERE rolname = current_user")
                .query(Boolean.class)
                .single())
        .isFalse();
  }

  @Test
  void aAplicacaoTemLimitesDeTempoPorSessao() {
    assertThat(app.sql("SHOW lock_timeout").query(String.class).single()).isEqualTo("2s");
    assertThat(app.sql("SHOW statement_timeout").query(String.class).single()).isEqualTo("5s");
    assertThat(app.sql("SHOW idle_in_transaction_session_timeout").query(String.class).single())
        .isEqualTo("30s");
  }

  @Test
  void aAplicacaoNaoCriaTabelaNemApagaHistorico() {
    assertThatThrownBy(() -> app.sql("CREATE TABLE invasora (id int)").update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("permission denied");
    assertThatThrownBy(() -> app.sql("DELETE FROM movimentacao").update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("permission denied");
    assertThatThrownBy(() -> app.sql("DELETE FROM auditoria").update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("permission denied");
    assertThatThrownBy(() -> app.sql("SELECT * FROM flyway_schema_history").query().listOfRows())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("permission denied");
    assertThatThrownBy(
            () -> app.sql("INSERT INTO usuario_deposito VALUES ('eu', gen_random_uuid())").update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("permission denied");
  }

  @Test
  void rn04_movimentacaoEhImutavelAteParaODonoDoSchema() throws Exception {
    Ator operador = ator(Papel.OPERADOR);
    UUID deposito = novoDeposito(operador);
    entrada(operador, deposito, novoProduto(), "L1", null, 5);
    assertThatThrownBy(() ->
            DONO.sql("UPDATE movimentacao SET quantidade = 999 WHERE deposito_id = :d")
                .param("d", deposito)
                .update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("somente inclusão");
    assertThatThrownBy(() ->
            DONO.sql("DELETE FROM movimentacao WHERE deposito_id = :d")
                .param("d", deposito)
                .update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("somente inclusão");
    assertThatThrownBy(() -> DONO.sql("TRUNCATE auditoria").update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("somente inclusão");
  }

  @Test
  void rn01_oBancoRecusaSaldoNegativoMesmoSemAAplicacao() throws Exception {
    Ator operador = ator(Papel.OPERADOR);
    UUID deposito = novoDeposito(operador);
    entrada(operador, deposito, novoProduto(), "L1", LocalDate.now().plusDays(10), 5);
    assertThatThrownBy(() ->
            app.sql("UPDATE saldo SET quantidade = -1 WHERE deposito_id = :d")
                .param("d", deposito)
                .update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("saldo_quantidade_nao_negativa");
    assertThatThrownBy(() ->
            app.sql("UPDATE saldo SET reservado = quantidade + 1 WHERE deposito_id = :d")
                .param("d", deposito)
                .update())
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .hasMessageContaining("saldo_reservado_valido");
  }
}
