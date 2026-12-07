package io.github.rafaelholder.estoque.adaptadores.agendamento;

import io.github.rafaelholder.estoque.adaptadores.mensageria.OutboxPublicador;
import io.github.rafaelholder.estoque.aplicacao.ReservaServico;
import io.github.rafaelholder.estoque.aplicacao.porta.IdempotenciaPorta;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Gatilhos de tempo. A lógica fica nos serviços; aqui só o "quando". */
@Component
class Tarefas {

  private static final Logger LOG = LoggerFactory.getLogger(Tarefas.class);

  private final OutboxPublicador outbox;
  private final ReservaServico reservas;
  private final IdempotenciaPorta idempotencia;
  private final Clock relogio;

  Tarefas(
      OutboxPublicador outbox,
      ReservaServico reservas,
      IdempotenciaPorta idempotencia,
      Clock relogio) {
    this.outbox = outbox;
    this.reservas = reservas;
    this.idempotencia = idempotencia;
    this.relogio = relogio;
  }

  @Scheduled(fixedDelayString = "${estoque.agendamento.outbox:2s}")
  void publicarOutbox() {
    outbox.publicarPendentes();
  }

  @Scheduled(fixedDelayString = "${estoque.agendamento.expiracao-reservas:30s}")
  void expirarReservas() {
    int expiradas = reservas.expirarVencidas(100);
    if (expiradas > 0) {
      LOG.info("{} reservas expiradas", expiradas);
    }
  }

  /** Chaves de idempotência valem 24 h; depois podem ser removidas. */
  @Scheduled(fixedDelayString = "${estoque.agendamento.limpeza-idempotencia:1h}")
  void limparIdempotencia() {
    idempotencia.removerAnterioresA(OffsetDateTime.now(relogio).minus(Duration.ofHours(24)));
  }
}
