# syntax=docker/dockerfile:1
# Imagem da API: build com JDK, execução só com JRE, usuário sem privilégios.
# As imagens base estão fixadas por digest (o Dependabot propõe as atualizações).

FROM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -q -DskipTests -Dspotless.check.skip=true -Djacoco.skip=true package \
 && java -Djarmode=tools -jar target/gestao-estoque-api-*.jar extract --layers --launcher --destination /extraido

FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89
# A imagem oficial pode demorar a ser reconstruída depois de uma correção do Alpine (em 07/12/2026
# o Trivy achou openssl e busybox com CVE HIGH já corrigida). Aplicar as atualizações aqui fecha
# essa janela; o Trivy no CI confere o resultado.
RUN apk upgrade --no-cache \
 && addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app app
WORKDIR /app
# Camadas da menos para a mais volátil: mudar o código não invalida as dependências.
COPY --from=build /extraido/dependencies/ ./
COPY --from=build /extraido/spring-boot-loader/ ./
COPY --from=build /extraido/snapshot-dependencies/ ./
COPY --from=build /extraido/application/ ./
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-Djava.io.tmpdir=/tmp", "org.springframework.boot.loader.launch.JarLauncher"]
