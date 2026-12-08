package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class ProdutoTest extends TesteDeIntegracao {

  final Ator gestor = ator(Papel.GESTOR);
  final Ator operador = ator(Papel.OPERADOR);

  String skuNovo() {
    return "sku-" + UUID.randomUUID().toString().substring(0, 8);
  }

  ResultActions criar(String sku) throws Exception {
    return enviar(
        gestor,
        "/api/v1/produtos",
        null,
        corpo(
            "sku",
            sku,
            "nome",
            "Café torrado 500 g",
            "unidadeMedida",
            "UN",
            "pontoReposicao",
            20,
            "controlaValidade",
            true));
  }

  ResultActions atualizar(String id, String ifMatch, Object corpo) throws Exception {
    var req =
        put("/api/v1/produtos/" + id)
            .with(token(gestor))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(corpo));
    if (ifMatch != null) {
      req.header("If-Match", ifMatch);
    }
    return mvc.perform(req);
  }

  @Test
  void cadastroNormalizaSkuEDevolveLocationEETag() throws Exception {
    String sku = skuNovo();
    criar(sku)
        .andExpect(status().isCreated())
        .andExpect(header().string("ETag", "\"0\""))
        .andExpect(
            header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/produtos/")))
        .andExpect(jsonPath("$.sku").value(sku.toUpperCase()));
    criar(sku.toUpperCase())
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.codigo").value("sku-duplicado"))
        .andExpect(jsonPath("$.regra").value("CAD-01"));
  }

  @Test
  void skuInvalidoEhRecusadoComOCampo() throws Exception {
    criar("sku com espaço")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.erros[0].campo").value("sku"));
  }

  @Test
  void lockOtimistaComETagEIfMatch() throws Exception {
    String id = corpoDe(criar(skuNovo())).path("id").asString();
    var mudanca =
        corpo(
            "nome",
            "Café torrado 1 kg",
            "pontoReposicao",
            30,
            "controlaValidade",
            true,
            "ativo",
            true);
    atualizar(id, null, mudanca)
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.codigo").value("if-match-obrigatorio"));
    atualizar(id, "\"0\"", mudanca)
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"1\""))
        .andExpect(jsonPath("$.pontoReposicao").value(30));
    // Segunda pessoa, ainda com a versão 0 na tela: não sobrescreve.
    atualizar(
            id,
            "\"0\"",
            corpo(
                "nome",
                "Outro nome",
                "pontoReposicao",
                1,
                "controlaValidade",
                false,
                "ativo",
                true))
        .andExpect(status().isPreconditionFailed())
        .andExpect(jsonPath("$.codigo").value("versao-desatualizada"));
    consultar(operador, "/api/v1/produtos/" + id)
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"1\""))
        .andExpect(jsonPath("$.nome").value("Café torrado 1 kg"));
  }

  @Test
  void versaoNoTetoDoLongOuNegativaEhDesatualizadaSemEstourar() throws Exception {
    String id = corpoDe(criar(skuNovo())).path("id").asString();
    var mudanca =
        corpo("nome", "Outro", "pontoReposicao", 1, "controlaValidade", false, "ativo", true);
    for (String ifMatch :
        new String[] {"\"9223372036854775807\"", "\"-1\"", "\"99999999999999999999\""}) {
      atualizar(id, ifMatch, mudanca)
          .andExpect(status().isPreconditionFailed())
          .andExpect(jsonPath("$.codigo").value("versao-desatualizada"));
    }
    consultar(operador, "/api/v1/produtos/" + id).andExpect(header().string("ETag", "\"0\""));
  }

  @Test
  void limiteDePaginaForaDaFaixaEhRecusadoNaEntrada() throws Exception {
    consultar(operador, "/api/v1/produtos?limite=0").andExpect(status().isBadRequest());
    consultar(operador, "/api/v1/produtos?limite=101").andExpect(status().isBadRequest());
    consultar(operador, "/api/v1/produtos?limite=2147483647").andExpect(status().isBadRequest());
  }

  @Test
  void buscaPorTrechoEPaginaPorSku() throws Exception {
    String marca = "Marca" + UUID.randomUUID().toString().substring(0, 6);
    for (int i = 0; i < 3; i++) {
      enviar(
              gestor,
              "/api/v1/produtos",
              null,
              corpo(
                  "sku",
                  skuNovo(),
                  "nome",
                  "Biscoito " + marca + " " + i,
                  "unidadeMedida",
                  "UN",
                  "pontoReposicao",
                  0,
                  "controlaValidade",
                  false))
          .andExpect(status().isCreated());
    }
    JsonNode p1 = corpoDe(consultar(operador, "/api/v1/produtos?limite=2&busca=" + marca));
    assertThat(p1.path("itens")).hasSize(2);
    JsonNode p2 =
        corpoDe(
            consultar(
                operador,
                "/api/v1/produtos?limite=2&busca="
                    + marca
                    + "&cursor="
                    + p1.path("proximoCursor").asString()));
    assertThat(p2.path("itens")).hasSize(1);
    assertThat(p2.path("proximoCursor").isNull()).isTrue();
  }

  @Test
  void curingasDoLikeNaBuscaSaoTratadosComoTexto() throws Exception {
    JsonNode r =
        corpoDe(
            consultar(operador, "/api/v1/produtos?busca=%25%25%25&limite=5")
                .andExpect(status().isOk()));
    assertThat(r.path("itens")).isEmpty();
  }

  @Test
  void produtoInativoNaoMovimenta() throws Exception {
    String id = corpoDe(criar(skuNovo())).path("id").asString();
    atualizar(
            id,
            "\"0\"",
            corpo(
                "nome",
                "Descontinuado",
                "pontoReposicao",
                0,
                "controlaValidade",
                false,
                "ativo",
                false))
        .andExpect(status().isOk());
    UUID deposito = novoDeposito(operador);
    enviar(
            operador,
            "/api/v1/depositos/" + deposito + "/entradas",
            corpo("produtoId", id, "lote", "L1", "quantidade", 1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.codigo").value("produto-inativo"));
  }
}
