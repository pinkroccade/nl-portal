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
import { ReactNode, useState } from "react";
import { FormattedMessage, IntlShape, useIntl } from "react-intl";
import { Paragraph } from "@utrecht/component-library-react";
import { Button } from "@gemeente-denhaag/button";
import { FormField } from "@gemeente-denhaag/form-field";
import { FormLabel } from "@gemeente-denhaag/form-label";
import { Select, SelectOption } from "@gemeente-denhaag/select";
import {
  AfvalDatumNauwkeurigheid,
  GetAfvalBelastingjarenDocument,
  GetAfvalContactUrlDocument,
  GetAfvalVerbruikDocument,
  GetAfvalVerbruikQuery,
  PortaalFout,
} from "@nl-portal/nl-portal-api";
import DescriptionList from "../components/DescriptionList";
import FoutMelding from "../components/FoutMelding";
import styles from "../components/FoutMelding.module.scss";
import Notification, { NotificationProps } from "../components/Notification";
import PageGrid from "../components/PageGrid";
import PageHeader from "../components/PageHeader";
import PortalLink from "../components/PortalLink";
import SectionHeader from "../components/SectionHeader";
import Skeleton from "../components/Skeleton";
import Table from "../components/Table";
import { listViewHeight } from "../constants/skeleton";
import useModuleQuery from "../hooks/useModuleQuery";
import { veiligeExterneUrl } from "../utils/externe-url";

type Verbruik = GetAfvalVerbruikQuery["afvalVerbruik"];

/** Hoe een weigering van de module afval eruitziet (schermontwerp #926); een code die hier ontbreekt valt terug op de uitkomst, zie `meldingVoor`. */
interface Meldingtype {
  variant: NotificationProps["variant"];
  /** De jaarkiezer blijft staan, zodat de inwoner een ander jaar kan kiezen. */
  kiezer?: boolean;
  /** De melding eindigt op de contactlink van de gemeente. */
  contact?: boolean;
  /** De melding noemt het referentienummer (het correlatieId). */
  referentie?: boolean;
}

const MELDINGEN: Record<string, Meldingtype> = {
  AFVAL_GEEN_ADRES: { variant: "warning", contact: true },
  AFVAL_INSCHRIJFDATUM_ONTBREEKT: { variant: "warning", contact: true },
  AFVAL_ADRES_ONBEKEND: { variant: "warning", contact: true },
  AFVAL_PERIODE_ONGELDIG: { variant: "error", kiezer: true },
  AFVAL_NIET_BIJ_MACHTIGING: { variant: "info" },
  AFVAL_ALLEEN_VOOR_BURGER: { variant: "info" },
  KOPPELING_FOUT: {
    variant: "error",
    kiezer: true,
    contact: true,
    referentie: true,
  },
};

/**
 * De melding bij een fout van de pagina: eerst een bekende weigering uit `MELDINGEN`, dan een koppelingsfout met een code
 * zonder eigen melding (zoals `MODULE_NIET_GECONFIGUREERD` en `TENANT_ONTBREEKT`) in de weergave van `KOPPELING_FOUT`, dan
 * "module uit"; anders `undefined` (algemene weergave).
 */
const meldingVoor = (
  fout: PortaalFout,
): (Meldingtype & { sleutel: string }) | undefined => {
  const type = fout.code ? MELDINGEN[fout.code] : undefined;
  if (type && fout.code) return { ...type, sleutel: fout.code };
  if (fout.uitkomst === "koppelingsfout")
    return { ...MELDINGEN.KOPPELING_FOUT, sleutel: "KOPPELING_FOUT" };
  if (fout.uitkomst === "module-niet-beschikbaar")
    return { variant: "info", sleutel: "MODULE_UIT" };
  return undefined;
};

/**
 * Of `ModuleGate` de fout al meldt: bij een gedegradeerde module zet die "tijdelijk niet beschikbaar" boven de pagina, dus
 * de pagina zet er geen tweede melding "module uit" naast.
 */
const alGemeldDoorModuleGate = (fout: PortaalFout, degraded: boolean) =>
  degraded && meldingVoor(fout)?.sleutel === "MODULE_UIT";

const KIEZER_ID = "afval-belastingjaar";
const ADRES_ID = "afval-woonadres";

const adresRegel = (adres: Verbruik["adres"]) => {
  const nummer = `${adres.huisnummer}${adres.huisletter ?? ""}${
    adres.huisnummertoevoeging ? `-${adres.huisnummertoevoeging}` : ""
  }`;
  const straat = [adres.straat, nummer].filter(Boolean).join(" ");
  const plaats = [adres.postcode, adres.woonplaats].filter(Boolean).join(" ");
  return [straat, plaats].filter(Boolean).join(", ");
};

/**
 * De inschrijfdatum zoals de backend hem kan geven: een DAG is een volledige datum, een MAAND "maart 2025" en een JAAR "2025".
 * De datum is een kalenderdatum zonder tijdzone, dus UTC: anders schuift hij in een zone achter op UTC een dag terug.
 */
const inschrijfdatumTekst = (intl: IntlShape, verbruik: Verbruik) => {
  const opties: Intl.DateTimeFormatOptions = { timeZone: "UTC" };
  const datum = new Date(verbruik.inschrijfdatum);
  switch (verbruik.inschrijfdatumNauwkeurigheid) {
    case AfvalDatumNauwkeurigheid.Jaar:
      return intl.formatDate(datum, { ...opties, year: "numeric" });
    case AfvalDatumNauwkeurigheid.Maand:
      return intl.formatDate(datum, {
        ...opties,
        year: "numeric",
        month: "long",
      });
    default:
      return intl.formatDate(datum, {
        ...opties,
        year: "numeric",
        month: "long",
        day: "numeric",
      });
  }
};

const datumTekst = (intl: IntlShape, datumTijd: string) =>
  intl.formatDate(datumTijd, {
    year: "numeric",
    month: "long",
    day: "numeric",
  });

const getal = (intl: IntlShape, waarde: number | null) =>
  waarde === null
    ? ""
    : intl.formatNumber(waarde, { maximumFractionDigits: 2 });

const afvalsoort = (soort: {
  fractieCode: string;
  fractieOmschrijving: string | null;
}) => soort.fractieOmschrijving ?? soort.fractieCode;

type Eenheid = "kg" | "liter";

/** Het totaal per afvalsoort en eenheid; kilo's en liters tellen niet bij elkaar op. */
const totalen = (verbruik: Verbruik) => {
  const per = new Map<
    string,
    { soort: string; eenheid: Eenheid; totaal: number }
  >();
  const tel = (
    soort: { fractieCode: string; fractieOmschrijving: string | null },
    eenheid: Eenheid,
    waarde: number | null,
  ) => {
    const sleutel = `${soort.fractieCode}|${eenheid}`;
    const huidig = per.get(sleutel) ?? {
      soort: afvalsoort(soort),
      eenheid,
      totaal: 0,
    };
    per.set(sleutel, { ...huidig, totaal: huidig.totaal + (waarde ?? 0) });
  };
  verbruik.ledigingen.forEach((l) => tel(l, "kg", l.gewichtInKg));
  verbruik.stortingen.forEach((s) => tel(s, "liter", s.volumeInLiters));
  return [...per.values()].sort(
    (a, b) =>
      a.soort.localeCompare(b.soort) || a.eenheid.localeCompare(b.eenheid),
  );
};

const ContactLink = ({ url, children }: { url?: URL; children: ReactNode }) =>
  url ? (
    <PortalLink href={url.href}>{children}</PortalLink>
  ) : (
    <span>{children}</span>
  );

const Laden = () => {
  const intl = useIntl();
  return (
    <div role="status" aria-label={intl.formatMessage({ id: "afval.laden" })}>
      {[...Array(3)].map((_, index) => (
        <Skeleton key={index} height={listViewHeight} />
      ))}
    </div>
  );
};

const Foutweergave = ({
  fout,
  contactUrl,
}: {
  fout: PortaalFout;
  contactUrl?: URL;
}) => {
  const intl = useIntl();
  const type = meldingVoor(fout);

  if (!type) return <FoutMelding fout={fout} />;
  const { sleutel } = type;

  return (
    <div role={type.variant === "info" ? "status" : "alert"}>
      <Notification
        variant={type.variant}
        closable={false}
        title={intl.formatMessage({ id: `afval.fout.${sleutel}.title` })}
        text={
          <>
            <Paragraph>
              <FormattedMessage id={`afval.fout.${sleutel}.text`} />
              {type.contact && (
                <>
                  {" "}
                  <ContactLink url={contactUrl}>
                    <FormattedMessage id="afval.fout.contact" />
                  </ContactLink>
                  {type.referentie && (
                    <>
                      {" "}
                      <FormattedMessage id="afval.fout.KOPPELING_FOUT.suffix" />
                    </>
                  )}
                </>
              )}
            </Paragraph>
            {type.referentie && fout.correlatieId && (
              <Paragraph>
                <FormattedMessage
                  id="afval.fout.KOPPELING_FOUT.referentienummer"
                  values={{
                    referentienummer: (
                      <code className={styles["fout-melding__referentie"]}>
                        {fout.correlatieId}
                      </code>
                    ),
                  }}
                />
              </Paragraph>
            )}
          </>
        }
      />
    </div>
  );
};

const InschrijfMelding = ({
  verbruik,
  contactUrl,
}: {
  verbruik: Verbruik;
  contactUrl?: URL;
}) => {
  const intl = useIntl();
  const inschrijfjaar = Number(verbruik.inschrijfdatum.slice(0, 4));
  if (inschrijfjaar !== verbruik.belastingjaar) return null;

  if (verbruik.inschrijfdatumOnvolledig)
    return (
      <Notification
        variant="warning"
        closable={false}
        title={intl.formatMessage({ id: "afval.periode.onvolledig.title" })}
        text={
          <Paragraph>
            <FormattedMessage
              id="afval.periode.onvolledig"
              values={{
                contact: (delen) => (
                  <ContactLink url={contactUrl}>{delen}</ContactLink>
                ),
              }}
            />
          </Paragraph>
        }
      />
    );

  return (
    <Notification
      variant="info"
      closable={false}
      title={intl.formatMessage({ id: "afval.periode.title" })}
      text={
        <Paragraph>
          <FormattedMessage
            id="afval.periode.begint"
            values={{
              jaar: verbruik.belastingjaar,
              datum: inschrijfdatumTekst(intl, verbruik),
            }}
          />
        </Paragraph>
      }
    />
  );
};

const Woonadres = ({ verbruik }: { verbruik: Verbruik }) => {
  const intl = useIntl();
  const [open, setOpen] = useState(false);

  return (
    <div>
      <Button
        variant="secondary-action"
        aria-expanded={open}
        aria-controls={open ? ADRES_ID : undefined}
        onClick={() => setOpen((huidig) => !huidig)}
      >
        <FormattedMessage
          id={open ? "afval.adres.verberg" : "afval.adres.toon"}
        />
      </Button>
      {open && (
        <div
          id={ADRES_ID}
          role="group"
          aria-label={intl.formatMessage({ id: "afval.adres.title" })}
        >
          <DescriptionList
            titleTranslationId="afval.adres.title"
            items={[
              {
                title: intl.formatMessage({ id: "afval.adres.woonadres" }),
                detail: adresRegel(verbruik.adres),
              },
              {
                title: intl.formatMessage({ id: "afval.adres.inschrijfdatum" }),
                detail: inschrijfdatumTekst(intl, verbruik),
              },
            ]}
          />
          <Paragraph>
            <FormattedMessage id="afval.adres.uitleg" />
          </Paragraph>
        </div>
      )}
    </div>
  );
};

/**
 * Een sectie die leeg kan zijn, noemt in `emptyId` de tekst voor dat geval. Een sectie die de aanroeper alleen met rijen
 * rendert, geeft geen `emptyId` en toont dan niets bij nul rijen.
 */
type SectieProps = {
  titleId: string;
  aantalId?: string;
  jaar: number;
  headers: string[];
  rows: string[][];
} & ({ emptyId: string } | { emptyId?: undefined });

const Sectie = ({
  titleId,
  emptyId,
  aantalId,
  jaar,
  headers,
  rows,
}: SectieProps) => {
  const intl = useIntl();
  return (
    <section>
      <SectionHeader title={intl.formatMessage({ id: titleId })} />
      {rows.length === 0 ? (
        emptyId && (
          <Paragraph>
            <FormattedMessage id={emptyId} values={{ jaar }} />
          </Paragraph>
        )
      ) : (
        <>
          {aantalId && (
            <Paragraph>
              <FormattedMessage
                id={aantalId}
                values={{ aantal: rows.length }}
              />
            </Paragraph>
          )}
          <div
            role="region"
            aria-label={intl.formatMessage({ id: titleId })}
            // eslint-disable-next-line -- WCAG 1.4.10: een scrollbaar gebied moet met het toetsenbord focusbaar zijn
            tabIndex={0}
            style={{ overflowX: "auto" }}
          >
            <Table
              headers={headers.map((children) => ({ children, head: true }))}
              rows={rows.map((rij) => rij.map((children) => ({ children })))}
            />
          </div>
        </>
      )}
    </section>
  );
};

const Gegevens = ({
  verbruik,
  contactUrl,
}: {
  verbruik: Verbruik;
  contactUrl?: URL;
}) => {
  const intl = useIntl();
  const tekst = (id: string) => intl.formatMessage({ id });
  const rijen = totalen(verbruik);

  return (
    <>
      <InschrijfMelding verbruik={verbruik} contactUrl={contactUrl} />
      <Woonadres verbruik={verbruik} />
      <Sectie
        titleId="afval.geleegd.title"
        emptyId="afval.geleegd.empty"
        aantalId="afval.geleegd.aantal"
        jaar={verbruik.belastingjaar}
        headers={[
          tekst("afval.geleegd.datum"),
          tekst("afval.geleegd.afvalsoort"),
          tekst("afval.geleegd.kg"),
        ]}
        rows={verbruik.ledigingen.map((l) => [
          datumTekst(intl, l.datumTijd),
          afvalsoort(l),
          getal(intl, l.gewichtInKg),
        ])}
      />
      <Sectie
        titleId="afval.stortingen.title"
        emptyId="afval.stortingen.empty"
        aantalId="afval.stortingen.aantal"
        jaar={verbruik.belastingjaar}
        headers={[
          tekst("afval.stortingen.datum"),
          tekst("afval.stortingen.afvalsoort"),
          tekst("afval.stortingen.container"),
          tekst("afval.stortingen.liters"),
        ]}
        rows={verbruik.stortingen.map((s) => [
          datumTekst(intl, s.datumTijd),
          afvalsoort(s),
          s.containerTitel ?? s.containerId ?? "",
          getal(intl, s.volumeInLiters),
        ])}
      />
      {rijen.length > 0 && (
        <Sectie
          titleId="afval.totaal.title"
          jaar={verbruik.belastingjaar}
          headers={[
            tekst("afval.totaal.afvalsoort"),
            tekst("afval.totaal.totaal"),
            tekst("afval.totaal.eenheid"),
          ]}
          rows={rijen.map((rij) => [
            rij.soort,
            getal(intl, rij.totaal),
            tekst(`afval.eenheid.${rij.eenheid}`),
          ])}
        />
      )}
    </>
  );
};

/**
 * Mijn afval (#933): het afvalverbruik van het eigen woonadres per belastingjaar, op `useModuleQuery` (ADR 0028). De pagina kiest
 * zijn weergave op `fout.code` en `fout.uitkomst`; een code die ze niet kent valt terug op de algemene weergave van de uitkomst.
 * Boven de pagina staat in de route een `ModuleGate`, die een gedegradeerde module al meldt.
 */
const AfvalPage = () => {
  const intl = useIntl();
  const [gekozenJaar, setGekozenJaar] = useState<number>();
  const {
    data: jarenData,
    loading: jarenLoading,
    fout: jarenFout,
    degraded,
  } = useModuleQuery("afval", GetAfvalBelastingjarenDocument);
  const { data: contactData } = useModuleQuery(
    "afval",
    GetAfvalContactUrlDocument,
  );
  const jaren = jarenData?.afvalBelastingjaren;
  const jaar = gekozenJaar ?? jaren?.laatste;
  const {
    data: verbruikData,
    loading: verbruikLoading,
    fout: verbruikFout,
  } = useModuleQuery("afval", GetAfvalVerbruikDocument, {
    variables: { belastingjaar: jaar ?? 0 },
    skip: jaar === undefined,
  });

  const contactUrl = contactData?.afvalContactUrl
    ? veiligeExterneUrl(contactData.afvalContactUrl)
    : undefined;
  const fout = jarenFout ?? verbruikFout;
  const verbruik = verbruikData?.afvalVerbruik;
  // De kiezer blijft alleen bij een weigering die hem houdt; een andere fout haalt hem weg.
  const behoudtKiezer = !fout || meldingVoor(fout)?.kiezer === true;
  const toonKiezer = Boolean(jaren) && !jarenFout && behoudtKiezer;

  return (
    <PageGrid variant="medium">
      <PageHeader title={<FormattedMessage id="afval.title" />}>
        <Paragraph>
          <FormattedMessage id="afval.subtitle" />
        </Paragraph>
      </PageHeader>
      {jarenLoading ? (
        <Laden />
      ) : (
        <>
          {jaren && toonKiezer && (
            <FormField>
              <FormLabel htmlFor={KIEZER_ID}>
                {intl.formatMessage({ id: "afval.jaar.label" })}
              </FormLabel>
              <Select
                id={KIEZER_ID}
                value={String(jaar)}
                onChange={(event) => setGekozenJaar(Number(event.target.value))}
              >
                {Array.from(
                  { length: jaren.laatste - jaren.eerste + 1 },
                  (_, index) => jaren.eerste + index,
                ).map((optie) => (
                  <SelectOption key={optie} value={String(optie)}>
                    {optie}
                  </SelectOption>
                ))}
              </Select>
            </FormField>
          )}
          {fout && !alGemeldDoorModuleGate(fout, degraded) ? (
            <Foutweergave fout={fout} contactUrl={contactUrl} />
          ) : !fout && (verbruikLoading || !verbruik) ? (
            <Laden />
          ) : verbruik ? (
            <Gegevens verbruik={verbruik} contactUrl={contactUrl} />
          ) : null}
        </>
      )}
    </PageGrid>
  );
};

export default AfvalPage;
