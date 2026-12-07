package io.github.rafaelholder.estoque.aplicacao.comando;

import io.github.rafaelholder.estoque.aplicacao.porta.IdempotenciaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.IdempotenciaPorta.RegistroIdempotente;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Roda um comando com idempotência (RN-08) e retentativa, nesta ordem de fora para dentro:
 *
 * <pre>
 * retentativa -> transação -> reserva da Idempotency-Key -> comando -> grava a resposta
 * </pre>
 *
 * A chave é gravada na mesma transação do comando. Se o comando falhar, a transação desfaz tudo,
 * inclusive a chave, e o cliente pode tentar de novo com a mesma chave. Duas requisições
 * simultâneas com a mesma chave: o índice único faz a segunda esperar a primeira terminar e então
 * devolver a mesma resposta.
 */
@Component
public class ExecutorDeComandos {

  private final TransactionTemplate transacao;
  private final IdempotenciaPorta idempotencia;
  private final ObjectMapper json;
  private final Retentativa retentativa = new Retentativa(3);

  public ExecutorDeComandos(
      TransactionTemplate transacao, IdempotenciaPorta idempotencia, ObjectMapper json) {
    this.transacao = transacao;
    this.idempotencia = idempotencia;
    this.json = json;
  }

  public RespostaDeComando executar(
      String usuarioId,
      String chave,
      String hashRequisicao,
      int statusSucesso,
      Supplier<?> comando) {
    return retentativa.executar(() ->
        transacao.execute(status -> {
          if (!idempotencia.reservar(usuarioId, chave, hashRequisicao)) {
            return repetir(usuarioId, chave, hashRequisicao);
          }
          String corpo = json.writeValueAsString(comando.get());
          idempotencia.concluir(usuarioId, chave, statusSucesso, corpo);
          return new RespostaDeComando(statusSucesso, corpo, false);
        }));
  }

  /** Comando sem chave de idempotência, mas com transação e retentativa. */
  public <T> T emTransacao(Supplier<T> comando) {
    return retentativa.executar(() -> transacao.execute(status -> comando.get()));
  }

  private RespostaDeComando repetir(String usuarioId, String chave, String hashRequisicao) {
    RegistroIdempotente registro =
        idempotencia
            .buscar(usuarioId, chave)
            .orElseThrow(() -> new IllegalStateException("Chave sumiu após conflito: " + chave));
    if (!registro.hashRequisicao().equals(hashRequisicao)) {
      throw new RegraDeNegocioException(
          Violacao.IDEMPOTENCIA_CORPO_DIFERENTE,
          "Esta Idempotency-Key já foi usada com outra requisição. Gere uma chave nova.");
    }
    return new RespostaDeComando(registro.statusHttp(), registro.resposta(), true);
  }
}
