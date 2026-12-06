import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { gitShellUitExecPath, shellPad } from "./shell.mjs";

test("buiten Windows is de shell gewoon de naam van PATH", () => {
  assert.equal(shellPad("bash", { platform: "linux", execPath: () => assert.fail("git niet nodig") }), "bash");
  assert.equal(shellPad("sh", { platform: "darwin", execPath: () => assert.fail("git niet nodig") }), "sh");
});

test("op Windows wordt bash die van Git, niet de WSL-relay uit System32", () => {
  const pad = shellPad("bash", {
    platform: "win32",
    execPath: () => "C:\\Program Files\\Git\\mingw64\\libexec\\git-core\n",
    bestaat: (p) => p === "C:/Program Files/Git/bin/bash.exe",
  });
  assert.equal(pad, "C:/Program Files/Git/bin/bash.exe");
});

test("gitShellUitExecPath werkt ook voor sh en een ARM-installatie, en geeft null zonder het bestand", () => {
  assert.equal(gitShellUitExecPath("sh", "D:/Git/clangarm64/libexec/git-core", () => true), "D:/Git/bin/sh.exe");
  assert.equal(gitShellUitExecPath("bash", "D:/Git/mingw64/libexec/git-core", () => false), null);
});

test("zonder Git for Windows valt het terug op de naam", () => {
  assert.equal(shellPad("bash", { platform: "win32", execPath: () => "", bestaat: () => false }), "bash");
});

for (const naam of ["bash", "sh"]) {
  test(`de opgeloste ${naam} start echt, ook als PATH geen Git Bash heeft`, () => {
    const r = spawnSync(shellPad(naam), ["-c", "echo ok"], { encoding: "utf8" });
    assert.equal(r.status, 0, `${r.error ?? ""}${r.stdout}${r.stderr}`);
    assert.equal(r.stdout.trim(), "ok");
  });
}
