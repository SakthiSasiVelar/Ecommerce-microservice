# ---- Stage 1: build the jar ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Layers go from least to most often changed, so each download stays cached as long as possible

# Gradle itself: downloaded again only when the wrapper version changes
COPY gradlew ./
COPY gradle gradle
# COPY keeps the file mode from the host, and a Windows checkout or zip download can lose the executable bit
RUN chmod +x gradlew
RUN ./gradlew --version --no-daemon

# Libraries: downloaded again only when the build files change
COPY settings.gradle build.gradle ./
RUN ./gradlew dependencies --no-daemon

# Source changes often, so it comes after the dependency layer
COPY src src
# Tests need Docker (Testcontainers), which is not available inside a build stage
RUN ./gradlew bootJar -x test --no-daemon

# ---- Stage 2: small runtime image ----
FROM eclipse-temurin:21-jre
RUN useradd --system --create-home appuser
USER appuser
WORKDIR /app

# The "-SNAPSHOT.jar" pattern skips the "-plain.jar" that Gradle can also build
COPY --from=build /workspace/build/libs/*-SNAPSHOT.jar app.jar

EXPOSE 8082
# Exec form (JSON array) makes Java PID 1, so it receives SIGTERM and Spring shuts down gracefully
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
