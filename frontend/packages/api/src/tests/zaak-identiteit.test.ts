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
import { InMemoryCache } from "@apollo/client";
import { describe, expect, it } from "vitest";
import { defaultInMemoryCacheOptions } from "../constants/apollo-cache";
import {
  zaakCacheSleutel,
  zaakDocumentPad,
  zaakLijstSleutel,
  zaakPad,
} from "../zaak-identiteit/zaak-identiteit";

const uuid = "6f268986-17c2-4045-9340-94101bfad3ca";

describe("zaakPad", () => {
  it("geeft de route van de hoofdbron zonder bron", () => {
    expect(zaakPad({ uuid })).toBe(
      "/zaken/zaak/6f268986-17c2-4045-9340-94101bfad3ca",
    );
  });

  it("zet de bronsleutel in de route met bron", () => {
    expect(zaakPad({ uuid, bron: "zgw-b" })).toBe(
      "/zaken/zgw-b/6f268986-17c2-4045-9340-94101bfad3ca",
    );
  });

  it("leest de sleutel ook uit het GraphQL-veld Zaak.bron", () => {
    expect(zaakPad({ uuid, bron: { sleutel: "zgw-b" } })).toBe(
      "/zaken/zgw-b/6f268986-17c2-4045-9340-94101bfad3ca",
    );
  });

  it("behandelt een lege bron als de hoofdbron", () => {
    expect(zaakPad({ uuid, bron: null })).toBe(
      "/zaken/zaak/6f268986-17c2-4045-9340-94101bfad3ca",
    );
  });

  it("laat een routeparameter voor de bron staan", () => {
    expect(zaakPad({ uuid: ":id", bron: ":bron" })).toBe("/zaken/:bron/:id");
  });

  it("codeert een bronsleutel met speciale tekens", () => {
    expect(zaakPad({ uuid, bron: "a/b" })).toBe(
      "/zaken/a%2Fb/6f268986-17c2-4045-9340-94101bfad3ca",
    );
  });

  it("ondersteunt een routeparameter als uuid", () => {
    expect(zaakPad({ uuid: ":id" })).toBe("/zaken/zaak/:id");
  });
});

describe("zaakCacheSleutel", () => {
  it("houdt de Apollo-sleutel van nu zonder bron", () => {
    expect(zaakCacheSleutel({ uuid })).toBe(
      'Zaak:{"uuid":"6f268986-17c2-4045-9340-94101bfad3ca"}',
    );
  });

  it("maakt de sleutel bronspecifiek met bron", () => {
    expect(zaakCacheSleutel({ uuid, bron: "zgw-b" })).toBe(
      'Zaak:{"bron":"zgw-b","uuid":"6f268986-17c2-4045-9340-94101bfad3ca"}',
    );
  });
});

describe("zaakLijstSleutel", () => {
  it("gebruikt de uuid zonder bron", () => {
    expect(zaakLijstSleutel({ uuid })).toBe(uuid);
  });

  it("voegt de bron toe en houdt gelijke uuid's uit twee bronnen uit elkaar", () => {
    const a = zaakLijstSleutel({ uuid, bron: "a" });
    const b = zaakLijstSleutel({ uuid, bron: "b" });
    expect(a).toBe(`a:${uuid}`);
    expect(a).not.toBe(b);
  });
});

describe("zaakDocumentPad", () => {
  it("geeft het contentpad van het document zonder bron", () => {
    expect(zaakDocumentPad({ uuid }, "DOC-1")).toBe(
      "/zakenapi/zaakdocument/DOC-1/content",
    );
  });

  it("zet de bron in het contentpad met bron", () => {
    expect(zaakDocumentPad({ uuid, bron: "zgw-b" }, "DOC-1")).toBe(
      "/zakenapi/zaakdocument/zgw-b/DOC-1/content",
    );
  });

  it("leest de bron ook uit Zaak.bron", () => {
    expect(zaakDocumentPad({ uuid, bron: { sleutel: "zgw-b" } }, "DOC-1")).toBe(
      "/zakenapi/zaakdocument/zgw-b/DOC-1/content",
    );
  });
});

describe("Apollo-cache", () => {
  it("identificeert een Zaak met de zaakCacheSleutel", () => {
    const cache = new InMemoryCache(defaultInMemoryCacheOptions);
    expect(cache.identify({ __typename: "Zaak", uuid })).toBe(
      'Zaak:{"uuid":"6f268986-17c2-4045-9340-94101bfad3ca"}',
    );
  });

  it("houdt dezelfde uuid uit twee bronnen uit elkaar in de cache", () => {
    const cache = new InMemoryCache(defaultInMemoryCacheOptions);
    const a = cache.identify({
      __typename: "Zaak",
      uuid,
      bron: { __typename: "ZaakBronVerwijzing", sleutel: "a", label: "A" },
    });
    const b = cache.identify({
      __typename: "Zaak",
      uuid,
      bron: { __typename: "ZaakBronVerwijzing", sleutel: "b", label: "B" },
    });
    expect(a).toBe(`Zaak:{"bron":"a","uuid":"${uuid}"}`);
    expect(a).not.toBe(b);
  });
});
