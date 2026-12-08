# syntax=docker/dockerfile:1@sha256:572cebbc2b15e6f84c077742952674889cb63cd5e9b80abdffcbe587b6f19183
# Build from the backend/ Gradle root (multi-module build).
#   Local (compose) — compile from source:
#     docker build -t nl-portal-backend backend/
#   CI/release — reuse the build-once output (app/build/libs/app.jar already produced):
#     docker build --build-arg BUILD_MODE=ci -t nl-portal-backend backend/
# BuildKit (default since Docker 23.0) skips the unused build stage entirely.
ARG BUILD_MODE=local

# --- local: compile the app module (and its project deps) from source ---
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS build-local
WORKDIR /workspace
COPY . .
RUN chmod +x ./gradlew && ./gradlew :app:bootJar --no-daemon

# --- ci: reuse the pre-built boot jar from the context (build-once); no compile ---
FROM alpine:latest@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf AS build-ci
WORKDIR /workspace
COPY app/build/libs/app.jar ./app/build/libs/app.jar

# --- select the build source via BUILD_MODE; BuildKit prunes the other stage ---
FROM build-${BUILD_MODE} AS build

FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89 AS image

# OS-pakketten bijwerken: de vastgepinde basisimage-digest loopt achter op de Alpine-fixes (zie
# site/development/workflows/security.md, "Bevindingen in het basisimage"). Draait als root, vóór de USER hieronder.
RUN apk upgrade --no-cache

# Create non-root user
RUN addgroup -S -g 1001 appgroup && adduser -S -u 1001 -G appgroup -H appuser

# Copy the Spring Boot fat jar with proper ownership
COPY --chown=1001:1001 --from=build /workspace/app/build/libs/app.jar /opt/app.jar

# Switch to non-root user
USER 1001

EXPOSE 8080

LABEL org.opencontainers.image.description="NL Portal Backend."

ENTRYPOINT ["java", "-jar", "/opt/app.jar"]
