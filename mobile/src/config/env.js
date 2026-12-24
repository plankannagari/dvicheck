// API base URL — the ONE place it is decided (Day 39).
//
// Values come from mobile/.env (git-ignored; template in .env.example). Expo inlines
// EXPO_PUBLIC_* at bundle time, so each one must be read as a literal
// `process.env.EXPO_PUBLIC_…` expression — never through a variable or destructuring.
// Restart Metro with `--clear` after editing .env.
//
//   EXPO_PUBLIC_API_URL_DEV   e.g. http://192.168.1.220:8080   (your Mac's LAN IP)
//   EXPO_PUBLIC_API_URL_PROD  e.g. https://dvicheck-production.up.railway.app
//   EXPO_PUBLIC_USE_PROD_API  'true' = a dev build talks to production
//
// Give the server ORIGIN (no /api) — API_BASE_URL appends it. A trailing "/" or "/api"
// in the env value is tolerated.

const DEV_URL = process.env.EXPO_PUBLIC_API_URL_DEV;
const PROD_URL = process.env.EXPO_PUBLIC_API_URL_PROD;
const USE_PROD_API = process.env.EXPO_PUBLIC_USE_PROD_API === 'true';

export const USING_PROD_API = !__DEV__ || USE_PROD_API;

function toApiBase(origin) {
  return `${String(origin).trim().replace(/\/+$/, '').replace(/\/api$/, '')}/api`;
}

function resolve() {
  const raw = USING_PROD_API ? PROD_URL : DEV_URL;
  const name = USING_PROD_API ? 'EXPO_PUBLIC_API_URL_PROD' : 'EXPO_PUBLIC_API_URL_DEV';

  if (!raw || !String(raw).trim()) {
    // Fail loudly at startup: a misconfigured build must never silently talk to nothing
    throw new Error(`[config] ${name} is not set — add it to mobile/.env (or the EAS build env) and rebuild.`);
  }
  // Anything that talks to production must be HTTPS — always in release builds,
  // and in dev builds that opted into the production API
  if (USING_PROD_API && !/^https:\/\//i.test(String(raw).trim())) {
    throw new Error(`[config] ${name} must start with https:// (got a non-HTTPS URL).`);
  }
  return toApiBase(raw);
}

// Ends in /api, e.g. https://dvicheck-production.up.railway.app/api
export const API_BASE_URL = resolve();
