---
description: Naslag per module met de permission-flag, de vereiste modules, de koppelingen en de moduleconfiguratie in het tenantbestand, gegenereerd uit de code.
---

# Modulereferentie

Per module: de permission-flag, de modules die hij nodig heeft, de koppelingen en de moduleconfiguratie die het tenantbestand moet bevatten. De lijst is gegenereerd uit de `ModuleFlag`-definities in de backend en kan dus niet afwijken van wat de gate doet; het ruwe bestand is [modules.json](/modules.json). Wat een flag doet en wie hem beheert staat in de [flagreferentie](./feature-flags.md#feature-flags).

<script setup>
import { data } from "./modules.data.ts";
</script>

Een module is alleen bruikbaar als zijn flag aan staat, de tenant zijn koppelingen en moduleconfiguratie heeft, en alle vereiste modules (ook indirect) op dezelfde manier bruikbaar zijn. Het ontbreken van één ervan zet de module uit, zonder foutmelding bij het opstarten.

<table>
  <thead>
    <tr>
      <th>Module</th>
      <th>Permission-flag</th>
      <th>Vereist modules</th>
      <th>Koppelingen</th>
      <th>Moduleconfiguratie</th>
    </tr>
  </thead>
  <tbody>
    <tr v-for="m in data.modules" :key="m.module">
      <td><code>{{ m.module }}</code></td>
      <td><code>{{ m.flag }}</code></td>
      <td>
        <template v-if="m.allRequired.length === 0">(geen)</template>
        <template v-else>
          <span v-for="(r, i) in m.allRequired" :key="r"><code>{{ r }}</code><template v-if="!m.requires.includes(r)"> (indirect)</template><template v-if="i < m.allRequired.length - 1">, </template></span>
        </template>
      </td>
      <td>
        <template v-if="m.koppelingen.length === 0">(geen)</template>
        <span v-else v-for="(k, i) in m.koppelingen" :key="k"><code>{{ k }}</code><template v-if="i < m.koppelingen.length - 1">, </template></span>
      </td>
      <td><code v-if="m.moduleConfiguratie">modules.{{ m.moduleConfiguratie }}</code><template v-else>(geen)</template></td>
    </tr>
  </tbody>
</table>

De moduleconfiguratie van `zaken` is `modules.zaken`: de zaakbronnen van een tenant (`bronnen`), de hoofdbron en de ZGW-versie per bron.
De velden staan in de [veldreferentie van het tenantbestand](./tenantbestand-referentie.md); het machtigingsbereik per bron en de opstartweigeringen staan bij [Zaken in het tenantbestand](./tenantbestand-flag-en-secret-store.md#zaken-zaken).

## Bijwerken

Bron is `ModuleFlag` in de backend. Na een nieuwe module of een wijziging van vereisten, koppelingen of moduleconfiguratie draai je `mise run docs:modules-bijwerken` en commit je `site/public/modules.json`. De test `ModuleModelAppTest` faalt zolang het bestand afwijkt.

`modules.json` bevat alleen structuur (`schemaVersie` 1); eigenaar, omschrijving en levensduur van een flag horen bij de flagcatalogus. Het bestand is bedoeld voor tooling: lees het van de git-ref (tag of `main`) van de versie die je wilt beoordelen.
