// Demo-BRP-data voor een eigen BSN (#676): de standaard demodata van de personen-mock plus Merel Kooyman onder het BSN van de
// demonstrateur, zodat een wallet-login met dat BSN dummygegevens uit de Haal Centraal-mock haalt. Het BSN staat alleen in
// de gitignored `docker-compose/.env` (DEMO_BSN) en in het gegenereerde bestand onder `.generated`.

const MEREL_BSN = "999993847";

/** Elfproef op precies negen cijfers (gelijk aan `Inlogbeslisser.geldigBsn`). */
export function geldigBsn(bsn) {
  if (typeof bsn !== "string" || !/^[0-9]{9}$/.test(bsn)) return false;
  let som = 0;
  for (let i = 0; i < 8; i++) som += (9 - i) * Number(bsn[i]);
  som -= Number(bsn[8]);
  return som % 11 === 0;
}

/** @param {object[]} basis personen-test-data.json; @param {string} bsn het demo-BSN. */
export function maakDemoBrpData(basis, bsn) {
  if (!geldigBsn(bsn)) throw new Error("DEMO_BSN is geen geldig BSN (negen cijfers, elfproef)");
  if (basis.some((p) => p.burgerservicenummer === bsn)) throw new Error(`DEMO_BSN ${"*".repeat(5)}${bsn.slice(-4)} bestaat al in de demodata`);
  const merel = basis.find((p) => p.burgerservicenummer === MEREL_BSN);
  if (!merel) throw new Error(`De demodata mist de persoon met BSN ${MEREL_BSN}`);
  const hoogste = Math.max(...basis.map((p) => Number(p.aNummer)));
  return [...basis, { ...structuredClone(merel), burgerservicenummer: bsn, aNummer: String(hoogste + 1) }];
}
