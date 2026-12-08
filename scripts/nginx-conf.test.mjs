import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { shellPad } from "./lib/shell.mjs";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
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

test("de pagina's, de runtime-config en de assets dragen de beveiligingsheaders (add_header erft niet door)", () => {
  const eigen = locations.filter(({ body }) => body.includes("add_header"));
  assert.deepEqual(
    eigen.map((l) => l.selector).sort(),
    ["/", "= /config.js", "^~ /assets/"].sort(),
  );
  for (const { selector, body } of eigen) {
    assert.match(body, /add_header X-Content-Type-Options "nosniff" always;/, selector);
    assert.match(body, /add_header Referrer-Policy "[^"]+" always;/, selector);
    assert.match(body, /add_header Strict-Transport-Security \$hsts always;/, selector);
    assert.match(
      body,
      /add_header Permissions-Policy "accelerometer=\(\), camera=\(\), display-capture=\(\), geolocation=\(\), gyroscope=\(\), magnetometer=\(\), microphone=\(\), midi=\(\), payment=\(\), usb=\(\)" always;/,
      selector,
    );
  }
  assert.match(locations.find((l) => l.selector === "/").body, /add_header Content-Security-Policy "\$\{csp\}" always;/);
});

test("index.html en de runtime-config worden niet gecached: de nonce in de HTML hoort bij één respons en na een deploy hangt geen oude index.html", () => {
  assert.match(locations.find((l) => l.selector === "/").body, /add_header Cache-Control "no-store" always;/);
  assert.match(locations.find((l) => l.selector === "= /config.js").body, /add_header Cache-Control "no-store" always;/);
});

test("de gehashte assets-bundels blijven permanent gecached en vallen nooit terug op de SPA", () => {
  const assets = locations.find((l) => l.selector === "^~ /assets/");
  assert.ok(assets, "location ^~ /assets/ ontbreekt");
  assert.match(assets.body, /add_header Cache-Control "public, max-age=31536000, immutable" always;/);
  assert.match(assets.body, /root \/usr\/share\/nginx\/html;/);
  assert.match(assets.body, /try_files \$uri =404;/);
  assert.doesNotMatch(assets.body, /index\.html|sub_filter|proxy_pass/, "geen SPA-fallback, geen nonce-vervanging en geen proxy");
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
  join(dirname(fileURLToPath(import.meta.url)), "..", "backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/BffNamen.kt"),
  "utf8",
).match(/const val BACKCHANNEL_LOGOUT = "([^"]+)"/)[1];

// --- #812: het herkomst-IP van de burger bereikt de backend (login-limiet) ---

const realIpScript = join(dirname(fileURLToPath(import.meta.url)), "..", "frontend/packages/app/real-ip.sh");

/** Draait real-ip.sh met de gegeven lijst en geeft de status, stderr en de geschreven config (of null). */
function draaiRealIp(lijst) {
  const map = mkdtempSync(join(tmpdir(), "real-ip-"));
  try {
    const env = { ...process.env, NGINX_CONF_DIR: map };
    if (lijst === undefined) delete env.NL_PORTAL_FRONTEND_TRUSTED_PROXIES;
    else env.NL_PORTAL_FRONTEND_TRUSTED_PROXIES = lijst;
    const r = spawnSync(shellPad("sh"), [realIpScript], { env, encoding: "utf8" });
    const pad = join(map, "00-real-ip.conf");
    return { status: r.status, stderr: r.stderr, conf: existsSync(pad) ? readFileSync(pad, "utf8") : null };
  } finally {
    rmSync(map, { recursive: true, force: true });
  }
}

test("zonder vertrouwde proxy's schrijft real-ip.sh niets: het adres van de verbinding telt en X-Forwarded-For is niet te vervalsen", () => {
  for (const lijst of [undefined, "", " , "]) {
    const r = draaiRealIp(lijst);
    assert.equal(r.status, 0, String(lijst));
    assert.equal(r.conf, null, String(lijst));
  }
});

test("elke vertrouwde proxy wordt een set_real_ip_from en nginx leest de client rechts-naar-links uit X-Forwarded-For", () => {
  const r = draaiRealIp("10.0.0.0/8, 192.168.1.5,fd00::/16");
  assert.equal(r.status, 0, r.stderr);
  assert.deepEqual(r.conf.trim().split("\n"), [
    "set_real_ip_from 10.0.0.0/8;",
    "set_real_ip_from 192.168.1.5;",
    "set_real_ip_from fd00::/16;",
    "real_ip_header X-Forwarded-For;",
    "real_ip_recursive on;",
  ]);
});

test("real-ip.sh weigert te brede prefixen (onder /8 voor IPv4, onder /16 voor IPv6) en een prefix buiten het bereik", () => {
  for (const breed of ["0.0.0.0/0", "10.0.0.0/7", "128.0.0.0/1", "10.0.0.0/08x", "::/0", "fd00::/8", "fd00::/15", "10.0.0.0/33", "fd00::/129", "10.0.0.0/"]) {
    const r = draaiRealIp(breed);
    assert.notEqual(r.status, 0, breed);
    assert.equal(r.conf, null, breed);
  }
});

test("real-ip.sh accepteert de grenswaarden /8, /32, /16 en /128", () => {
  const r = draaiRealIp("10.0.0.0/8,192.168.1.5/32,fd00::/16,fd00::1/128");
  assert.equal(r.status, 0, r.stderr);
  assert.equal(r.conf.split("\n").filter((l) => l.startsWith("set_real_ip_from")).length, 4);
});

test("real-ip.sh globt niet: een * in de lijst wordt geweigerd en niet uitgebreid naar bestandsnamen", () => {
  const r = draaiRealIp("*");
  assert.notEqual(r.status, 0);
  assert.match(r.stderr, /Ongeldig adres in NL_PORTAL_FRONTEND_TRUSTED_PROXIES: */);
});

test("real-ip.sh weigert een waarde die nginx-config zou injecteren of elk adres zou vertrouwen", () => {
  for (const kwaad of ["10.0.0.0/8; return 200", "10.0.0.1\nset $x 1", "$remote_addr", "0.0.0.0/0", "::/0", "10.0.0.0/00", "::/000", "ingress.example"]) {
    const r = draaiRealIp(kwaad);
    assert.notEqual(r.status, 0, JSON.stringify(kwaad));
    assert.equal(r.conf, null, JSON.stringify(kwaad));
  }
});

test("de proxy-locations geven $remote_addr door als enige X-Forwarded-For: na real_ip is dat de burger, anders het adres van de verbinding", () => {
  for (const { selector, body } of proxied) {
    assert.match(body, /proxy_set_header X-Forwarded-For \$remote_addr;/, selector);
    assert.doesNotMatch(body, /\$proxy_add_x_forwarded_for/, `${selector}: een door de client gezette keten gaat niet door`);
  }
});

test("het image installeert real-ip.sh als 25-stap (na 20-envsubst-on-templates, vóór de eigen 40-stap) en kent de variabele met een lege standaard", () => {
  assert.match(dockerfile, /^COPY --chown=101:101 --chmod=\+x packages\/app\/real-ip\.sh \/docker-entrypoint\.d\/25-real-ip\.sh$/m);
  assert.match(dockerfile, /^ENV NL_PORTAL_FRONTEND_TRUSTED_PROXIES=""$/m);
});
