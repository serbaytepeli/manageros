# syntax=docker/dockerfile:1
# Build context: ./backend   (docker build -f backend/manager-core-service/Dockerfile backend)
FROM eclipse-temurin:24-jdk-noble AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle gradle
RUN ./gradlew --no-daemon --version >/dev/null
COPY manager-core-service manager-core-service
COPY manager-ai-service manager-ai-service
RUN ./gradlew --no-daemon :manager-core-service:bootJar -x test \
    && cp manager-core-service/build/libs/manager-core-service-*.jar /workspace/app.jar

FROM eclipse-temurin:25-jre-alpine
RUN apk upgrade --no-cache && addgroup -S manageros && adduser -S -G manageros -H -s /sbin/nologin manageros
WORKDIR /app
COPY --from=build --chown=manageros:manageros /workspace/app.jar app.jar
USER manageros
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/urandom"
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health >/dev/null 2>&1 || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
