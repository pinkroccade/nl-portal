export interface PerfConfig {
  /** Adres waarop k6 de backend bereikt (niet per se het publieke adres van de tenant). */
  backendUrl: string;
  graphqlUrl: string;
  /** Publieke host (met poort) van de tenant, zoals de browser hem gebruikt: bepaalt de tenant en de redirect-URI. */
  host: string;
  /** OIN van de tenant achter `host`. */
  oin: string;
  username: string;
  password: string;
}

type Env = Record<string, string | undefined>;

const zonderSlashAchteraan = (url: string) => url.replace(/\/+$/, "");

function verplicht(env: Env, naam: string): string {
  const waarde = env[naam];
  if (!waarde) {
    throw new Error(`Omgevingsvariabele ${naam} is verplicht (zie performance/README.md)`);
  }
  return waarde;
}

/**
 * Leest de perf-configuratie uit de omgeving; zonder opgave geldt de lokale compose-stack met tenant De Bosrand.
 * k6 praat met de backend op `PERF_BACKEND_URL` en stuurt de publieke host van de tenant mee als `Host`-header:
 * de BFF leidt daar de tenant en de redirect-URI van de login uit af (ADR 0022).
 */
export function loadConfig(env: Env): PerfConfig {
  const backend = zonderSlashAchteraan(env.PERF_BACKEND_URL ?? "http://localhost:8080");

  return {
    backendUrl: backend,
    graphqlUrl: `${backend}/graphql`,
    host: env.PERF_TENANT_HOST ?? "debosrand.localhost:3000",
    oin: env.PERF_TENANT_OIN ?? "00000099000000000001",
    username: verplicht(env, "PERF_USERNAME"),
    password: verplicht(env, "PERF_PASSWORD"),
  };
}
export interface UserPool {
  prefix: string;
  aantal: number;
  password: string;
}

/** De gebruikers uit `mise run perf:seed` (burger-001..): elke VU krijgt er een, zodat niet alle VU's één gebruiker delen. */
export function loadUserPool(env: Env): UserPool {
  const aantal = Number(env.PERF_USERS ?? "10");
  if (!Number.isInteger(aantal) || aantal < 1) {
    throw new Error(`PERF_USERS moet een geheel getal van minimaal 1 zijn, kreeg ${env.PERF_USERS}`);
  }
  return { prefix: env.PERF_USERNAME_PREFIX ?? "burger-", aantal, password: verplicht(env, "PERF_PASSWORD") };
}

/** Gebruiker voor VU `vu` (1-gebaseerd); bij meer VU's dan gebruikers wordt rondgewisseld. */
export function gebruikerVoorVu(pool: UserPool, vu: number): { username: string; password: string } {
  const nummer = ((vu - 1) % pool.aantal) + 1;
  return { username: `${pool.prefix}${String(nummer).padStart(3, "0")}`, password: pool.password };
}

/** Configuratie voor de journeys: endpoints en client zoals `loadConfig`, de gebruiker komt per VU uit de pool. */
export function loadJourneyConfig(env: Env): { config: PerfConfig; pool: UserPool } {
  const pool = loadUserPool(env);
  return { config: loadConfig({ ...env, PERF_USERNAME: "per-vu", PERF_PASSWORD: pool.password }), pool };
}
