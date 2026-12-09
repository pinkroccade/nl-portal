import http from "k6/http";
import { check, group, sleep } from "k6";
import type { Options } from "k6/options";
import { inloggenAlle } from "../lib/auth.ts";
import { bewaarCookies, type Sessie } from "../lib/bff.ts";
import { gebruikerVoorVu, loadJourneyConfig } from "../lib/config.ts";
import { buildGraphqlRequest, eersteZaakUuid, graphqlErrors } from "../lib/graphql.ts";
import { kiesProfiel } from "../lib/profielen.ts";
import { journeyOperaties } from "../lib/queries.ts";

// Read-only journeys van een ingelogde burger: zakenlijst, zaakdetail (met documenten en statussen), taken en
// profiel (BRP). De burgers loggen eenmalig in via de BFF in `setup()` (ADR 0022: sessiecookie en CSRF, geen token);
// elke VU hergebruikt de sessie van zijn gebruiker. Het profiel (PERF_PROFILE: smoke, load of stress) bepaalt de belasting.
// setup() logt de hele pool in; bij meer dan 25 gebruikers pauzeert hij tegen de limiet van de inlog-start, dus de standaard van 60 s is te kort.
export const options: Options = { ...kiesProfiel(__ENV.PERF_PROFILE ?? "smoke", __ENV), setupTimeout: __ENV.PERF_SETUP_TIMEOUT ?? "10m" };

const { config, pool } = loadJourneyConfig(__ENV);
const denktijd = Number(__ENV.PERF_THINK_TIME ?? "1");
const metProfiel = (__ENV.PERF_BRP ?? "true") !== "false";

export function setup(): Sessie[] {
  const gebruikers = Array.from({ length: pool.aantal }, (_, i) => gebruikerVoorVu(pool, i + 1));
  return inloggenAlle(config, gebruikers);
}

function bevraag(operatie: keyof typeof journeyOperaties, sessie: Sessie, variables: object = {}) {
  const request = buildGraphqlRequest(journeyOperaties[operatie], sessie, config.host, variables);
  const response = http.post(config.graphqlUrl, request.body, { headers: request.headers, tags: { name: operatie } });
  // De BFF mag cookies verversen (bijvoorbeeld het CSRF-token); anders stuurt de VU een verouderde waarde mee.
  bewaarCookies(sessie.cookies, response.cookies);
  check(response, {
    [`${operatie}: HTTP 200`]: (r) => r.status === 200,
    [`${operatie}: zonder GraphQL-fouten`]: (r) => graphqlErrors(String(r.body)).length === 0,
  });
  return response;
}

export default function (sessies: Sessie[]) {
  const sessie = sessies[(__VU - 1) % sessies.length];

  let zaakUuid: string | undefined;
  group("zakenlijst", () => {
    zaakUuid = eersteZaakUuid(String(bevraag("getZaken", sessie).body));
  });
  sleep(denktijd);

  group("zaakdetail", () => {
    check(zaakUuid, { "zakenlijst bevat een zaak": (uuid) => uuid !== undefined });
    if (zaakUuid) {
      bevraag("getZaak", sessie, { id: zaakUuid });
    }
  });
  sleep(denktijd);

  group("taken", () => {
    bevraag("getTakenV2", sessie);
  });
  sleep(denktijd);

  if (metProfiel) {
    group("profiel", () => {
      bevraag("getPersoonV2", sessie);
    });
  }
}
