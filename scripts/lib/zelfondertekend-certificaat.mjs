// Een zelfondertekend certificaat met bijbehorend RSA-sleutelpaar (DER met alleen node:crypto, geen dependency), zodat Keycloak
// het certificaat kan vastpinnen. Gedeeld door de DigiD-simulator in dev:setup (scripts/lib/digid-sim.mjs) en de integratietests
// (keycloak/integratietest/saml-idp.mjs); alleen voor test en lokale ontwikkeling, nooit voor echte koppelingen.
import { createSign, generateKeyPairSync, randomBytes } from "node:crypto";

const derLength = (n) => (n < 128 ? Buffer.from([n]) : n < 256 ? Buffer.from([0x81, n]) : Buffer.from([0x82, n >> 8, n & 255]));
const tlv = (tag, ...parts) => {
  const content = Buffer.concat(parts);
  return Buffer.concat([Buffer.from([tag]), derLength(content.length), content]);
};
const seq = (...parts) => tlv(0x30, ...parts);
const integer = (buf) => tlv(2, buf[0] & 0x80 ? Buffer.concat([Buffer.from([0]), buf]) : buf);
const oid = (dotted) => {
  const parts = dotted.split(".").map(Number);
  const bytes = [parts[0] * 40 + parts[1]];
  for (const part of parts.slice(2)) {
    const chunk = [part & 0x7f];
    for (let rest = part >> 7; rest; rest >>= 7) chunk.unshift((rest & 0x7f) | 0x80);
    bytes.push(...chunk);
  }
  return tlv(6, Buffer.from(bytes));
};
const utcTime = (date) => tlv(0x17, Buffer.from(`${date.toISOString().slice(2, 19).replace(/[-:T]/g, "")}Z`));

/**
 * Een nieuw RSA-sleutelpaar met zelfondertekend certificaat; `certificaat` is base64 van de DER, zoals Keycloak het verwacht.
 * `geldigheidMs` is hoe lang het certificaat na nu geldt (standaard een dag: genoeg voor een testrun).
 */
export function nieuweSleutel(naam, geldigheidMs = 86_400_000) {
  const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const algoritme = seq(oid("1.2.840.113549.1.1.11"), tlv(5));
  const subject = seq(tlv(0x31, seq(oid("2.5.4.3"), tlv(0x0c, Buffer.from(naam)))));
  const nu = Date.now();
  const serial = randomBytes(8);
  serial[0] &= 0x7f;
  const tbs = seq(
    tlv(0xa0, integer(Buffer.from([2]))),
    integer(serial),
    algoritme,
    subject,
    seq(utcTime(new Date(nu - 3600_000)), utcTime(new Date(nu + geldigheidMs))),
    subject,
    publicKey.export({ type: "spki", format: "der" }),
  );
  const handtekening = createSign("sha256").update(tbs).sign(privateKey);
  const der = seq(tbs, algoritme, tlv(3, Buffer.from([0]), handtekening));
  return { privateKey, certificaat: der.toString("base64") };
}
