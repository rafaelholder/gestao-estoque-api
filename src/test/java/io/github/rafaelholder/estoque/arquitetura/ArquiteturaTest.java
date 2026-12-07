package io.github.rafaelholder.estoque.arquitetura;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** As fronteiras da arquitetura hexagonal são verificadas no build, não só desenhadas. */
@AnalyzeClasses(
    packages = "io.github.rafaelholder.estoque",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArquiteturaTest {

  @ArchTest
  static final ArchRule dominioNaoDependeDeFramework =
      noClasses()
          .that()
          .resideInAPackage("..dominio..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "jakarta..",
              "tools.jackson..",
              "java.sql..",
              "..adaptadores..",
              "..aplicacao..")
          .because("o domínio é Java puro: regras testáveis sem banco, web ou Spring");

  @ArchTest
  static final ArchRule aplicacaoNaoConheceAdaptadores =
      noClasses()
          .that()
          .resideInAPackage("..aplicacao..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..adaptadores..")
          .because("a aplicação fala com o mundo só por portas (interfaces)");

  @ArchTest
  static final ArchRule aplicacaoNaoUsaSqlNemWeb =
      noClasses()
          .that()
          .resideInAPackage("..aplicacao..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework.jdbc..", "org.springframework.web..", "jakarta.servlet..");

  @ArchTest
  static final ArchRule webNaoAcessaPersistencia =
      noClasses()
          .that()
          .resideInAPackage("..adaptadores.web..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..adaptadores.persistencia..")
          .because("controllers chamam casos de uso, nunca repositórios");
}
