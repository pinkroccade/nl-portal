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
import { describe, expect, it } from "vitest";
import { CombinedGraphQLErrors, ServerError } from "@apollo/client";
import {
  FOUTCODE_UITKOMST,
  vertaalFout,
  vertaalRestAntwoord,
  vertaalRestStatus,
} from "../../contexts/fout-taxonomie";
import foutcodesSnapshot from "../../../../../../backend/architecture-test/src/test/resources/foutcodes.snapshot?raw";

const graphqlFout = (extensions: Record<string, unknown>) =>
  new CombinedGraphQLErrors({
    data: null,
    errors: [{ message: "fout", extensions }],
  });

const serverFout = (status: number) =>
  new ServerError("fout", {
    response: new Response(null, { status }),
    bodyText: "",
  });

// De lijst van de backend (FoutcodesTest); een nieuwe code zonder mapping laat deze test falen.
const backendCodes = foutcodesSnapshot
  .split(/\r?\n/)
  .filter((regel) => regel && !regel.startsWith("#"))
  .map((regel) => regel.split(":")[1].trim());

describe("fouttaxonomie (ADR 0028)", () => {
  it.each([...new Set(backendCodes)])(
    "heeft een uitkomst voor backendcode %s",
    (code) => {
      expect(FOUTCODE_UITKOMST[code]).toBeDefined();
    },
  );

  it("vertaalt een koppelingsfout met het correlatieId als referentienummer", () => {
    expect(
      vertaalFout(
        graphqlFout({ code: "KOPPELING_FOUT", correlatieId: "c0ffee-1" }),
      ),
    ).toEqual({
      uitkomst: "koppelingsfout",
      code: "KOPPELING_FOUT",
      correlatieId: "c0ffee-1",
    });
  });

  it.each([
    ["MODULE_NIET_GECONFIGUREERD", "koppelingsfout"],
    ["TENANT_ONTBREEKT", "koppelingsfout"],
    ["MODULE_NOT_AVAILABLE", "module-niet-beschikbaar"],
    ["ENDPOINT_NIET_GEREGISTREERD", "module-niet-beschikbaar"],
    ["UNAUTHENTICATED", "sessie-verlopen"],
    ["ONBEKENDE_FOUT", "onverwacht"],
    ["IETS_NIEUWS", "onverwacht"],
  ])("vertaalt GraphQL-code %s naar %s", (code, uitkomst) => {
    expect(vertaalFout(graphqlFout({ code })).uitkomst).toBe(uitkomst);
  });

  it("geeft het correlatieId ook bij een onverwachte fout mee", () => {
    expect(
      vertaalFout(graphqlFout({ code: "ONBEKENDE_FOUT", correlatieId: "x-9" })),
    ).toEqual({
      uitkomst: "onverwacht",
      code: "ONBEKENDE_FOUT",
      correlatieId: "x-9",
    });
  });

  it.each([
    [401, "sessie-verlopen"],
    [404, "module-niet-beschikbaar"],
    [503, "module-niet-beschikbaar"],
    [500, "onverwacht"],
    // Een bron-401 of -403 komt als 502 (KOPPELING_FOUT) bij de frontend (#1141): nooit een verlopen sessie.
    [502, "onverwacht"],
  ])("vertaalt HTTP-status %i naar %s", (status, uitkomst) => {
    expect(vertaalFout(serverFout(status)).uitkomst).toBe(uitkomst);
    expect(vertaalRestStatus(status)).toBe(uitkomst);
  });

  it("leest een REST-403 als geen toegang: de eigen backend weigert een object, de sessie is niet verlopen (#1172)", () => {
    expect(vertaalRestStatus(403)).toBe("geen-toegang");
  });

  it("leest een HTTP-403 op GraphQL als verlopen sessie: dat is alleen de origin-/CSRF-controle van de BFF", () => {
    expect(vertaalFout(serverFout(403)).uitkomst).toBe("sessie-verlopen");
  });

  it("vertaalt de GraphQL-code GEEN_TOEGANG naar geen toegang", () => {
    expect(vertaalFout(graphqlFout({ code: "GEEN_TOEGANG" })).uitkomst).toBe(
      "geen-toegang",
    );
  });

  it("geeft de code van de zwaarste fout ongewijzigd mee, ook als de code onbekend is", () => {
    const fout = new CombinedGraphQLErrors({
      data: null,
      errors: [
        { message: "a", extensions: { code: "AFVAL_GEEN_ADRES" } },
        { message: "b", extensions: { code: "KOPPELING_FOUT" } },
        { message: "c", extensions: { code: "IETS_NIEUWS" } },
      ],
    });
    expect(vertaalFout(fout).code).toBe("KOPPELING_FOUT");
    expect(vertaalFout(graphqlFout({ code: "IETS_NIEUWS" })).code).toBe(
      "IETS_NIEUWS",
    );
  });

  it("laat de code weg zonder extensions.code, bij HTTP-fouten en netwerkfouten", () => {
    expect(vertaalFout(graphqlFout({}))).toEqual({ uitkomst: "onverwacht" });
    expect(vertaalFout(serverFout(503))).toEqual({
      uitkomst: "module-niet-beschikbaar",
    });
  });

  it("vertaalt een netwerkfout naar onverwacht", () => {
    expect(vertaalFout(new TypeError("Failed to fetch"))).toEqual({
      uitkomst: "onverwacht",
    });
  });
});

describe("vertaalRestAntwoord (#1190)", () => {
  const problem = (status: number, code: string) =>
    new Response(JSON.stringify({ status, code }), {
      status,
      headers: { "Content-Type": "application/problem+json" },
    });

  it.each([
    [400, "VIRUS_GEVONDEN", "bestand-verdacht"],
    [413, "BESTAND_TE_GROOT", "bestand-te-groot"],
    [400, "MIME_TYPE_NIET_TOEGESTAAN", "bestandstype-niet-toegestaan"],
    [503, "VIRUSSCAN_NIET_BESCHIKBAAR", "bestand-niet-controleerbaar"],
    [403, "GEEN_TOEGANG", "geen-toegang"],
  ])("leest status %i met code %s als %s", async (status, code, uitkomst) => {
    expect(await vertaalRestAntwoord(problem(status, code))).toEqual({
      uitkomst,
      code,
    });
  });

  it("valt bij een onbekende code terug op de HTTP-status en houdt de code", async () => {
    expect(await vertaalRestAntwoord(problem(400, "IETS_NIEUWS"))).toEqual({
      uitkomst: "onverwacht",
      code: "IETS_NIEUWS",
    });
    expect(await vertaalRestAntwoord(problem(401, "IETS_NIEUWS"))).toEqual({
      uitkomst: "sessie-verlopen",
      code: "IETS_NIEUWS",
    });
  });

  it("valt bij een antwoord zonder JSON-body terug op de HTTP-status", async () => {
    expect(
      await vertaalRestAntwoord(new Response("<html>", { status: 503 })),
    ).toEqual({ uitkomst: "module-niet-beschikbaar" });
    expect(
      await vertaalRestAntwoord(new Response("tekst", { status: 400 })),
    ).toEqual({ uitkomst: "onverwacht" });
  });

  it("negeert een JSON-body zonder tekstcode", async () => {
    expect(
      await vertaalRestAntwoord(
        new Response(JSON.stringify({ code: 5 }), { status: 500 }),
      ),
    ).toEqual({ uitkomst: "onverwacht" });
    expect(
      await vertaalRestAntwoord(new Response("null", { status: 500 })),
    ).toEqual({ uitkomst: "onverwacht" });
  });

  it("laat de body van het antwoord leesbaar voor de aanroeper", async () => {
    const response = problem(400, "VIRUS_GEVONDEN");
    await vertaalRestAntwoord(response);
    expect(await response.json()).toMatchObject({ code: "VIRUS_GEVONDEN" });
  });
});
