package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.comando.Retentativa;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.VersaoDesatualizadaException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Todo erro sai como problem+json em pt-BR, sem stack trace e sem detalhe interno (nome de classe,
 * SQL), com o id de correlação para achar o log correspondente.
 */
@RestControllerAdvice
class TratadorDeErros extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(TratadorDeErros.class);

  /** SQLStates de concorrência ou tempo esgotado: o cliente pode tentar de novo. */
  private static final Set<String> OCUPADO = Set.of("40001", "40P01", "55P03", "57014");

  private static final Set<Violacao> CONFLITOS =
      Set.of(
          Violacao.SKU_DUPLICADO,
          Violacao.ESTORNO_JA_REALIZADO,
          Violacao.AJUSTE_NAO_PENDENTE,
          Violacao.RESERVA_NAO_ATIVA);

  @ExceptionHandler(RegraDeNegocioException.class)
  ProblemDetail regraDeNegocio(RegraDeNegocioException e) {
    Violacao v = e.violacao();
    HttpStatus status =
        CONFLITOS.contains(v) ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT;
    ProblemDetail problema = Problemas.criar(status, v.codigo(), v.titulo(), e.getMessage());
    problema.setProperty("regra", v.regra());
    return problema;
  }

  @ExceptionHandler(RecursoNaoEncontradoException.class)
  ProblemDetail naoEncontrado(RecursoNaoEncontradoException e) {
    return Problemas.criar(
        HttpStatus.NOT_FOUND, "nao-encontrado", "Não encontrado", e.getMessage());
  }

  @ExceptionHandler(VersaoDesatualizadaException.class)
  ProblemDetail versao(VersaoDesatualizadaException e) {
    return Problemas.criar(
        HttpStatus.PRECONDITION_FAILED,
        "versao-desatualizada",
        "Versão desatualizada",
        e.getMessage());
  }

  @ExceptionHandler(PreCondicaoAusenteException.class)
  ProblemDetail preCondicao(PreCondicaoAusenteException e) {
    return Problemas.criar(
        HttpStatus.PRECONDITION_REQUIRED,
        "if-match-obrigatorio",
        "If-Match obrigatório",
        e.getMessage());
  }

  @ExceptionHandler(ComandoIdempotente.ChaveDeIdempotenciaInvalidaException.class)
  ProblemDetail chaveInvalida(RuntimeException e) {
    ProblemDetail p =
        Problemas.criar(
            HttpStatus.BAD_REQUEST,
            "idempotency-key-obrigatoria",
            "Idempotency-Key ausente ou inválida",
            e.getMessage());
    p.setProperty("regra", "RN-08");
    return p;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail argumentoInvalido(IllegalArgumentException e) {
    return Problemas.criar(
        HttpStatus.BAD_REQUEST, "requisicao-invalida", "Requisição inválida", e.getMessage());
  }

  @ExceptionHandler(AccessDeniedException.class)
  ProblemDetail acessoNegado(AccessDeniedException e) {
    return Problemas.criar(
        HttpStatus.FORBIDDEN,
        "acesso-negado",
        "Acesso negado",
        "Seu papel não permite esta operação.");
  }

  @ExceptionHandler(DataAccessException.class)
  ResponseEntity<ProblemDetail> banco(DataAccessException e) {
    String estado = Retentativa.sqlState(e);
    if (estado != null && OCUPADO.contains(estado)) {
      LOG.warn("Recurso ocupado (SQLState {})", estado);
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
          .header(HttpHeaders.RETRY_AFTER, "1")
          .body(
              Problemas.criar(
                  HttpStatus.SERVICE_UNAVAILABLE,
                  "recurso-ocupado",
                  "Recurso ocupado",
                  "Muitas operações simultâneas no mesmo item. Tente de novo em instantes."));
    }
    return ResponseEntity.internalServerError().body(interno(e));
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail inesperado(Exception e) {
    return interno(e);
  }

  private static ProblemDetail interno(Exception e) {
    LOG.error("Erro não tratado", e);
    return Problemas.criar(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "erro-interno",
        "Erro interno",
        "Erro inesperado. Informe o correlationId ao suporte.");
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<Map<String, String>> erros =
        e.getBindingResult().getAllErrors().stream()
            .map(erro ->
                Map.of(
                    "campo",
                    erro instanceof FieldError f ? f.getField() : erro.getObjectName(),
                    "mensagem",
                    String.valueOf(erro.getDefaultMessage())))
            .toList();
    ProblemDetail p =
        Problemas.criar(
            HttpStatus.BAD_REQUEST,
            "dados-invalidos",
            "Dados inválidos",
            "Corrija os campos indicados.");
    p.setProperty("erros", erros);
    return ResponseEntity.badRequest().body(p);
  }

  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<Map<String, String>> erros =
        e.getParameterValidationResults().stream()
            .flatMap(r ->
                r.getResolvableErrors().stream()
                    .map(erro ->
                        Map.of(
                            "campo",
                            String.valueOf(r.getMethodParameter().getParameterName()),
                            "mensagem",
                            String.valueOf(erro.getDefaultMessage()))))
            .toList();
    ProblemDetail p =
        Problemas.criar(
            HttpStatus.BAD_REQUEST,
            "dados-invalidos",
            "Dados inválidos",
            "Corrija os parâmetros indicados.");
    p.setProperty("erros", erros);
    return ResponseEntity.badRequest().body(p);
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return ResponseEntity.badRequest()
        .body(
            Problemas.criar(
                HttpStatus.BAD_REQUEST,
                "corpo-invalido",
                "Corpo inválido",
                "JSON malformado, com tipo errado ou com campo não permitido."));
  }

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (body instanceof ProblemDetail p) {
      Problemas.comCorrelacao(p);
    }
    return super.createResponseEntity(body, headers, status, request);
  }
}
