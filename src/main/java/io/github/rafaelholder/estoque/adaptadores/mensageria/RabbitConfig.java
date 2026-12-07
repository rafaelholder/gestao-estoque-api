package io.github.rafaelholder.estoque.adaptadores.mensageria;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topologia: estoque.eventos (topic) entrega na fila de reposição. Mensagem que falha depois das
 * retentativas vai para a fila de mensagens mortas (DLQ) em vez de voltar para a fila para sempre.
 */
@Configuration(proxyBeanMethods = false)
class RabbitConfig {

  static final String EXCHANGE = "estoque.eventos";
  static final String EXCHANGE_DLX = "estoque.eventos.dlx";
  static final String FILA_REPOSICAO = "estoque.reposicao";
  static final String FILA_REPOSICAO_DLQ = "estoque.reposicao.dlq";

  @Bean
  Declarables topologia() {
    TopicExchange eventos = new TopicExchange(EXCHANGE, true, false);
    DirectExchange mortas = new DirectExchange(EXCHANGE_DLX, true, false);
    Queue reposicao =
        QueueBuilder.durable(FILA_REPOSICAO)
            .deadLetterExchange(EXCHANGE_DLX)
            .deadLetterRoutingKey(FILA_REPOSICAO_DLQ)
            .build();
    Queue reposicaoDlq = QueueBuilder.durable(FILA_REPOSICAO_DLQ).build();
    Binding ligacao =
        BindingBuilder.bind(reposicao).to(eventos).with("estoque.reposicao-necessaria");
    Binding ligacaoDlq = BindingBuilder.bind(reposicaoDlq).to(mortas).with(FILA_REPOSICAO_DLQ);
    return new Declarables(eventos, mortas, reposicao, reposicaoDlq, ligacao, ligacaoDlq);
  }
}
