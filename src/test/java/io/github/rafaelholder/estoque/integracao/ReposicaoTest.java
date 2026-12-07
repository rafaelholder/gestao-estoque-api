package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/** RN-07 de ponta a ponta: baixa -> outbox -> RabbitMQ -> consumidor -> e-mail (Mailpit). */
class ReposicaoTest extends TesteDeIntegracao {

  @Autowired RabbitTemplate rabbit;

  final Ator operador = ator(Papel.OPERADOR);

  long emailsCom(String termo) throws Exception {
    String url =
        "http://%s:%d/api/v1/search?query=%s"
            .formatted(
                MAILPIT.getHost(),
                MAILPIT.getMappedPort(8025),
                URLEncoder.encode(termo, StandardCharsets.UTF_8));
    try (HttpClient http = HttpClient.newHttpClient()) {
      String corpo =
          http.send(
                  HttpRequest.newBuilder(URI.create(url)).build(),
                  HttpResponse.BodyHandlers.ofString())
              .body();
      return json.readTree(corpo).path("messages").size();
    }
  }

  String skuDe(UUID produto) {
    return DONO.sql("SELECT sku FROM produto WHERE id = :id")
        .param("id", produto)
        .query(String.class)
        .single();
  }

  @Test
  void rn07_cruzarOPontoDeReposicaoGeraUmEmailSo() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto(10, false);
    String sku = skuDe(produto);
    entrada(operador, deposito, produto, "L1", null, 15);
    String saida = "/api/v1/depositos/" + deposito + "/saidas";
    enviar(operador, saida, corpo("produtoId", produto, "quantidade", 6));
    await().atMost(Duration.ofSeconds(15)).until(() -> emailsCom(sku) == 1);

    enviar(operador, saida, corpo("produtoId", produto, "quantidade", 1));
    Thread.sleep(1500);
    assertThat(emailsCom(sku)).isEqualTo(1);
    assertThat(
            DONO.sql(
                    "SELECT count(*) FROM outbox WHERE agregado_id = :p AND publicado_em IS NOT NULL")
                .param("p", produto)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void consumidorIgnoraEventoRepetido() throws Exception {
    String sku = "DUP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    String corpo =
        json.writeValueAsString(
            corpo(
                "depositoId",
                UUID.randomUUID(),
                "produtoId",
                UUID.randomUUID(),
                "sku",
                sku,
                "nome",
                "Teste",
                "disponivel",
                1,
                "pontoReposicao",
                5));
    Message mensagem =
        MessageBuilder.withBody(corpo.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .setMessageId(UUID.randomUUID().toString())
            .build();
    rabbit.send("estoque.eventos", "estoque.reposicao-necessaria", mensagem);
    rabbit.send("estoque.eventos", "estoque.reposicao-necessaria", mensagem);
    await().atMost(Duration.ofSeconds(15)).until(() -> emailsCom(sku) >= 1);
    Thread.sleep(1500);
    assertThat(emailsCom(sku)).isEqualTo(1);
  }
}
