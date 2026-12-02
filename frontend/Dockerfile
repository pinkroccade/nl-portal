# syntax=docker/dockerfile:1
# Build from the frontend/ pnpm workspace root (the app consumes @nl-portal/* via workspace:*).
#   Local (compose) — compile from source:
#     docker build -t nl-portal-frontend frontend/
#   CI/release — reuse the build-once output (packages/app/build/ already produced):
#     docker build --build-arg BUILD_MODE=ci -t nl-portal-frontend frontend/
# BuildKit (default since Docker 23.0) skips the unused build stage entirely.
ARG BUILD_MODE=local

# --- local: compile the app together with its workspace lib deps (topological order) ---
FROM node:24-alpine@sha256:da569d43a16b0fb87cfd57abdbf55e8bf7175a19683ebca4328bbddb68061a4c AS build-local
WORKDIR /workspace
COPY . .
ENV CI=true
RUN npm i -g pnpm@11 && pnpm i && pnpm --filter "nl-portal-app..." build

# --- ci: reuse the pre-built app output from the context (build-once); no compile ---
FROM alpine:latest@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf AS build-ci
WORKDIR /workspace
COPY packages/app/build ./packages/app/build

# --- select the build source via BUILD_MODE; BuildKit prunes the other stage ---
FROM build-${BUILD_MODE} AS build

FROM nginxinc/nginx-unprivileged:stable-alpine@sha256:f5116ed4606f3eb015dd4a8e28cb9b351476dc0ad4bc6e9f93b19cec130cdf03 AS image

# OS-pakketten bijwerken: de vastgepinde basisimage-digest loopt achter op de Alpine-fixes (zie
# site/development/workflows/security.md, "Bevindingen in het basisimage"). De basisimage draait als nginx (101): even root,
# daarna weer 101 via de USER verderop.
USER root
RUN apk upgrade --no-cache

# Remove default config that listens on 8080
RUN rm /etc/nginx/conf.d/default.conf

# Static files (built app), owned by nginx user 101
COPY --chown=101:101 --from=build /workspace/packages/app/build /usr/share/nginx/html

# nginx config template + entrypoint (static source, mode-independent — copied from context)
COPY --chown=101:101 packages/app/conf/nginx.conf /etc/nginx/templates/nginx.conf.template
COPY --chown=101:101 --chmod=+x packages/app/entrypoint.sh /docker-entrypoint.d/40-envsubst-config.sh

# nginx-unprivileged already defaults to this user; pinned explicitly so the
# non-root requirement is self-documenting and can't silently regress.
USER 101

# Waar de nginx /graphql, /api, /oauth2, /login en /logout naartoe stuurt (host:poort). Standaard de sidecar-backend op localhost;
# op Kubernetes wijst de Helm-chart het naar de backend-Service. De envsubst-stap van de basisimage vult het in de template in.
ENV NL_PORTAL_BACKEND_UPSTREAM=localhost:8080

EXPOSE 8081

LABEL org.opencontainers.image.description="NL Portal Frontend."

CMD ["nginx", "-g", "daemon off;"]
