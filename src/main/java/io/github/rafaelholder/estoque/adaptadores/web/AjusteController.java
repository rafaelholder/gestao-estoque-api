package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.AjusteResultado;
import io.github.rafaelholder.estoque.aplicacao.AjusteServico;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('GESTOR')")
@Tag(name = "Ajustes", description = "Ajustes de inventário com segregação de funções (RN-05)")
class AjusteController {

  private final ComandoIdempotente idempotente;
  private final AjusteServico servico;

  AjusteController(ComandoIdempotente idempotente, AjusteServico servico) {
    this.idempotente = idempotente;
    this.servico = servico;
  }

  @PostMapping("/depositos/{depositoId}/ajustes")
  @Operation(
      summary = "Solicita um ajuste",
      description =
          "Até 5% do saldo do lote é aplicado na hora. Acima disso fica PENDENTE até outro gestor"
              + " aprovar.")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = AjusteResultado.class)))
  ResponseEntity<String> solicitar(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Ajuste r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () ->
            servico.solicitar(
                usuario, depositoId, r.produtoId(), r.loteId(), r.delta(), r.motivo()));
  }

  @PostMapping("/ajustes/{ajusteId}/decisao")
  @Operation(
      summary = "Aprova ou rejeita um ajuste pendente",
      description = "O aprovador não pode ser o solicitante.")
  @ApiResponse(
      responseCode = "200",
      content = @Content(schema = @Schema(implementation = AjusteResultado.class)))
  ResponseEntity<String> decidir(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID ajusteId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Decisao r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.OK,
        () -> servico.decidir(usuario, ajusteId, r.aprovar()));
  }
}
