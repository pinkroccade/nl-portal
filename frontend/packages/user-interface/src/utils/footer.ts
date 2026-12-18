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
import type { FooterProps } from "@gemeente-denhaag/footer";
import type { IntlShape } from "react-intl";

/** De footerlinks van de tenant (`theme.footer`): alleen de URL per sleutel; een niet ingestelde link ontbreekt. */
export type FooterLinks = Partial<
  Record<
    | "privacy"
    | "voorwaarden"
    | "proclaimer"
    | "toegankelijkheid"
    | "cookies"
    | "vacatures"
    | "pers"
    | "telefoon"
    | "contactformulier",
    string
  >
>;

const JURIDISCH = [
  "privacy",
  "voorwaarden",
  "proclaimer",
  "toegankelijkheid",
  "cookies",
  "vacatures",
  "pers",
] as const;

/**
 * Bouwt de footer uit de links van de tenant. Het label komt uit de vertalingen, de URL uit het thema; een link zonder
 * URL wordt niet getoond en een footer zonder links is `undefined`. De backend weigert bij het opstarten alles behalve https en tel.
 */
export const footerGegevens = (
  intl: IntlShape,
  footer: FooterLinks | undefined,
  opties: { metContact?: boolean } = { metContact: true },
): FooterProps | undefined => {
  const legalData = JURIDISCH.flatMap((sleutel) => {
    const href = footer?.[sleutel];
    return href
      ? [{ label: intl.formatMessage({ id: `footer.legal.${sleutel}` }), href }]
      : [];
  });

  const links = [
    footer?.telefoon && {
      label: intl.formatMessage({ id: "footer.contact.telefoon" }),
      href: footer.telefoon,
    },
    footer?.contactformulier && {
      label: intl.formatMessage({ id: "footer.contact.formulier" }),
      href: footer.contactformulier,
    },
  ].filter((link): link is { label: string; href: string } => !!link);

  const contactData =
    opties.metContact && links.length > 0
      ? {
          title: intl.formatMessage({ id: "footer.contact.title" }),
          links,
          ...(footer?.contactformulier && {
            buttonLabel: intl.formatMessage({
              id: "footer.contact.buttonlabel",
            }),
            href: footer.contactformulier,
          }),
        }
      : undefined;

  if (legalData.length === 0 && !contactData) return undefined;
  return { legalData, contactData } as FooterProps;
};
