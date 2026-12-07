package io.github.rafaelholder.estoque.adaptadores.seguranca;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.rafaelholder.estoque.adaptadores.web.Problemas;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Limite de requisições por usuário (OWASP API4): balde de fichas em memória. Os baldes ociosos
 * saem do cache, então a memória fica limitada mesmo com muitos usuários. Com várias instâncias, o
 * limite vale por instância (ver docs/seguranca.md).
 */
class LimiteDeRequisicoesFiltro extends OncePerRequestFilter {

  private final int porMinuto;
  private final ObjectMapper json;
  private final Cache<String, Bucket> baldes =
      Caffeine.newBuilder().expireAfterAccess(Duration.ofMinutes(10)).maximumSize(100_000).build();

  LimiteDeRequisicoesFiltro(int porMinuto, ObjectMapper json) {
    this.porMinuto = porMinuto;
    this.json = json;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest requisicao, HttpServletResponse resposta, FilterChain cadeia)
      throws ServletException, IOException {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || auth.getName() == null) {
      cadeia.doFilter(requisicao, resposta);
      return;
    }
    MDC.put("usuarioId", auth.getName());
    Bucket balde = baldes.get(auth.getName(), k -> novoBalde());
    ConsumptionProbe sonda = balde.tryConsumeAndReturnRemaining(1);
    if (sonda.isConsumed()) {
      resposta.setHeader("X-RateLimit-Remaining", String.valueOf(sonda.getRemainingTokens()));
      cadeia.doFilter(requisicao, resposta);
      return;
    }
    long segundos = Math.max(1, Duration.ofNanos(sonda.getNanosToWaitForRefill()).toSeconds());
    ProblemDetail problema =
        Problemas.criar(
            HttpStatus.TOO_MANY_REQUESTS,
            "limite-de-requisicoes",
            "Limite de requisições",
            "Você passou de %d requisições por minuto. Tente de novo em %d s."
                .formatted(porMinuto, segundos));
    resposta.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    resposta.setHeader("Retry-After", String.valueOf(segundos));
    resposta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    resposta.setCharacterEncoding("UTF-8");
    resposta.getWriter().write(json.writeValueAsString(problema));
  }

  private Bucket novoBalde() {
    return Bucket.builder()
        .addLimit(
            Bandwidth.builder()
                .capacity(porMinuto)
                .refillGreedy(porMinuto, Duration.ofMinutes(1))
                .build())
        .build();
  }
}
