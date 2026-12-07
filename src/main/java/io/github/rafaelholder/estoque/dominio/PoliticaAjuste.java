package io.github.rafaelholder.estoque.dominio;

/**
 * RN-05: todo ajuste exige motivo e papel GESTOR. Ajuste acima do limite percentual do saldo do
 * lote (ou sobre lote zerado) fica pendente e só é aplicado com a aprovação de outro GESTOR
 * (segregação de funções).
 */
public final class PoliticaAjuste {

  private PoliticaAjuste() {}

  public static boolean exigeAprovacao(long quantidadeAtual, long delta, int limitePercentual) {
    if (delta == 0) {
      throw new IllegalArgumentException("Ajuste com delta zero não faz sentido");
    }
    if (quantidadeAtual <= 0) {
      return true;
    }
    return Math.multiplyExact(Math.abs(delta), 100L)
        > Math.multiplyExact(quantidadeAtual, (long) limitePercentual);
  }

  public static void validarAprovador(String solicitanteId, Usuario aprovador) {
    if (solicitanteId.equals(aprovador.id())) {
      throw new RegraDeNegocioException(
          Violacao.APROVADOR_IGUAL_SOLICITANTE,
          "Quem pediu o ajuste não pode aprová-lo. Peça a outro gestor.");
    }
  }
}
