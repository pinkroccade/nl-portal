# NL Portal Frontend

![Node 24](https://img.shields.io/badge/Node-24-green)

The frontend stack of the [NL Portal monorepo](../README.md). It is a single
[pnpm workspace](https://pnpm.io/workspaces) of React packages that together provide a configurable
portal implementation for municipalities, built on components that follow the
[NL Design System](https://designsystem.gebruikercentraal.nl/). Look and feel is customized through
design tokens; the back-end systems it talks to are configured at runtime.

## Packages

Reusable workspace libraries, named `@nl-portal/*` (not published to a registry):

- `api` - GraphQL client + generated hooks (Apollo Client).
- `authentication` - session handling against the backend (BFF): session endpoint, CSRF header, login and logout.
- `localization` - translations and i18n.
- `user-interface` - the portal UI components and pages.

And the shippable application:

- `app` (`nl-portal-app`) - the runnable portal that consumes the libraries via `workspace:*` and is
  packaged as the `nl-portal-frontend` image (Dockerfile at [`frontend/Dockerfile`](./Dockerfile)).

## Requirements

- Node 24
- pnpm 11 (`corepack enable` or see https://pnpm.io/installation)

## Getting started

From `frontend/`:

```shell
pnpm install   # install all workspace dependencies
pnpm dev       # build the libraries in watch mode and serve the app on :3000
```

There is one app package, `nl-portal-app` ([packages/app](./packages/app)); `pnpm dev`, `pnpm build`
and `pnpm preview` drive it.

The `dev` script runs the app package's dependencies' dev scripts in parallel: the libraries build in watch
mode (via `vite build --watch`) and the app waits for them, then starts its vite dev server. For a
one-off build of every package instead, use `pnpm -r build` (this is what CI runs).

## Quality checks

Run from `frontend/`:

```shell
pnpm test          # vitest
pnpm lint:css      # stylelint
pnpm prettier      # formatting check (pnpm prettier:fix to apply)
```

`pnpm prettier` is the quality gate. A husky pre-commit hook runs `lint-staged` over the staged files
(prettier, stylelint and a `tsc --noEmit` type-check) and `commitlint` over the commit message, so
these checks run automatically before a commit lands. Run `pnpm prettier:fix` to auto-format.

## GraphQL codegen

Only `packages/api` runs codegen (`pnpm codegen`), generating typed hooks from the query files. The
generated output is committed, so consumers reuse it without regenerating. Regeneration requires the
GraphQL endpoint (the backend) to be reachable.

## PWA assets

The app package ships PWA icons and splash screens in `public/pwa`, generated from
`src/assets/pwa-logo.svg`. The output is committed (56 files), so installing and
building never regenerate it.

Regenerate only after changing the source logo, from `packages/app`:

```shell
pnpm generate-pwa-assets
```

The generator (`pwa-asset-generator`) is deliberately **not** a dependency; the script fetches it
on demand via `pnpm dlx`. Regenerating therefore needs network access and downloads a headless
Chromium, while a normal `pnpm install` stays free of the puppeteer tree.

The run also rewrites the icon and splash-screen `<head>` links in `index.html` and the `icons`
entries in `public/manifest.json`, so review those two files in the diff alongside the images.

## Consuming the libraries

The libraries are not published to a registry; the project ships only the application. Deploy it through the
published container image `ghcr.io/pinkroccade/nl-portal-frontend`.

## Configuration

Runtime configuration comes from two places:

- **Feature toggles and properties** are served by the backend at `GET /api/public/frontend` (from
  `nl-portal.frontend.*`) and read by the `user-interface` app context. `window.*` no longer
  carries feature config.
- **API URLs** (`GRAPHQL_URI`, `REST_URI`) are the only `window.*` globals left, set by `packages/app/public/config.js`
  (local dev defaults) and, in a container, `config.template.js` (populated from environment
  variables at startup via nginx `envsubst`). Both are same-origin paths (`/graphql`, `/api`). The browser holds only a
  session cookie, never a token: the backend is the OIDC client (BFF, ADR 0022), so the frontend has no identity-provider settings.

See the [documentation](../documentation) for the feature and theming configuration.

## More information

See the [monorepo README](../README.md) and the [documentation](../documentation).
