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
/**
 * vitepress-plugin-llms 1.15.0 zet de base niet voor links in mappen met een gelijknamige .md
 * (bijvoorbeeld kubernetes.md naast kubernetes/). Deze stap herstelt dat in de linklijst van llms.txt.
 */
export function corrigeerLlmsTxt(tekst: string, base: string): string {
  const voorvoegsel = base.endsWith("/") ? base : `${base}/`;
  return tekst
    .split("\n")
    .map((regel, i) => {
      if (i === 0 && regel.startsWith("# ")) return regel.replace(/<[^>]+>/g, "").replace(/\s+/g, " ").trim();
      if (voorvoegsel === "/") return regel;
      return regel.replace(/^(- \[[^\]]*\]\()(\/(?!\/)[^)]*)\)/, (hele, kop: string, pad: string) =>
        pad.startsWith(voorvoegsel) ? hele : `${kop}${voorvoegsel}${pad.slice(1)})`,
      );
    })
    .join("\n");
}

/**
 * De plugin zet op elke pagina een `<link rel="describedby">` naar llms.txt. Faalt de build als die link
 * ontbreekt of de base mist, bijvoorbeeld na een pluginupgrade.
 */
export function controleerDescribedby(html: string, base: string): void {
  const voorvoegsel = base.endsWith("/") ? base : `${base}/`;
  const verwacht = `${voorvoegsel}llms.txt`;
  const links = html.match(/<link\b[^>]*>/g) ?? [];
  const gevonden = links.filter(
    (link) => /\brel="describedby"/.test(link) && link.includes(`href="${verwacht}"`),
  ).length;
  if (gevonden !== 1) {
    throw new Error(`index.html moet precies één <link rel="describedby" href="${verwacht}"> hebben, gevonden: ${gevonden}`);
  }
}
