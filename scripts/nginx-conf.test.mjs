import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

const conf = readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "frontend/packages/app/conf/nginx.conf"), "utf8");

/** De locations met hun inhoud (de config heeft geen geneste blokken in een location). */
const locations = [...conf.matchAll(/^ {4}location ([^{]+?) \{\r?\n([\s\S]*?)^ {4}\}/gm)].map(([, selector, body]) => ({ selector, body }));
const proxied = locations.filter(({ body }) => body.includes("proxy_pass"));
const csp = conf.match(/set \$csp "([^"]+)"/)[1];

test("de proxy-locations zijn geankerd en er zijn er drie", () => {
  assert.deepEqual(
    proxied.map((l) => l.selector),
    ["= /graphql", "^~ /api/", "~ ^/(oauth2|login|logout)(/|$)"],
  );
});

test("elke proxy-location overschrijft de door de client gezette doorstuurheaders", () => {
  for (const { selector, body } of proxied) {
    assert.match(body, /proxy_set_header Host \$http_host;/, selector);
    assert.match(body, /proxy_set_header X-Forwarded-Host \$http_host;/, selector);
    assert.match(body, /proxy_set_header Forwarded "";/, selector);
    assert.match(body, /proxy_set_header X-Forwarded-For \$remote_addr;/, selector);
  }
});

test("de CSP sluit frames, plug-ins, base-injectie en data: in default-src uit", () => {
  assert.match(csp, /(^|; )default-src 'self'(;|$)/);
  assert.doesNotMatch(csp.match(/default-src [^;]*/)[0], /data:/);
  for (const regel of ["object-src 'none'", "base-uri 'self'", "frame-ancestors 'none'", "connect-src 'self'"]) assert.ok(csp.includes(regel), regel);
});

test("de pagina's en de runtime-config dragen de beveiligingsheaders (add_header erft niet door)", () => {
  const eigen = locations.filter(({ body }) => body.includes("add_header"));
  assert.ok(eigen.length >= 2);
  for (const { selector, body } of eigen) {
    assert.match(body, /add_header X-Content-Type-Options "nosniff" always;/, selector);
    assert.match(body, /add_header Referrer-Policy "[^"]+" always;/, selector);
    assert.match(body, /add_header Strict-Transport-Security \$hsts always;/, selector);
  }
  assert.match(locations.find((l) => l.selector === "/").body, /add_header Content-Security-Policy "\$\{csp\}" always;/);
});

test("HSTS staat alleen aan als de ingress https meldt", () => {
  assert.match(conf, /map \$http_x_forwarded_proto \$hsts \{\s+default "";\s+https "max-age=\d+; includeSubDomains";/);
});

const dockerfile = readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "frontend/Dockerfile"), "utf8");

test("het doeladres van de proxy is configureerbaar en staat standaard op de sidecar-backend", () => {
  for (const { selector, body } of proxied) {
    assert.match(body, /proxy_pass http:\/\/\$\{NL_PORTAL_BACKEND_UPSTREAM\};/, selector);
  }
  assert.doesNotMatch(conf, /localhost:8080/);
  assert.match(dockerfile, /^ENV NL_PORTAL_BACKEND_UPSTREAM=localhost:8080$/m);
});

const mainConf = readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "frontend/packages/app/conf/nginx-main.conf"), "utf8");
/** De config zonder commentaarregels, zodat een woord in een uitleg niet als directive telt. */
const zonderCommentaar = (tekst) => tekst.replace(/^\s*#.*$/gm, "");
const directives = zonderCommentaar(conf) + zonderCommentaar(mainConf);

test("de proxy-locations laten alleen gangbare methoden door (TRACE bereikt de backend niet; ASVS 13.4.4)", () => {
  for (const { selector, body } of proxied) {
    const methoden = body.match(/limit_except ([A-Z ]+) \{ deny all; \}/);
    assert.ok(methoden, `${selector} mist limit_except`);
    assert.ok(!/TRACE|CONNECT/.test(methoden[1]), selector);
  }
});

test("de hoofdconfiguratie verbergt de versie, draait zonder root en schrijft alleen naar /tmp (ASVS 13.4.6, readOnlyRootFilesystem)", () => {
  const m = zonderCommentaar(mainConf);
  assert.match(m, /^\s*server_tokens off;/m);
  assert.match(m, /^\s*pid\s+\/tmp\/nginx\.pid;/m);
  assert.doesNotMatch(m, /^\s*user\s/m);
  for (const naam of ["client_body_temp_path", "proxy_temp_path", "fastcgi_temp_path", "uwsgi_temp_path", "scgi_temp_path"]) {
    assert.match(m, new RegExp(String.raw`^\s*${naam}\s+/tmp/`, "m"), naam);
  }
  assert.match(m, /^\s*client_max_body_size\s+\d+m;/m);
  assert.match(m, /^\s*include \/etc\/nginx\/conf\.d\/\*\.conf;/m);
});

test("geen debug-, status- of listing-endpoints en geen protocollen buiten HTTP/1.1 (ASVS 13.4.2, 13.4.3, 13.4.5; least functionality)", () => {
  for (const verboden of [/stub_status/, /autoindex\s+on/, /error_log\s+\S+\s+debug/, /\bhttp2\b/, /\bhttp3\b/, /\bquic\b/, /^\s*mail\s*\{/m, /^\s*stream\s*\{/m, /^\s*resolver\s/m, /load_module/]) {
    assert.doesNotMatch(directives, verboden, String(verboden));
  }
  for (const [, poort] of directives.matchAll(/^\s*listen\s+(\d+)/gm)) assert.ok(Number(poort) >= 1024, `poort ${poort} vereist root`);
});

test("het frontend-image bouwt op het officiële nginx-image op digest en draait als numerieke gebruiker 101", () => {
  assert.match(dockerfile, /^FROM nginx:\d+\.\d*[02468]\.\d+-alpine[\d.]+-slim@sha256:[0-9a-f]{64} AS image$/m);
  assert.doesNotMatch(dockerfile, /nginxinc/);
  const gebruikers = [...dockerfile.matchAll(/^USER (\S+)$/gm)].map(([, u]) => u);
  assert.equal(gebruikers.at(-1), "101");
  assert.match(dockerfile, /^CMD \["nginx", "-g", "daemon off;"\]$/m);
});

// --- T24 (#523): CSP passend bij de BFF ---

test("de CSP past bij de BFF: alles same-origin, geen localhost, geen wildcard en geen onveilige uitzonderingen", () => {
  const richtlijnen = Object.fromEntries(csp.split(";").map((r) => r.trim().split(/\s+/)).map(([naam, ...waarden]) => [naam, waarden]));
  assert.deepEqual(richtlijnen["connect-src"], ["'self'"], "de SPA praat alleen met de eigen origin (de BFF), nooit met een IdP of API");
  assert.deepEqual(richtlijnen["frame-ancestors"], ["'none'"]);
  assert.deepEqual(richtlijnen["base-uri"], ["'self'"]);
  assert.deepEqual(richtlijnen["object-src"], ["'none'"]);
  assert.doesNotMatch(csp, /localhost|127\.0\.0\.1|\*|unsafe-inline|unsafe-eval|https?:/);
  assert.ok(!("frame-src" in richtlijnen) && !("child-src" in richtlijnen), "geen frames: ook niet voor de IdP (de login is een redirect, geen iframe, en geen stille herlogin)");
});

test("het back-channel-logoutpad van de backend bereikt de backend: POST op /api/ is toegestaan", () => {
  const api = proxied.find((l) => l.selector === "^~ /api/");
  const toegestaan = api.body.match(/limit_except ([A-Z ]+) \{ deny all; \}/)[1].split(" ");
  assert.ok(toegestaan.includes("POST"));
  assert.ok(BACKCHANNEL_LOGOUT.startsWith("/api/"), "het pad valt onder de /api/-location");
});

const BACKCHANNEL_LOGOUT = readFileSync(
  join(dirname(fileURLToPath(import.meta.url)), "..", "backend/zgw/common-ground-authentication/src/main/kotlin/nl/nlportal/commonground/authentication/bff/BffNamen.kt"),
  "utf8",
).match(/const val BACKCHANNEL_LOGOUT = "([^"]+)"/)[1];
