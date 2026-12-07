package io.github.rafaelholder.estoque.dominio;

/** Uma regra de negócio foi violada. A mensagem é para gente ler (pt-BR, acionável). */
public class RegraDeNegocioException extends RuntimeException {

  private final Violacao violacao;

  public RegraDeNegocioException(Violacao violacao, String detalhe) {
    super(detalhe);
    this.violacao = violacao;
  }

  public RegraDeNegocioException(Violacao violacao) {
    this(violacao, violacao.titulo());
  }

  public Violacao violacao() {
    return violacao;
  }
}
