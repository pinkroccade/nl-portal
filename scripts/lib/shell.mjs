// Welke bash of sh een script of test start (#970). Onder Windows staat buiten een Git Bash-shell meestal alleen
// Git\cmd op PATH: `sh` is dan onvindbaar en `bash` komt uit bij C:\Windows\System32\bash.exe, de WSL-relay, die
// zonder distributie faalt met `execvpe(/bin/bash) failed`. Daarom lossen we de shell op vanuit git zelf:
// `git --exec-path` geeft <git>/<mingw64|clangarm64>/libexec/git-core, en de launchers in <git>/bin zetten ook
// usr/bin vooraan op PATH, zodat `#!/usr/bin/env bash` in geneste scripts dezelfde shell vindt.
import { execFileSync } from "node:child_process";
import { existsSync } from "node:fs";
import { posix } from "node:path";

/** De shell `naam` (bash of sh) van Git for Windows bij een `git --exec-path`, of null als die er niet staat. */
export function gitShellUitExecPath(naam, execPath, bestaat = existsSync) {
  const schoon = execPath.trim().replaceAll("\\", "/");
  if (!schoon) return null;
  const pad = posix.join(schoon, "..", "..", "..", "bin", `${naam}.exe`);
  return bestaat(pad) ? pad : null;
}

function gitExecPath() {
  try {
    return execFileSync("git", ["--exec-path"], { encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] });
  } catch {
    return "";
  }
}

/** Het programma om `naam` (bash of sh) mee te starten: onder Windows die van Git for Windows, anders `naam` van PATH. */
export function shellPad(naam, { platform = process.platform, execPath = gitExecPath, bestaat = existsSync } = {}) {
  if (platform !== "win32") return naam;
  return gitShellUitExecPath(naam, execPath(), bestaat) ?? naam;
}
