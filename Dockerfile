# Imagem de produção, usada também pelo Vercel (Container Runtime; ver documentacao/OPERACAO.md).
# Build verificado no Vercel em 02/11/2026; não executada localmente (Docker não está instalado na máquina de desenvolvimento).
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY java ./java
COPY api ./api
COPY banco ./banco
COPY testes ./testes
COPY html ./html
COPY css ./css
COPY javascript ./javascript
COPY imagens ./imagens
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 hub
WORKDIR /app
COPY --from=build /src/target/hub-aacd.jar /app/hub-aacd.jar
USER hub
ENV APP_ENV=prod PORT=8080 COOKIE_SECURE=true SEED_DEMO=false
# Verificação de saúde: GET /api/health (configure no orquestrador ou no proxy).
EXPOSE 8080
ENTRYPOINT ["java", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-jar", "/app/hub-aacd.jar"]
