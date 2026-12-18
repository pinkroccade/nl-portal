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
import { createIntl } from "react-intl";
import { describe, expect, it } from "vitest";
import { footerGegevens } from "../../utils/footer";

const intl = createIntl({
  locale: "nl",
  onError: () => {},
  messages: {
    "footer.legal.privacy": "Privacy",
    "footer.legal.pers": "Pers",
    "footer.contact.title": "Contact",
    "footer.contact.telefoon": "Bel ons",
    "footer.contact.formulier": "Stel een vraag",
    "footer.contact.buttonlabel": "Contactpagina",
  },
});

describe("footerGegevens", () => {
  it("toont een ingestelde link met label uit de vertalingen en url uit het thema", () => {
    const { legalData } = footerGegevens(intl, {
      privacy: "https://gemeente.example/privacy",
      pers: "https://gemeente.example/pers",
    });

    expect(legalData).toEqual([
      { label: "Privacy", href: "https://gemeente.example/privacy" },
      { label: "Pers", href: "https://gemeente.example/pers" },
    ]);
  });

  it("laat een niet ingestelde link weg", () => {
    const { legalData } = footerGegevens(intl, {
      pers: "https://gemeente.example/pers",
    });

    expect(legalData).toEqual([
      { label: "Pers", href: "https://gemeente.example/pers" },
    ]);
  });

  it("zonder footerblok is er niets te tonen", () => {
    const gegevens = footerGegevens(intl, undefined);

    expect(gegevens.legalData).toEqual([]);
    expect(gegevens.contactData).toBeUndefined();
  });

  it("toont het telefoonnummer als tel-link en het formulier met de contactknop", () => {
    const { contactData } = footerGegevens(intl, {
      telefoon: "tel:+31701234567",
      contactformulier: "https://gemeente.example/contact",
    });

    expect(contactData).toEqual({
      title: "Contact",
      links: [
        { label: "Bel ons", href: "tel:+31701234567" },
        { label: "Stel een vraag", href: "https://gemeente.example/contact" },
      ],
      buttonLabel: "Contactpagina",
      href: "https://gemeente.example/contact",
    });
  });

  it("toont zonder contactformulier geen contactknop", () => {
    const { contactData } = footerGegevens(intl, {
      telefoon: "tel:+31701234567",
    });

    expect(contactData).toEqual({
      title: "Contact",
      links: [{ label: "Bel ons", href: "tel:+31701234567" }],
    });
  });

  it("laat het contactblok weg als alleen juridische links zijn ingesteld of contact niet gevraagd is", () => {
    expect(
      footerGegevens(intl, { privacy: "https://gemeente.example/p" })
        .contactData,
    ).toBeUndefined();
    expect(
      footerGegevens(
        intl,
        { telefoon: "tel:+31701234567" },
        { metContact: false },
      ).contactData,
    ).toBeUndefined();
  });
});
