# @nl-portal/nl-portal-api

> Made with vite

[![JavaScript Style Guide](https://img.shields.io/badge/code_style-standard-brightgreen.svg)](https://standardjs.com)

## Install

This is a workspace package of the frontend monorepo and is not published to a registry. The apps depend
on it as `"@nl-portal/nl-portal-api": "workspace:*"`.

## GraphQL-codegen

`pnpm codegen` (of `mise run frontend:codegen` vanaf de repo-root) genereert `src/generated/types.ts` en
`src/generated/graphql.ts` uit de documenten in `src/{fragments,mutations,queries}`.

Het schema komt uit de schemabestanden van de backend (`backend/**/src/main/resources/graphql/*.graphqls`), niet
van een draaiende backend. Zo is de uitvoer reproduceerbaar en ontbreekt er niets doordat een module niet draait.
`backend/graphql` declareert `type Query {}` en `type Mutation {}` leeg; `codegen.ts` haalt die lege accolades weg
omdat ze geen geldige SDL zijn, waarna de `extend type`-blokken van de modules ze aanvullen.

Commit de gegenereerde uitvoer mee. `mise run frontend:codegen-check` (onderdeel van `mise run lint`) faalt als die
afwijkt van wat codegen nu genereert, bijvoorbeeld na een schemawijziging in de backend.
