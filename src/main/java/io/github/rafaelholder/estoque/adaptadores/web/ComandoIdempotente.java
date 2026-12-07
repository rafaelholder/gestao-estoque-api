package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.comando.ExecutorDeComandos;
import io.github.rafaelholder.estoque.aplicacao.comando.RespostaDeComando;
import io.github.rafaelholder.estoque.dominio.Usuario;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * RN-08 na borda HTTP: exige o cabeçalho Idempotency-Key e identifica a requisição pelo hash de
 * método, caminho e corpo. Mesma chave e mesmo hash devolvem a resposta original (com o cabeçalho
 * Idempotent-Replayed); mesma chave e hash diferente é erro.
 */
@Component
class ComandoIdempotente {

  static final String CABECALHO = "Idempotency-Key";
  private static final Pattern FORMATO = Pattern.compile("[A-Za-z0-9_-]{8,80}");
  private static final MediaType JSON_UTF8 =
      new MediaType("application", "json", StandardCharsets.UTF_8);

  private final ExecutorDeComandos executor;
  private final ObjectMapper json;

  ComandoIdempotente(ExecutorDeComandos executor, ObjectMapper json) {
    this.executor = executor;
    this.json = json;
  }

  ResponseEntity<String> executar(
      HttpServletRequest requisicao,
      Usuario usuario,
      String chave,
      Object corpo,
      HttpStatus status,
      Supplier<?> comando) {
    if (chave == null || !FORMATO.matcher(chave).matches()) {
      throw new ChaveDeIdempotenciaInvalidaException();
    }
    String assinatura =
        requisicao.getMethod()
            + " "
            + requisicao.getRequestURI()
            + "\n"
            + (corpo == null ? "" : json.writeValueAsString(corpo));
    RespostaDeComando resposta =
        executor.executar(usuario.id(), chave, sha256(assinatura), status.value(), comando);
    ResponseEntity.BodyBuilder construtor =
        ResponseEntity.status(resposta.status()).contentType(JSON_UTF8);
    if (resposta.repetida()) {
      construtor.header("Idempotent-Replayed", "true");
    }
    return construtor.body(resposta.corpoJson());
  }

  static String sha256(String texto) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static class ChaveDeIdempotenciaInvalidaException extends RuntimeException {
    ChaveDeIdempotenciaInvalidaException() {
      super(
          "Envie o cabeçalho Idempotency-Key com 8 a 80 caracteres (letras, números, - ou _)."
              + " Use um valor novo, como um UUID, para cada operação.");
    }
  }
}
