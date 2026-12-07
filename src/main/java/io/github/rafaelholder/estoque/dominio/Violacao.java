package io.github.rafaelholder.estoque.dominio;

/**
 * Cada violação aponta para a regra de negócio que a define em docs/regras-de-negocio.md. O código
 * vira o "type" do problem+json, para o cliente tratar o erro sem depender do texto.
 */
public enum Violacao {
  SALDO_INSUFICIENTE("RN-01", "saldo-insuficiente", "Saldo insuficiente"),
  TRANSFERENCIA_MESMO_DEPOSITO(
      "RN-03", "transferencia-mesmo-deposito", "Origem e destino são o mesmo depósito"),
  ESTORNO_JA_REALIZADO("RN-04", "estorno-ja-realizado", "Operação já estornada"),
  ESTORNO_DE_ESTORNO("RN-04", "estorno-de-estorno", "Um estorno não pode ser estornado"),
  APROVADOR_IGUAL_SOLICITANTE(
      "RN-05", "aprovador-igual-solicitante", "O aprovador não pode ser o solicitante"),
  AJUSTE_NAO_PENDENTE("RN-05", "ajuste-nao-pendente", "O ajuste já foi decidido"),
  LOTE_DE_OUTRO_PRODUTO("RN-05", "lote-de-outro-produto", "O lote não pertence ao produto"),
  RESERVA_NAO_ATIVA("RN-06", "reserva-nao-ativa", "A reserva não está ativa"),
  IDEMPOTENCIA_CORPO_DIFERENTE(
      "RN-08", "idempotency-key-reutilizada", "Idempotency-Key já usada com outra requisição"),
  VALIDADE_OBRIGATORIA(
      "RN-09", "validade-obrigatoria", "Produto controla validade: informe a validade do lote"),
  LOTE_VALIDADE_DIVERGENTE(
      "RN-09", "lote-validade-divergente", "O lote já existe com outra validade"),
  SKU_DUPLICADO("CAD-01", "sku-duplicado", "SKU já cadastrado"),
  PRODUTO_INATIVO("CAD-02", "produto-inativo", "Produto inativo não movimenta estoque");

  private final String regra;
  private final String codigo;
  private final String titulo;

  Violacao(String regra, String codigo, String titulo) {
    this.regra = regra;
    this.codigo = codigo;
    this.titulo = titulo;
  }

  public String regra() {
    return regra;
  }

  public String codigo() {
    return codigo;
  }

  public String titulo() {
    return titulo;
  }
}
