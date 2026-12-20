/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import { defineConfig } from "vitepress";
import { withMermaid } from "vitepress-plugin-mermaid";
import llmstxt from "vitepress-plugin-llms";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { corrigeerLlmsTxt, controleerDescribedby } from "./llmstxt-links";
import { nav } from "./sections";
import { sidebar } from "./sidebar";

// Mermaid-diagrammen staan as code in de markdown en worden in de browser gerenderd.
export default withMermaid(defineConfig({
  title: "NL Portal",
  description: "NL Portal documentatie",
  srcDir: ".",
  // GitHub Pages serveert onder /nl-portal/; lokaal en in CI-validatie blijft het "/".
  base: process.env.DOCS_BASE ?? "/",
  lang: "nl-NL",
  cleanUrls: true,
  // Fail the build on any broken internal link or anchor — load-bearing while
  // ~80 files moved from the old docs/ and documentation/ trees into this site.
  ignoreDeadLinks: false,
  head: [["link", { rel: "icon", type: "image/svg+xml", href: `${process.env.DOCS_BASE ?? "/"}logo-light.svg` }]],
  // Datum van de laatste git-commit per pagina; vraagt de volledige historie (fetch-depth: 0 in CI).
  lastUpdated: true,
  // De plugin laat de base weg bij sommige links in llms.txt; herstel dat na de build.
  buildEnd: (siteConfig) => {
    const bestand = join(siteConfig.outDir, "llms.txt");
    if (!existsSync(bestand)) throw new Error("llms.txt ontbreekt in de build-uitvoer");
    writeFileSync(bestand, corrigeerLlmsTxt(readFileSync(bestand, "utf8"), siteConfig.site.base));
    controleerDescribedby(readFileSync(join(siteConfig.outDir, "index.html"), "utf8"), siteConfig.site.base);
  },
  vite: {
    plugins: [
      llmstxt({
        ignoreFiles: ["development/research/**", "development/productmanagement/**", "development/adr/**"],
      }),
    ],
  },
  themeConfig: {
    nav,
    editLink: {
      pattern: "https://github.com/pinkroccade/nl-portal/edit/main/site/:path",
      text: "Bewerk deze pagina op GitHub",
    },
    lastUpdated: {
      text: "Laatst bijgewerkt",
      formatOptions: { dateStyle: "long" },
    },
    sidebar,
    search: { provider: "local" },
    socialLinks: [{ icon: "github", link: "https://github.com/pinkroccade/nl-portal" }],
    footer: {
      copyright: "PinkRoccade",
    },
  },
}));
