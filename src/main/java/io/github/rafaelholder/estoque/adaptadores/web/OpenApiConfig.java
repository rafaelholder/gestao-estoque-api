package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.adaptadores.seguranca.SegurancaProperties;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger UI com login no Keycloak (Authorization Code + PKCE, sem segredo no navegador). */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

  @Bean
  OpenAPI documentacao(SegurancaProperties props) {
    String base = props.issuer() + "/protocol/openid-connect";
    SecurityScheme keycloak =
        new SecurityScheme()
            .type(SecurityScheme.Type.OAUTH2)
            .flows(
                new OAuthFlows()
                    .authorizationCode(
                        new OAuthFlow()
                            .authorizationUrl(base + "/auth")
                            .tokenUrl(base + "/token")));
    return new OpenAPI()
        .info(
            new Info()
                .title("Gestão de Estoque API")
                .version("v1")
                .description(
                    "Regras de negócio em docs/regras-de-negocio.md. Erros em problem+json com o"
                        + " campo 'regra'. Comandos exigem o cabeçalho Idempotency-Key.")
                .license(new License().name("MIT")))
        .components(new Components().addSecuritySchemes("keycloak", keycloak))
        .addSecurityItem(new SecurityRequirement().addList("keycloak"));
  }
}
