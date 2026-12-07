package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.Pagina;
import io.github.rafaelholder.estoque.aplicacao.ProdutoServico;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.github.rafaelholder.estoque.dominio.VersaoDesatualizadaException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/produtos")
@Tag(name = "Produtos", description = "Cadastro com lock otimista (ETag e If-Match)")
class ProdutoController {

  private final ProdutoServico servico;

  ProdutoController(ProdutoServico servico) {
    this.servico = servico;
  }

  @PostMapping
  @PreAuthorize("hasRole('GESTOR')")
  @Operation(
      summary = "Cadastra um produto",
      description = "O SKU é único e gravado em maiúsculas.")
  ResponseEntity<Produto> criar(
      @Parameter(hidden = true) Usuario usuario, @Valid @RequestBody Requisicoes.NovoProduto r) {
    Produto p =
        servico.criar(
            usuario,
            r.sku(),
            r.nome(),
            r.unidadeMedida(),
            r.pontoReposicao(),
            r.controlaValidade());
    return ResponseEntity.created(URI.create("/api/v1/produtos/" + p.id())).eTag(etag(p)).body(p);
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR', 'AUDITOR')")
  @Operation(
      summary = "Lista produtos",
      description = "Busca por trecho do nome ou do SKU, em ordem de SKU.")
  Pagina<Produto> listar(
      @RequestParam(required = false) @Size(max = 60) String busca,
      @RequestParam(required = false) @Size(max = 40) String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limite) {
    return servico.listar(busca, cursor, limite);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR', 'AUDITOR')")
  @Operation(
      summary = "Consulta um produto",
      description = "Devolve o ETag a usar no If-Match do PUT.")
  ResponseEntity<Produto> buscar(@PathVariable UUID id) {
    Produto p = servico.buscar(id);
    return ResponseEntity.ok().eTag(etag(p)).body(p);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('GESTOR')")
  @Operation(
      summary = "Atualiza um produto",
      description =
          "Exige If-Match com o ETag lido. Se outra pessoa alterou antes, responde 412 e nada é"
              + " gravado.")
  ResponseEntity<Produto> atualizar(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID id,
      @RequestHeader(name = "If-Match", required = false) String ifMatch,
      @Valid @RequestBody Requisicoes.AtualizacaoProduto r) {
    long versao = versaoDe(ifMatch, id);
    Produto p =
        servico.atualizar(
            usuario, id, versao, r.nome(), r.pontoReposicao(), r.controlaValidade(), r.ativo());
    return ResponseEntity.ok().eTag(etag(p)).body(p);
  }

  private static String etag(Produto p) {
    return "\"" + p.versao() + "\"";
  }

  private static long versaoDe(String ifMatch, UUID id) {
    if (ifMatch == null || ifMatch.isBlank()) {
      throw new PreCondicaoAusenteException();
    }
    String valor = ifMatch.trim();
    if (valor.startsWith("W/")) {
      valor = valor.substring(2);
    }
    valor = valor.replace("\"", "");
    try {
      return Long.parseLong(valor);
    } catch (NumberFormatException e) {
      throw new VersaoDesatualizadaException("Produto", id);
    }
  }
}
