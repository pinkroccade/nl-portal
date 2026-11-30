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

import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { ARTIKELSTATUSSEN, isArtikelstatus } from "./artikelstatus";
import { SITE_ROOT } from "./sidebar";

const SKIP_DIRS = new Set(["node_modules", ".vitepress", "img"]);

function markdownFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((entry) => {
    const abs = join(dir, entry);
    if (statSync(abs).isDirectory()) return SKIP_DIRS.has(entry) ? [] : markdownFiles(abs);
    return entry.endsWith(".md") ? [abs] : [];
  });
}

/** Leest `status:` uit het frontmatter-blok bovenaan een pagina. */
export function statusUitFrontmatter(bron: string): string | undefined {
  const blok = bron.replace(/\r\n/g, "\n").match(/^---\n([\s\S]*?)\n---(?:\n|$)/);
  const regel = blok?.[1].match(/^status:[ \t]*(.*?)[ \t]*$/m);
  return regel?.[1].replace(/^["']|["']$/g, "");
}

describe("artikelstatus", () => {
  it("herkent alleen de afgesproken waarden", () => {
    expect(Object.keys(ARTIKELSTATUSSEN)).toEqual(["outdated", "needs-review"]);
    expect(isArtikelstatus("outdated")).toBe(true);
    expect(isArtikelstatus("needs-review")).toBe(true);
    expect(isArtikelstatus("toString")).toBe(false);
    expect(isArtikelstatus("klaar")).toBe(false);
    expect(isArtikelstatus(undefined)).toBe(false);
  });

  it("leest status uit het frontmatter-blok en negeert de rest van de pagina", () => {
    expect(statusUitFrontmatter("---\ntitle: X\nstatus: outdated\n---\n# X")).toBe("outdated");
    expect(statusUitFrontmatter('---\nstatus: "needs-review"\n---\n')).toBe("needs-review");
    expect(statusUitFrontmatter("# X\n\nstatus: outdated")).toBeUndefined();
    expect(statusUitFrontmatter("---\ntitle: X\n---\nstatus: outdated")).toBeUndefined();
  });

  it("elke pagina met een status gebruikt een bekende waarde", () => {
    const onbekend = markdownFiles(SITE_ROOT).flatMap((bestand) => {
      const status = statusUitFrontmatter(readFileSync(bestand, "utf8"));
      return status === undefined || isArtikelstatus(status) ? [] : [`${bestand}: status "${status}"`];
    });
    expect(onbekend).toEqual([]);
  });
});
