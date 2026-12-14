/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  act,
  fireEvent,
  render,
  renderHook,
  waitFor,
} from "@testing-library/react";
import { IntlProvider } from "react-intl";
import {
  DEFAULT_LOCALES,
  EN_GB_MESSAGES,
  NL_NL_MESSAGES,
} from "@nl-portal/nl-portal-localization";
import {
  useSessieFetch,
  SessionContext,
  type SessionContextInterface,
} from "@nl-portal/nl-portal-authentication";
import FormIoUploader, {
  PortalFileUpload,
} from "../../components/formio/FormIoUploader";
import { itIsAccessible } from "../axe";

describe("FormIoUploader", () => {
  it("is truthy", () => {
    expect(FormIoUploader).toBeTruthy();
  });
});

describe("PortalFileUpload", () => {
  let fetchMock: ReturnType<typeof vi.fn>;
  const onUploadStart = vi.fn();
  const onUploadEnd = vi.fn();
  const onChange = vi.fn();

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    vi.spyOn(document, "cookie", "get").mockReturnValue(
      "__Host-XSRF-TOKEN=token-1",
    );
    sessionStorage.setItem("REST_URI", "/api");
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    onUploadStart.mockClear();
    onUploadEnd.mockClear();
    onChange.mockClear();
    sessionStorage.clear();
  });

  const toon = () =>
    render(
      <IntlProvider locale="nl" messages={{}} onError={() => {}}>
        <PortalFileUpload
          id="upload"
          context={{ zaak: { id: "z1" } }}
          multiple
          onChange={onChange}
          onUploadStart={onUploadStart}
          onUploadEnd={onUploadEnd}
          informatieobjecttype="/type/{{ zaak.id }}"
          taakId="taak-1"
        />
      </IntlProvider>,
    );

  itIsAccessible(() => (
    <IntlProvider locale="nl" messages={{}} onError={() => {}}>
      <PortalFileUpload
        id="upload"
        context={{ zaak: { id: "z1" } }}
        onChange={onChange}
        informatieobjecttype="/type/{{ zaak.id }}"
        taakId="taak-1"
      />
    </IntlProvider>
  ));

  const kiesBestand = (container: HTMLElement) => {
    const invoer = container.querySelector(
      "input[type=file]",
    ) as HTMLInputElement;
    const bestand = new File(["abc"], "bijlage.txt", { type: "text/plain" });
    fireEvent.change(invoer, { target: { files: [bestand] } });
  };

  it("uploadt same-origin met het CSRF-token en zonder Authorization-header", async () => {
    fetchMock.mockResolvedValue(
      new Response(JSON.stringify({ url: "/doc/1" }), { status: 200 }),
    );
    const { container } = toon();

    kiesBestand(container);

    await waitFor(() => expect(onUploadEnd).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/taak/taak-1/document/content");
    expect(init.method).toBe("POST");
    expect(init.credentials).toBe("same-origin");
    expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("token-1");
    expect((init.body as FormData).get("informatieobjecttype")).toBe(
      "/type/z1",
    );
    expect(onUploadStart).toHaveBeenCalledTimes(1);
    await waitFor(() =>
      expect(onChange).toHaveBeenLastCalledWith([
        expect.objectContaining({ url: "/doc/1", isUploaded: true }),
      ]),
    );
  });

  it("verwijdert het bestand weer bij een mislukte upload", async () => {
    fetchMock.mockResolvedValue(new Response("nee", { status: 403 }));
    const { container } = toon();

    kiesBestand(container);

    await waitFor(() => expect(onUploadEnd).toHaveBeenCalled());
    await waitFor(() => expect(onChange).toHaveBeenLastCalledWith([]));
  });

  describe("uploadfouten met de gedeelde foutvertaling (#1190)", () => {
    const toonMetTeksten = (
      locale: "nl" | "en" = "nl",
      messages = NL_NL_MESSAGES[DEFAULT_LOCALES.DUTCH],
    ) =>
      render(
        <IntlProvider locale={locale} messages={messages} onError={() => {}}>
          <PortalFileUpload
            id="upload"
            context={{}}
            multiple
            onChange={onChange}
            onUploadStart={onUploadStart}
            onUploadEnd={onUploadEnd}
            taakId="taak-1"
          />
        </IntlProvider>,
      );

    const problem = (status: number, code: string) =>
      new Response(JSON.stringify({ status, code }), {
        status,
        headers: { "Content-Type": "application/problem+json" },
      });

    // De Alert van het design system zet zelf geen role; die blijft zoals hij was (#1190). De melding herken je aan zijn klasse.
    const vindMelding = async (container: HTMLElement) => {
      await waitFor(() =>
        expect(container.querySelector(".denhaag-alert")).not.toBeNull(),
      );
      return container.querySelector(".denhaag-alert") as HTMLElement;
    };

    it.each([
      [
        400,
        "VIRUS_GEVONDEN",
        "Dit bestand kan niet worden verwerkt omdat onze antivirusscanner het als verdacht signaleert. Probeer een ander bestand.",
      ],
      [
        413,
        "BESTAND_TE_GROOT",
        "Dit bestand is te groot. Kies een kleiner bestand.",
      ],
      [
        400,
        "MIME_TYPE_NIET_TOEGESTAAN",
        "Dit type bestand kan niet worden geüpload. Kies een ander bestandstype.",
      ],
      [
        503,
        "VIRUSSCAN_NIET_BESCHIKBAAR",
        "Het bestand kan nu niet worden gecontroleerd. Probeer het later opnieuw.",
      ],
      [
        403,
        "GEEN_TOEGANG",
        "U heeft geen toegang tot deze gegevens of dit document.",
      ],
    ])("toont bij %i %s de eigen inwonertekst", async (status, code, tekst) => {
      fetchMock.mockResolvedValue(problem(status, code));
      const { container } = toonMetTeksten();

      kiesBestand(container);

      const alert = await vindMelding(container);
      expect(alert.textContent).toContain(tekst);
      await waitFor(() => expect(onChange).toHaveBeenLastCalledWith([]));
    });

    it("toont de Engelse tekst bij en-GB", async () => {
      fetchMock.mockResolvedValue(problem(400, "VIRUS_GEVONDEN"));
      const { container } = toonMetTeksten(
        "en",
        EN_GB_MESSAGES[DEFAULT_LOCALES.ENGLISH],
      );

      kiesBestand(container);

      expect((await vindMelding(container)).textContent).toContain(
        "This file cannot be processed because our antivirus scanner flags it as suspicious. Try another file.",
      );
    });

    it("toont bij een onbekende code de generieke uploadtekst", async () => {
      fetchMock.mockResolvedValue(problem(400, "IETS_NIEUWS"));
      const { container } = toonMetTeksten();

      kiesBestand(container);

      expect((await vindMelding(container)).textContent).toContain(
        "Er is een fout opgetreden tijdens het uploaden van het bestand.",
      );
    });

    it("toont bij een niet-JSON-antwoord de generieke uploadtekst", async () => {
      fetchMock.mockResolvedValue(
        new Response("<html>fout</html>", { status: 500 }),
      );
      const { container } = toonMetTeksten();

      kiesBestand(container);

      expect((await vindMelding(container)).textContent).toContain(
        "Er is een fout opgetreden tijdens het uploaden van het bestand.",
      );
    });

    it("toont geen virusnaam of technische details uit het antwoord", async () => {
      fetchMock.mockResolvedValue(
        new Response(
          JSON.stringify({
            code: "VIRUS_GEVONDEN",
            detail: "Eicar-Test-Signature",
          }),
          { status: 400 },
        ),
      );
      const { container } = toonMetTeksten();

      kiesBestand(container);

      const alert = await vindMelding(container);
      expect(alert.textContent).not.toContain("Eicar");
      expect(alert.textContent).not.toContain("VIRUS_GEVONDEN");
    });
  });

  it("verwerkt een netwerkfout als mislukte upload", async () => {
    fetchMock.mockRejectedValue(new TypeError("netwerk"));
    const { container } = toon();

    kiesBestand(container);

    await waitFor(() => expect(onUploadEnd).toHaveBeenCalled());
    await waitFor(() => expect(onChange).toHaveBeenLastCalledWith([]));
  });

  it("meldt een verlopen sessie bij een 401 en verwijdert het bestand", async () => {
    const markeerVerlopen = vi.fn();
    fetchMock.mockResolvedValue(new Response("nee", { status: 401 }));
    const { container } = render(
      <SessionContext.Provider
        value={{ markeerVerlopen } as unknown as SessionContextInterface}
      >
        <IntlProvider locale="nl" messages={{}} onError={() => {}}>
          <PortalFileUpload
            id="upload"
            context={{}}
            multiple
            onChange={onChange}
            onUploadStart={onUploadStart}
            onUploadEnd={onUploadEnd}
            taakId="taak-1"
          />
        </IntlProvider>
      </SessionContext.Provider>,
    );

    kiesBestand(container);

    await waitFor(() => expect(onUploadEnd).toHaveBeenCalled());
    expect(markeerVerlopen).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(onChange).toHaveBeenLastCalledWith([]));
  });

  it("gebruikt een meegegeven sessieFetch, voor gebruik buiten de React-boom van Form.io", async () => {
    const sessieFetch = vi
      .fn()
      .mockResolvedValue(new Response("nee", { status: 401 }));
    const { container } = render(
      <IntlProvider locale="nl" messages={{}} onError={() => {}}>
        <PortalFileUpload
          id="upload"
          context={{}}
          multiple
          onChange={onChange}
          onUploadStart={onUploadStart}
          onUploadEnd={onUploadEnd}
          taakId="taak-1"
          sessieFetch={sessieFetch}
        />
      </IntlProvider>,
    );

    kiesBestand(container);

    await waitFor(() => expect(onUploadEnd).toHaveBeenCalled());
    expect(sessieFetch).toHaveBeenCalledTimes(1);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("geeft options.sessieFetch via attach() door aan de upload, zodat een 401 de sessie als verlopen meldt", async () => {
    const markeerVerlopen = vi.fn();
    fetchMock.mockResolvedValue(new Response("nee", { status: 401 }));
    const { result } = renderHook(() => useSessieFetch(), {
      wrapper: ({ children }) => (
        <SessionContext.Provider
          value={{ markeerVerlopen } as unknown as SessionContextInterface}
        >
          {children}
        </SessionContext.Provider>
      ),
    });
    const uploader = new FormIoUploader(
      { type: "portalFileUpload", key: "bijlage", label: "Bijlage" },
      { taakId: "taak-1", sessieFetch: result.current },
      {},
    );
    const element = document.createElement("div");
    document.body.appendChild(element);
    element.innerHTML = uploader.render();
    await act(async () => {
      uploader.attach(element);
    });

    kiesBestand(element);

    await waitFor(() => expect(markeerVerlopen).toHaveBeenCalledTimes(1));
    uploader.detach();
    element.remove();
  });

  it("waarschuwt in dev als de uploader geen sessieFetch kreeg en buiten een SessionProvider draait", () => {
    const waarschuwing = vi.spyOn(console, "warn").mockImplementation(() => {});

    toon();

    expect(waarschuwing).toHaveBeenCalledWith(
      expect.stringContaining("sessieFetch"),
    );
  });

  it("waarschuwt niet als er een SessionProvider is", () => {
    const waarschuwing = vi.spyOn(console, "warn").mockImplementation(() => {});

    render(
      <SessionContext.Provider
        value={
          { markeerVerlopen: vi.fn() } as unknown as SessionContextInterface
        }
      >
        <IntlProvider locale="nl" messages={{}} onError={() => {}}>
          <PortalFileUpload
            id="upload"
            context={{}}
            multiple
            onChange={onChange}
            onUploadStart={onUploadStart}
            onUploadEnd={onUploadEnd}
            taakId="taak-1"
          />
        </IntlProvider>
      </SessionContext.Provider>,
    );

    expect(waarschuwing).not.toHaveBeenCalled();
  });
});
