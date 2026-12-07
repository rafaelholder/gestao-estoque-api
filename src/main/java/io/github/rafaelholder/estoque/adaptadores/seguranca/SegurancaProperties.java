package io.github.rafaelholder.estoque.adaptadores.seguranca;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * issuer é o endereço público do Keycloak (o que vai no "iss" do token). jwkSetUri é por onde a API
 * busca as chaves; dentro do Docker é o endereço interno. Os dois diferem de propósito (ADR 0005).
 */
@ConfigurationProperties("estoque.seguranca")
public record SegurancaProperties(
    @DefaultValue("http://localhost:8180/realms/estoque") String issuer,
    String jwkSetUri,
    @DefaultValue("estoque-api") String audiencia,
    @DefaultValue("120") int requisicoesPorMinuto) {

  public String jwkSetUriEfetiva() {
    return jwkSetUri == null || jwkSetUri.isBlank()
        ? issuer + "/protocol/openid-connect/certs"
        : jwkSetUri;
  }
}
