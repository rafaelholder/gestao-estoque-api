package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import io.github.rafaelholder.estoque.dominio.Papel;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * Tokens de verdade, emitidos pelo mesmo realm do Docker Compose: prova a validação de assinatura,
 * emissor e audiência e o mapeamento de papéis do Keycloak, que os outros testes simulam.
 */
class KeycloakPontaAPontaTest extends TesteDeIntegracao {

  static final String SENHA = "senha-de-teste-" + UUID.randomUUID();
  static final String OPERADOR_ID = "5b0c4a52-6f1e-4b8e-9c1a-000000000001";
  static final String GESTOR_ID = "5b0c4a52-6f1e-4b8e-9c1a-000000000002";

  static final KeycloakContainer KEYCLOAK =
      new KeycloakContainer("quay.io/keycloak/keycloak:26.8.2")
          .withRealmImportFile("realm-estoque.json")
          .withEnv("KC_SENHA_OPERADOR", SENHA)
          .withEnv("KC_SENHA_GESTOR", SENHA)
          .withEnv("KC_SENHA_GESTOR2", SENHA)
          .withEnv("KC_SENHA_AUDITOR", SENHA);

  static {
    KEYCLOAK.start();
  }

  static String realm() {
    return KEYCLOAK.getAuthServerUrl() + "/realms/estoque";
  }

  @DynamicPropertySource
  static void keycloak(DynamicPropertyRegistry r) {
    r.add("estoque.seguranca.issuer", KeycloakPontaAPontaTest::realm);
    r.add("estoque.seguranca.jwk-set-uri", () -> realm() + "/protocol/openid-connect/certs");
  }

  static HttpResponse<String> pedirToken(String clientId, String usuario, String senha)
      throws Exception {
    String form =
        Map.of(
                "grant_type",
                "password",
                "client_id",
                clientId,
                "username",
                usuario,
                "password",
                senha)
            .entrySet()
            .stream()
            .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    try (HttpClient http = HttpClient.newHttpClient()) {
      return http.send(
          HttpRequest.newBuilder(URI.create(realm() + "/protocol/openid-connect/token"))
              .header("Content-Type", "application/x-www-form-urlencoded")
              .POST(HttpRequest.BodyPublishers.ofString(form))
              .build(),
          HttpResponse.BodyHandlers.ofString());
    }
  }

  String tokenDe(String usuario) throws Exception {
    HttpResponse<String> r = pedirToken("estoque-cli-dev", usuario, SENHA);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
    return json.readTree(r.body()).path("access_token").asString();
  }

  @Test
  void tokenRealDoKeycloakAcessaAApiComOPapelDoRealm() throws Exception {
    UUID deposito = novoDeposito(new Ator(OPERADOR_ID, Papel.OPERADOR));
    String token = tokenDe("operador");

    mvc.perform(get("/api/v1/depositos").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == '" + deposito + "')]").exists());
    // OPERADOR não lê a auditoria: o papel veio do token, não de uma simulação.
    mvc.perform(get("/api/v1/auditoria").header("Authorization", "Bearer " + token))
        .andExpect(status().isForbidden());
  }

  @Test
  void tokenAlteradoEhRecusado() throws Exception {
    String token = tokenDe("gestor");
    String[] partes = token.split(java.util.regex.Pattern.quote("."));
    JsonNode carga = json.readTree(java.util.Base64.getUrlDecoder().decode(partes[1]));
    assertThat(carga.path("sub").asString()).isEqualTo(GESTOR_ID);
    String cargaForjada =
        java.util.Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                json.writeValueAsString(
                        ((tools.jackson.databind.node.ObjectNode) carga).put("sub", OPERADOR_ID))
                    .getBytes(StandardCharsets.UTF_8));
    mvc.perform(
            get("/api/v1/depositos")
                .header(
                    "Authorization", "Bearer " + partes[0] + "." + cargaForjada + "." + partes[2]))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void tokenDeOutroClienteSemAAudienciaDaApiEhRecusado() throws Exception {
    // admin-cli do realm master: assinado por outro emissor e sem "estoque-api" na audiência.
    HttpResponse<String> r =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create(
                            KEYCLOAK.getAuthServerUrl()
                                + "/realms/master/protocol/openid-connect/token"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(
                        HttpRequest.BodyPublishers.ofString(
                            "grant_type=password&client_id=admin-cli&username="
                                + KEYCLOAK.getAdminUsername()
                                + "&password="
                                + KEYCLOAK.getAdminPassword()))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    String alheio = json.readTree(r.body()).path("access_token").asString();
    mvc.perform(get("/api/v1/depositos").header("Authorization", "Bearer " + alheio))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void senhaErradaNaoGeraToken() throws Exception {
    HttpResponse<String> r = pedirToken("estoque-cli-dev", "auditor", "errada");
    // RFC 6749, seção 5.2: credencial errada é 400 invalid_grant, sem dizer se o usuário existe.
    assertThat(r.statusCode()).isEqualTo(400);
    assertThat(r.body()).contains("invalid_grant").doesNotContain("auditor");
  }

  @Test
  void swaggerNaoPodeUsarSenhaDireto() throws Exception {
    assertThat(pedirToken("estoque-swagger", "operador", SENHA).statusCode()).isIn(400, 401);
  }
}
