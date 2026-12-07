package io.github.rafaelholder.estoque.adaptadores.mensageria;

import io.github.rafaelholder.estoque.aplicacao.porta.EventoProcessadoPorta;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * RN-07: avisa compras por e-mail. Consumidor idempotente: o id do evento entra na inbox na mesma
 * transação; evento repetido não gera segundo e-mail.
 */
@Component
class ReposicaoConsumidor {

  static final String CONSUMIDOR = "email-reposicao";

  private final EventoProcessadoPorta inbox;
  private final JavaMailSender email;
  private final ObjectMapper json;
  private final ReposicaoProperties props;

  ReposicaoConsumidor(
      EventoProcessadoPorta inbox,
      JavaMailSender email,
      ObjectMapper json,
      ReposicaoProperties props) {
    this.inbox = inbox;
    this.email = email;
    this.json = json;
    this.props = props;
  }

  @RabbitListener(queues = RabbitConfig.FILA_REPOSICAO)
  @Transactional
  public void receber(Message mensagem) {
    UUID eventoId = UUID.fromString(mensagem.getMessageProperties().getMessageId());
    if (!inbox.registrarSeNovo(eventoId, CONSUMIDOR)) {
      return;
    }
    JsonNode evento = json.readTree(new String(mensagem.getBody(), StandardCharsets.UTF_8));
    SimpleMailMessage aviso = new SimpleMailMessage();
    aviso.setFrom(props.remetente());
    aviso.setTo(props.destino());
    aviso.setSubject("[Estoque] Reposição necessária: %s".formatted(evento.path("sku").asString()));
    aviso.setText(
        """
        O disponível do produto %s (%s) no depósito %s caiu para %d, abaixo do ponto de reposição (%d).

        Evento: %s
        """
            .formatted(
                evento.path("sku").asString(),
                evento.path("nome").asString(),
                evento.path("depositoId").asString(),
                evento.path("disponivel").asLong(),
                evento.path("pontoReposicao").asLong(),
                eventoId));
    email.send(aviso);
  }
}
