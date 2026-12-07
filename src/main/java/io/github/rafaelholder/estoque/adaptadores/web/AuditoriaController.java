package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.ConsultaServico;
import io.github.rafaelholder.estoque.aplicacao.Pagina;
import io.github.rafaelholder.estoque.aplicacao.porta.RegistroAuditoria;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auditoria")
@PreAuthorize("hasRole('AUDITOR')")
@Tag(name = "Auditoria", description = "Trilha imutável de quem fez o quê")
class AuditoriaController {

  private final ConsultaServico consulta;

  AuditoriaController(ConsultaServico consulta) {
    this.consulta = consulta;
  }

  @GetMapping
  @Operation(summary = "Lista a trilha de auditoria, da mais nova para a mais velha")
  Pagina<RegistroAuditoria> listar(
      @RequestParam(required = false) UUID cursor,
      @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limite) {
    return consulta.auditoria(cursor, limite);
  }
}
