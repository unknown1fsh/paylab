# syntax=docker/dockerfile:1.7
# One image recipe for every Spring Boot service:
#   docker build -f infra/docker/service.Dockerfile --build-arg MODULE=payment-service .
# Stage 1 builds the whole reactor once (identical for all services, so BuildKit shares it),
# stage 2 extracts the chosen service into Spring Boot layers, stage 3 is the non-root runtime.

FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine AS extract
ARG MODULE
COPY --from=build /src/services/${MODULE}/target/app.jar /app.jar
RUN java -Djarmode=tools -jar /app.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre-alpine AS runtime
RUN addgroup -S -g 10001 paylab && adduser -S -D -H -u 10001 -G paylab paylab
WORKDIR /app
COPY --from=extract --chown=10001:10001 /extracted/dependencies/ ./
COPY --from=extract --chown=10001:10001 /extracted/spring-boot-loader/ ./
COPY --from=extract --chown=10001:10001 /extracted/snapshot-dependencies/ ./
COPY --from=extract --chown=10001:10001 /extracted/application/ ./
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=90s --retries=6 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness >/dev/null || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
