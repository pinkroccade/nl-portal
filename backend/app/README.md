# NL Portal Backend Application

The shippable backend application of NL Portal. It assembles the backend library modules (`core`,
`graphql`, `case`, `form`, `zgw`, ...) into a single runnable Spring Boot service and is packaged as
the `nl-portal-backend` image (Dockerfile at [`backend/Dockerfile`](../Dockerfile)).

This is the production-shaped app. The development environment is the same app: `mise run dev:setup` generates
`.env.properties`, which points the app at the dev flag file (`docker-compose/imports/flags/nl-portal.dev.flagd.json`: every module
on for every tenant) and turns GraphQL introspection and GraphiQL on, so the frontend codegen sees the full schema.

## Running locally

Generate the local environment (random secrets, gitignored), start the supporting services (the
app ports `8080`/`3000` stay free for an IDE/Gradle run), then run the app:

```shell
mise run dev:setup   # from the repo root: .env.properties, Keycloak realms and docker-compose/.env
mise run dev:diensten   # Keycloak, BRP mock and ZGW components, without app containers
cd backend && ./gradlew :app:bootRun
```

The GraphQL endpoint is served at `/graphql`. Keycloak and ZGW service URLs (and the test
users to log in with) are provided by the `docker-compose/` stack - see its
[README](../../docker-compose/README.md) for service ports and credentials.

### Authentication (BFF)

The app is the OIDC client of the tenant's Keycloak realm and keeps a session in Redis (ADR 0022, arc42 8.1); it accepts no bearer tokens.
It needs, besides the tenant files:

| Setting | Meaning |
|---|---|
| `KEYCLOAK_BROKER_URL` | public base URL of Keycloak; every tenant `authenticatie.issuer` must lie under it |
| `NL_PORTAL_SLEUTELMAP` | base directory with one directory per tenant (named by OIN) holding the `private_key_jwt` client key; the `authenticatie.sleutelBestand` path is relative to it and must resolve under `<sleutelmap>/<oin>/` |
| `NL_PORTAL_ASSETMAP` | optioneel: vaste map met per tenant een map met de OIN als naam, met het logo en de favicon die `thema.logo` en `thema.favicon` noemen (`/api/public/tenant-assets/<bestand>`); leeg betekent geen assets. Zie de [assetmap](../../site/hosting-en-configuratie/tenantbestand-flag-en-secret-store.md#assetmap) |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, `REDIS_PASSWORD`, `REDIS_SSL` | session store (the compose stack runs `nl-portal-sessies`) |

The tenant is chosen by the `Host` header, so call the app through a tenant domain: with the demo tenant that is
`debosrand.localhost` (for example `http://debosrand.localhost:8080`, or through the frontend dev server on `:3000`). Mutating requests need
the `X-XSRF-TOKEN` header and a same-origin `Origin`. `GET /api/public/sessie` tells the frontend whether a session exists. Details:
[Keycloak configuratie](../../site/hosting-en-configuratie/keycloak.md).

## Configuration

The app has a single config surface: **`src/main/resources/config/application.yml`** - the
base/production config, fully externalized via `${ENV}` variables and prod-safe (GraphQL
introspection is off). There is no Spring `dev` profile; every run (container or from-source) uses
this same config and supplies differences purely through environment variables.

### Local development (`bootRun`)

`./gradlew :app:bootRun` loads its environment from **`.env.properties`** in this directory. This is
the *only* config source for a from-source run - it is independent of
[`docker-compose/imports/backend.env`](../../docker-compose/imports/backend.env), which configures
the *containerised* backend (`docker-compose/compose.yaml`).

`.env.properties` is **gitignored** (it holds the random Redis password for the sessions and the secrets and tokens of the ZGW components). `mise run dev:setup` renders
the tracked template `.env.properties.example` into it, with fresh secrets on every run; adjust the
result for your machine:

```shell
mise run dev:setup   # from the repo root
```

`bootRun` fails with a clear message if the file is missing. The template assumes the supporting
stack runs via `mise run dev:diensten`, so every service is reachable
on `localhost:<published-port>` from the host. It differs from the containerised
`backend.env` in a few ways:

| Setting | Container (`backend.env`) | Host (`.env.properties`) | Why |
|---|---|---|---|
| `LOGLEVEL` | `INFO` | `DEBUG` | verbose inner dev loop |
| `NLPORTAL_FEATUREFLAGS_FILE` | `nl-portal.flagd.json` (demo tenants) | `nl-portal.dev.flagd.json` | the dev flag file puts every module and frontend toggle on for every tenant, so introspection and the frontend codegen see the full schema |
| `SPRING_GRAPHQL_GRAPHIQL_ENABLED` | unset (off) | `true` | GraphiQL on `/graphiql` |
| `SPRING_GRAPHQL_SCHEMA_INTROSPECTION_ENABLED` | unset (off) | `true` | serve an introspectable schema for frontend codegen (never on in the shipped image) |
| `..._PREFILL_..._TYPEURL` | `host.docker.internal:<port>` | `localhost:<port>` | the host reaches these services on `localhost`, not `host.docker.internal` |

ClamAV virus scanning runs by default: the `clamav` service starts with the compose stack (no profile)
and `.env.properties.example` already ships `NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED=true`, so a
from-source run scans uploads out of the box. Set it to `false` in `.env.properties` to opt out.

When running as a container, supply configuration through environment variables instead.
