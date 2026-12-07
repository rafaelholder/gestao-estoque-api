package io.github.rafaelholder.estoque.adaptadores.mensageria;

import io.github.rafaelholder.estoque.aplicacao.porta.OutboxPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.OutboxPorta.EventoPendente;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publica o outbox no RabbitMQ com confirmação do broker. Entrega "pelo menos uma vez": se a
 * transação cair depois do envio, o evento sai de novo, e o consumidor descarta a repetição pelo id
 * (tabela evento_processado). Se o broker estiver fora, o evento fica pendente e sai depois.
 */
@Component
public class OutboxPublicador {

  private static final Logger LOG = LoggerFactory.getLogger(OutboxPublicador.class);
  private static final int LOTE = 50;

  private final OutboxPorta outbox;
  private final RabbitTemplate rabbit;
  private final TransactionTemplate transacao;

  public OutboxPublicador(
      OutboxPorta outbox, RabbitTemplate rabbit, TransactionTemplate transacao) {
    this.outbox = outbox;
    this.rabbit = rabbit;
    this.transacao = transacao;
  }

  /** Devolve quantos eventos foram publicados. */
  public int publicarPendentes() {
    Integer publicados =
        transacao.execute(status -> {
          List<EventoPendente> eventos = outbox.travarPendentes(LOTE);
          int enviados = 0;
          for (EventoPendente evento : eventos) {
            try {
              enviar(evento);
              outbox.marcarPublicado(evento.id());
              enviados++;
            } catch (AmqpException e) {
              LOG.warn("Broker indisponível; evento {} fica pendente", evento.id());
              outbox.registrarFalha(evento.id());
              break;
            }
          }
          return enviados;
        });
    return publicados == null ? 0 : publicados;
  }

  private void enviar(EventoPendente evento) {
    Message mensagem =
        MessageBuilder.withBody(evento.payload().getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .setContentEncoding("UTF-8")
            .setMessageId(evento.id().toString())
            .setType(evento.tipo())
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build();
    rabbit.invoke(operacoes -> {
      operacoes.send(RabbitConfig.EXCHANGE, evento.tipo(), mensagem);
      operacoes.waitForConfirmsOrDie(5_000);
      return null;
    });
  }
}
