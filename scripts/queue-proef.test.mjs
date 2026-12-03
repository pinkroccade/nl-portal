import { test } from "node:test";
import assert from "node:assert/strict";
import { readdirSync } from "node:fs";
import { fileURLToPath } from "node:url";

// TIJDELIJK (proef merge queue, ADR 0027): bootst #744/#745 na. Elke PR voegt één markering toe en is alleen groen;
// samen zijn het er twee en faalt deze test. Verwijderen na de proef, samen met scripts/queue-proef/.
test("hooguit één proefmarkering tegelijk", () => {
  const map = fileURLToPath(new URL("./queue-proef/", import.meta.url));
  const markeringen = readdirSync(map).filter((f) => f.endsWith(".txt"));
  assert.ok(markeringen.length <= 1, `meer dan één markering: ${markeringen.join(", ")}`);
});
