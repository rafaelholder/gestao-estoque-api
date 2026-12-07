package io.github.rafaelholder.estoque.adaptadores.seguranca;

import io.github.rafaelholder.estoque.adaptadores.web.Problemas;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.ObjectMapper;

/** 401 e 403 também em problem+json, sem revelar por que o token foi recusado. */
final class RespostasDeSeguranca {

  private RespostasDeSeguranca() {}

  static AuthenticationEntryPoint naoAutenticado(ObjectMapper json) {
    return (requisicao, resposta, erro) -> {
      resposta.setHeader("WWW-Authenticate", "Bearer");
      escrever(
          resposta,
          json,
          Problemas.criar(
              HttpStatus.UNAUTHORIZED,
              "nao-autenticado",
              "Não autenticado",
              "Envie um token de acesso válido no cabeçalho Authorization: Bearer."));
    };
  }

  static AccessDeniedHandler semPermissao(ObjectMapper json) {
    return (requisicao, resposta, erro) ->
        escrever(
            resposta,
            json,
            Problemas.criar(
                HttpStatus.FORBIDDEN,
                "acesso-negado",
                "Acesso negado",
                "Seu papel não permite esta operação."));
  }

  private static void escrever(HttpServletResponse resposta, ObjectMapper json, ProblemDetail p)
      throws IOException {
    resposta.setStatus(p.getStatus());
    resposta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    resposta.setCharacterEncoding("UTF-8");
    resposta.getWriter().write(json.writeValueAsString(p));
  }
}
