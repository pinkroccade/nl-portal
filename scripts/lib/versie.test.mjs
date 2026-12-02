import { test } from "node:test";
import assert from "node:assert/strict";
import { hoogsteVersieTag, volgendeVersie } from "./versie.mjs";

const feat = { type: "feat", breaking: false };
const fix = { type: "fix", breaking: false };
const docs = { type: "docs", breaking: false };
const breaking = { type: "fix", breaking: true };

test("hoogsteVersieTag kiest de hoogste x.y.z numeriek en negeert andere tags", () => {
  const tags = ["0.9.0", "0.10.0", "chart-nl-portal-0.3.0", "1.0.0-rc1", "v2.0.0", "0.2.5"];
  assert.equal(hoogsteVersieTag(tags), "0.10.0");
});

test("hoogsteVersieTag geeft null zonder versietags", () => {
  assert.equal(hoogsteVersieTag(["chart-nl-portal-0.3.0"]), null);
  assert.equal(hoogsteVersieTag([]), null);
});

test("feat geeft een minor, fix een patch, breaking een major", () => {
  assert.deepEqual(volgendeVersie("1.2.3", [feat, fix]), { bump: "minor", versie: "1.3.0" });
  assert.deepEqual(volgendeVersie("1.2.3", [fix, docs]), { bump: "patch", versie: "1.2.4" });
  assert.deepEqual(volgendeVersie("1.2.3", [fix, breaking, feat]), { bump: "major", versie: "2.0.0" });
});

test("zonder vorige tag begint de telling bij 0.0.0 en geldt de regel voor major 0", () => {
  assert.deepEqual(volgendeVersie(null, [feat]), { bump: "patch", versie: "0.0.1" });
  assert.deepEqual(volgendeVersie(null, [fix]), { bump: "patch", versie: "0.0.1" });
  assert.deepEqual(volgendeVersie(null, [breaking]), { bump: "minor", versie: "0.1.0" });
});

test("onder 1.0: breaking geeft een minor, feat een patch, fix en overig een patch", () => {
  assert.deepEqual(volgendeVersie("0.1.1", [fix, breaking, feat]), { bump: "minor", versie: "0.2.0" });
  assert.deepEqual(volgendeVersie("0.1.1", [fix, feat]), { bump: "patch", versie: "0.1.2" });
  assert.deepEqual(volgendeVersie("0.1.1", [fix]), { bump: "patch", versie: "0.1.2" });
  assert.deepEqual(volgendeVersie("0.1.1", [docs]), { bump: "none", versie: "0.1.2" });
});

test("onder 1.0 geeft een breaking change nooit automatisch 1.0.0", () => {
  assert.equal(volgendeVersie("0.99.9", [breaking]).versie, "0.100.0");
  assert.equal(volgendeVersie("0.0.9", [breaking]).versie, "0.1.0");
});

test("vanaf 1.0 geldt zuivere SemVer", () => {
  assert.deepEqual(volgendeVersie("1.0.0", [breaking]), { bump: "major", versie: "2.0.0" });
  assert.deepEqual(volgendeVersie("1.0.0", [feat]), { bump: "minor", versie: "1.1.0" });
  assert.deepEqual(volgendeVersie("1.0.0", [fix]), { bump: "patch", versie: "1.0.1" });
});

test("zonder releasebare commits is de bump none en is de versie de volgende patch (kandidaat voor een build)", () => {
  assert.deepEqual(volgendeVersie("1.2.3", [docs]), { bump: "none", versie: "1.2.4" });
  assert.deepEqual(volgendeVersie("1.2.3", []), { bump: "none", versie: "1.2.4" });
});
