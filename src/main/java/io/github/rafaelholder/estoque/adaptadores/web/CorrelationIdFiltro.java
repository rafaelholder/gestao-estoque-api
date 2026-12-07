package io.github.rafaelholder.estoque.adaptadores.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Dá a cada requisição um id de correlação (aceita o do cliente se for bem formado, para não
 * permitir injeção em log) e o devolve no cabeçalho. Ele aparece nos logs, na auditoria e nos
 * erros, ligando as três coisas.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFiltro extends OncePerRequestFilter {

  public static final String CABECALHO = "X-Correlation-Id";
  public static final String MDC_CHAVE = "correlationId";
  private static final Pattern FORMATO = Pattern.compile("[A-Za-z0-9-]{8,64}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest requisicao, HttpServletResponse resposta, FilterChain cadeia)
      throws ServletException, IOException {
    String recebido = requisicao.getHeader(CABECALHO);
    String id =
        recebido != null && FORMATO.matcher(recebido).matches()
            ? recebido
            : UUID.randomUUID().toString();
    MDC.put(MDC_CHAVE, id);
    resposta.setHeader(CABECALHO, id);
    try {
      cadeia.doFilter(requisicao, resposta);
    } finally {
      MDC.remove(MDC_CHAVE);
      MDC.remove("usuarioId");
    }
  }
}
