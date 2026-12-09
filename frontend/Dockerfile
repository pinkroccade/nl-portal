# syntax=docker/dockerfile:1@sha256:572cebbc2b15e6f84c077742952674889cb63cd5e9b80abdffcbe587b6f19183
# Build from the frontend/ pnpm workspace root (the app consumes @nl-portal/* via workspace:*).
#   Local (compose) — compile from source:
#     docker build -t nl-portal-frontend frontend/
#   CI/release — reuse the build-once output (packages/app/build/ already produced):
#     docker build --build-arg BUILD_MODE=ci -t nl-portal-frontend frontend/
# BuildKit (default since Docker 23.0) skips the unused build stage entirely.
ARG BUILD_MODE=local

# --- local: compile the app together with its workspace lib deps (topological order) ---
FROM node:24-alpine@sha256:c20202e30389495313c0525dea9595a486ff2b09dda6bdf40bf95706e2498a54 AS build-local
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

# Officieel nginx-image (library/nginx), variant -slim: geen dynamische modules (njs, xslt, geoip, image-filter, acme) en geen curl.
# Bewust op een vaste minor-lijn (1.30.x, stable) en op digest gepind; Renovate schuift de digest en de patchversie door
# (zie site/development/workflows/security.md, "Bevindingen in het basisimage"). We maken het zelf unprivileged, zoals
# nginx/nginx-unprivileged dat doet: gebruiker 101, pid en tijdelijke bestanden in /tmp, geen poort onder 1024.
FROM nginx:1.30.8-alpine3.24-slim@sha256:e9eaa7298465eab06d618c51556fdcf3fb5061f9ff40bd28ee898fbd7ee7f900 AS image

# OS-pakketten bijwerken: de vastgepinde basisimage-digest loopt achter op de Alpine-fixes (zie
# site/development/workflows/security.md, "Bevindingen in het basisimage"). Daarna verdwijnt de pakketbeheerder uit de runtime:
# het image installeert niets meer (alleen de binary; de pakketdatabase blijft staan zodat scanners de pakketten blijven zien).
USER root
# --ignore nginx: de nginx-binary komt uit het officiële image (nginx.org-pakket); een gewone upgrade vervangt hem door het
# Alpine-pakket met een andere indeling (/etc/nginx/http.d i.p.v. conf.d). Nginx volgt dus de digest, de rest de repository.
RUN apk upgrade --no-cache --ignore nginx \
    && rm -f /sbin/apk

# Eigen hoofdconfiguratie (zonder user-directive, pid en temp-paden in /tmp, server_tokens off, request-limieten) en geen
# standaard-server op poort 80. Alleen conf.d moet schrijfbaar zijn voor 101: de envsubst-stap rendert daar de template naartoe.
# /etc/nginx/nginx.conf en de rest van /etc/nginx blijven van root (niet wijzigbaar door het proces).
COPY --chmod=644 packages/app/conf/nginx-main.conf /etc/nginx/nginx.conf
RUN rm /etc/nginx/conf.d/default.conf \
    && chown 101:0 /etc/nginx/conf.d \
    && chmod 775 /etc/nginx/conf.d

# Static files (built app), owned by nginx user 101
COPY --chown=101:101 --from=build /workspace/packages/app/build /usr/share/nginx/html

# nginx config template + entrypoint (static source, mode-independent — copied from context)
COPY --chown=101:101 packages/app/conf/nginx.conf /etc/nginx/templates/nginx.conf.template
COPY --chown=101:101 --chmod=+x packages/app/real-ip.sh /docker-entrypoint.d/25-real-ip.sh
COPY --chown=101:101 --chmod=+x packages/app/entrypoint.sh /docker-entrypoint.d/40-envsubst-config.sh

# Numeriek, zodat Kubernetes runAsNonRoot het kan verifiëren zonder /etc/passwd te raadplegen.
USER 101

# Waar de nginx /graphql, /api, /oauth2, /login en /logout naartoe stuurt (host:poort). Standaard de sidecar-backend op localhost;
# op Kubernetes wijst de Helm-chart het naar de backend-Service. De envsubst-stap van de basisimage vult het in de template in.
ENV NL_PORTAL_BACKEND_UPSTREAM=localhost:8080

# IP's of CIDR-blokken (komma-gescheiden) van de ingress vóór deze nginx; leeg vertrouwt niemand. 25-real-ip.sh maakt er set_real_ip_from
# van, zodat de backend het adres van de burger in X-Forwarded-For ziet (login-limiet, #812).
ENV NL_PORTAL_FRONTEND_TRUSTED_PROXIES=""

EXPOSE 8081

LABEL org.opencontainers.image.description="NL Portal Frontend." \
      org.opencontainers.image.source="https://github.com/pinkroccade/nl-portal"

CMD ["nginx", "-g", "daemon off;"]
