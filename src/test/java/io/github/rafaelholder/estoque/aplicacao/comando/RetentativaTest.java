package io.github.rafaelholder.estoque.aplicacao.comando;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.PessimisticLockingFailureException;

class RetentativaTest {

  static RuntimeException erroSql(String estado) {
    return new PessimisticLockingFailureException("simulado", new SQLException("x", estado));
  }

  @Test
  void repeteDeadlockEDevolveOResultadoDaSegundaTentativa() {
    AtomicInteger chamadas = new AtomicInteger();
    String resultado =
        new Retentativa(3)
            .executar(() -> {
              if (chamadas.incrementAndGet() == 1) {
                throw erroSql("40P01");
              }
              return "ok";
            });
    assertThat(resultado).isEqualTo("ok");
    assertThat(chamadas).hasValue(2);
  }

  @Test
  void desisteDepoisDoMaximo() {
    AtomicInteger chamadas = new AtomicInteger();
    assertThatThrownBy(() ->
            new Retentativa(3)
                .executar(() -> {
                  chamadas.incrementAndGet();
                  throw erroSql("40001");
                }))
        .isInstanceOf(PessimisticLockingFailureException.class);
    assertThat(chamadas).hasValue(3);
  }

  @Test
  void naoRepeteErroQueNaoEhTransitorio() {
    AtomicInteger chamadas = new AtomicInteger();
    assertThatThrownBy(() ->
            new Retentativa(3)
                .executar(() -> {
                  chamadas.incrementAndGet();
                  throw erroSql("23505");
                }))
        .isInstanceOf(PessimisticLockingFailureException.class);
    assertThat(chamadas).hasValue(1);
  }

  @Test
  void encontraOSqlStateNaCadeiaDeCausas() {
    assertThat(Retentativa.sqlState(new RuntimeException(erroSql("55P03")))).isEqualTo("55P03");
    assertThat(Retentativa.sqlState(new RuntimeException("sem sql"))).isNull();
  }

  @Test
  void exigeAoMenosUmaTentativa() {
    assertThatThrownBy(() -> new Retentativa(0)).isInstanceOf(IllegalArgumentException.class);
  }
}
