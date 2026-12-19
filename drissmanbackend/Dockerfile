FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
# Les dépendances ne sont retéléchargées que si pom.xml change.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN apt-get update \
  && apt-get install -y --no-install-recommends curl \
  && rm -rf /var/lib/apt/lists/* \
  && useradd --system --no-create-home --shell /usr/sbin/nologin drissman
COPY --from=build /workspace/target/*.jar /app/app.jar
USER drissman
EXPOSE 8080
HEALTHCHECK --interval=20s --timeout=10s --retries=15 --start-period=60s \
  CMD curl -fsS http://localhost:8080/actuator/health/readiness >/dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
