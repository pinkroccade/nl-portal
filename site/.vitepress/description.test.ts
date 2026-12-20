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
import { join, relative } from "node:path";
import { describe, expect, it } from "vitest";
import { SITE_ROOT } from "./sidebar";

/** Mappen met gebruikersdocumentatie: elke pagina daarin draagt een `description` (voor llms.txt en zoekresultaten). */
const MAPPEN_MET_DESCRIPTION = ["hosting-en-configuratie", "gebruik-en-inrichting"];

const SKIP_DIRS = new Set(["node_modules", ".vitepress", "img"]);

function markdownFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((entry) => {
    const abs = join(dir, entry);
    if (statSync(abs).isDirectory()) return SKIP_DIRS.has(entry) ? [] : markdownFiles(abs);
    return entry.endsWith(".md") ? [abs] : [];
  });
}

/**
 * Leest `description:` uit het frontmatter-blok bovenaan een pagina: een gewone of aangehaalde waarde, of een
 * blok (`>-`, `|`) over meerdere regels. Een blok wordt tot één regel samengevoegd.
 */
export function descriptionUitFrontmatter(bron: string): string | undefined {
  const blok = bron.replace(/\r\n/g, "\n").match(/^---\n([\s\S]*?)\n---(?:\n|$)/);
  const regels = blok?.[1].split("\n") ?? [];
  const start = regels.findIndex((regel) => /^description:/.test(regel));
  if (start < 0) return undefined;
  const waarde = regels[start].replace(/^description:[ \t]*/, "").trim();
  if (/^[>|][+-]?$/.test(waarde)) {
    const vervolg: string[] = [];
    for (const regel of regels.slice(start + 1)) {
      if (regel !== "" && !/^[ \t]/.test(regel)) break;
      vervolg.push(regel.trim());
    }
    return vervolg.filter(Boolean).join(" ");
  }
  return waarde.replace(/^["']|["']$/g, "");
}

/** Eén zin: niet leeg en geen tweede zin (een punt, vraag- of uitroepteken gevolgd door een hoofdletter). */
export function isEenZin(tekst: string | undefined): boolean {
  const schoon = tekst?.trim() ?? "";
  return schoon !== "" && !/[.!?]["')\]]?\s+[A-Z]/.test(schoon);
}

describe("description op gebruikersdocumentatie", () => {
  it("leest description uit het frontmatter-blok en negeert de rest van de pagina", () => {
    expect(descriptionUitFrontmatter("---\ndescription: Stappen om X te doen.\n---\n# X")).toBe("Stappen om X te doen.");
    expect(descriptionUitFrontmatter('---\ndescription: "Zo: stap voor stap."\n---\n')).toBe("Zo: stap voor stap.");
    expect(descriptionUitFrontmatter("---\ndescription: >-\n  Eerste regel\n  tweede regel.\nstatus: outdated\n---\n")).toBe(
      "Eerste regel tweede regel.",
    );
    expect(descriptionUitFrontmatter("# X\n\ndescription: nee")).toBeUndefined();
    expect(descriptionUitFrontmatter("---\ntitle: X\n---\ndescription: nee")).toBeUndefined();
  });

  it("herkent één zin", () => {
    expect(isEenZin("Hier vind je de stappen om de module aan te zetten.")).toBe(true);
    expect(isEenZin("Zie versie 1.2 van de chart voor de waarden.")).toBe(true);
    expect(isEenZin("Eerste zin. Tweede zin.")).toBe(false);
    expect(isEenZin("   ")).toBe(false);
    expect(isEenZin(undefined)).toBe(false);
  });

  it("elke pagina onder hosting-en-configuratie en gebruik-en-inrichting heeft een description van één zin", () => {
    const fout = MAPPEN_MET_DESCRIPTION.flatMap((map) => markdownFiles(join(SITE_ROOT, map))).flatMap((bestand) => {
      const description = descriptionUitFrontmatter(readFileSync(bestand, "utf8"));
      const pad = relative(SITE_ROOT, bestand).replace(/\\/g, "/");
      if (description === undefined || description.trim() === "") return [`${pad}: description ontbreekt of is leeg`];
      return isEenZin(description) ? [] : [`${pad}: description is geen één zin`];
    });
    expect(fout).toEqual([]);
  });
});
