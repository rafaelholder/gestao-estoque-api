package io.github.rafaelholder.estoque.adaptadores.seguranca;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import tools.jackson.databind.ObjectMapper;

/**
 * API sem estado: só token Bearer (JWT do Keycloak), sem sessão e sem cookie, por isso sem CSRF.
 * Tudo que não está liberado aqui é negado (deny by default).
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SegurancaConfig {

  @Bean
  SecurityFilterChain cadeiaDaApi(
      HttpSecurity http, JwtDecoder decodificador, SegurancaProperties props, ObjectMapper json)
      throws Exception {
    JwtAuthenticationConverter conversor = new JwtAuthenticationConverter();
    conversor.setJwtGrantedAuthoritiesConverter(new PapeisDoKeycloak());
    conversor.setPrincipalClaimName("sub");

    // CSRF desligado de propósito: sem sessão nem cookie, o navegador não anexa credencial
    // sozinho; o token Bearer vai no cabeçalho, que outro site não consegue definir. Alerta
    // java/spring-disabled-csrf-protection do CodeQL dispensado com esta justificativa
    // (docs/seguranca.md, seção "O que fica de fora").
    http.csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a ->
            a.requestMatchers(
                    "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                .permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers("/api/**")
                .authenticated()
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(o ->
            o.jwt(j -> j.decoder(decodificador).jwtAuthenticationConverter(conversor))
                .authenticationEntryPoint(RespostasDeSeguranca.naoAutenticado(json))
                .accessDeniedHandler(RespostasDeSeguranca.semPermissao(json)))
        .exceptionHandling(e ->
            e.authenticationEntryPoint(RespostasDeSeguranca.naoAutenticado(json))
                .accessDeniedHandler(RespostasDeSeguranca.semPermissao(json)))
        .headers(h ->
            h.addHeaderWriter(
                new DelegatingRequestMatcherHeaderWriter(
                    PathPatternRequestMatcher.withDefaults().matcher("/api/**"),
                    new StaticHeadersWriter(
                        "Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))))
        .addFilterAfter(
            new LimiteDeRequisicoesFiltro(props.requisicoesPorMinuto(), json),
            BearerTokenAuthenticationFilter.class);
    return http.build();
  }

  /**
   * Valida assinatura (chaves do JWKS), expiração, emissor e audiência. Sem a audiência, um token
   * emitido pelo mesmo Keycloak para outro sistema seria aceito aqui.
   */
  @Bean
  JwtDecoder decodificadorJwt(SegurancaProperties props) {
    NimbusJwtDecoder decodificador =
        NimbusJwtDecoder.withJwkSetUri(props.jwkSetUriEfetiva()).build();
    OAuth2TokenValidator<Jwt> audiencia =
        jwt ->
            jwt.getAudience() != null && jwt.getAudience().contains(props.audiencia())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Audiência inválida", null));
    decodificador.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            List.of(JwtValidators.createDefaultWithIssuer(props.issuer()), audiencia)));
    return decodificador;
  }
}
