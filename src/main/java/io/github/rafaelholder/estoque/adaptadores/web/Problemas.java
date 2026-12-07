package io.github.rafaelholder.estoque.adaptadores.web;

import java.net.URI;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Fábrica de problem+json (RFC 9457) com tipo estável e id de correlação. */
public final class Problemas {

  private Problemas() {}

  public static ProblemDetail criar(
      HttpStatusCode status, String codigo, String titulo, String detalhe) {
    ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
    problema.setType(URI.create("urn:estoque:problema:" + codigo));
    problema.setTitle(titulo);
    problema.setProperty("codigo", codigo);
    return comCorrelacao(problema);
  }

  public static ProblemDetail comCorrelacao(ProblemDetail problema) {
    String correlacao = MDC.get(CorrelationIdFiltro.MDC_CHAVE);
    if (correlacao != null) {
      problema.setProperty("correlationId", correlacao);
    }
    return problema;
  }
}
