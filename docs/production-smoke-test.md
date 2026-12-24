# Production smoke test — results log (Day 40)

- **Target:** production — `https://dvicheck-production.up.railway.app` (Railway, `prod` profile).
- **Who:** tests run against production using the **dedicated test user only** (`<TEST_PHONE>`, a Supabase test number). Never use a real customer account and never paste a real number, OTP, token or key into this file.
- **Cleanup:** all test data (the test user and everything that cascades from it: bills, line items, lists, pantry, alerts, coach notes, referrals) is removed by the cleanup script in step 11. Data held outside Postgres (Supabase auth user, RevenueCat customer, Mixpanel profile) is noted in that step.
- **How to fill in:** set **Result** to PASS / FAIL / SKIP. For a FAIL, add what happened in **Notes** (status code, log line — no secrets) and choose a **Severity**: **Blocker** (stops TestFlight), **Fix before TestFlight**, or **Later**.
- **Logs:** Railway → backend → Deploy Logs. Production logs INFO and above for `com.dvicheck`; DEBUG lines never appear.

| ID | Area | Test | Expected | Result (PASS/FAIL/SKIP) | Notes | Severity if FAIL (Blocker / Fix before TestFlight / Later) |
|---|---|---|---|---|---|---|
| **Step 3 — Backend script checks** | | | | | | |
| B-01 | Backend | `GET /actuator/health` (+ `/liveness`, `/readiness`) | 200 `{"status":"UP"}` | | | |
| B-02 | Backend | `GET /actuator/env`, `/actuator`, `/actuator/beans`, `/actuator/heapdump` without a token | 401 (not exposed, not permitted) | | | |
| B-03 | Backend | `GET /api/health` | 200 | | | |
| B-04 | Backend | `http://` request | 301 to `https://` | | | |
| B-05 | Backend | `GET /api/users/me`, `/api/admin/overview` without a token | 401 | | | |
| B-06 | Auth | `POST /api/auth/verify-otp` with `<TEST_PHONE>` and dev OTP `123456` | 400 (dev mode is off) | | | |
| B-07 | Auth | `POST /api/auth/send-otp` for `<TEST_PHONE>` | 200; log `OTP sent for phone ending in ****` | | | |
| B-08 | Auth | `POST /api/auth/verify-otp` with the test number's real code | 200 with access + refresh token; log `User authenticated:` | | | |
| B-09 | Auth | `GET /api/users/me` with the access token | 200 | | | |
| B-10 | Auth | `GET /api/users/me` with the **refresh** token | 401 | | | |
| B-11 | Auth | `POST /api/auth/refresh` with the refresh token | 200, new access token, rotated refresh token | | | |
| B-12 | Auth | `POST /api/auth/refresh` with an access token / garbage / blank | 401 / 401 / 400 | | | |
| B-13 | Backend | Dev endpoints `POST /api/dev/coach/run` etc. with a valid token | not found (dev controllers don't exist in prod) | | | |
| B-14 | Backend | Startup log | `profile is active: "prod"`, `app.auth.dev-mode=false`, `Production configuration check passed`, Flyway `up to date` (v16) | | | |
| B-15 | Backend | Response has no CORS `Access-Control-Allow-Origin` for a foreign origin | header absent | | | |
| **Step 4 — Scan pipeline** | | | | | | |
| S-01 | Scan | Clear grocery receipt (photo from the app) | 200; bill saved with line items + categories; logs `GeminiReceiptParser extracted N items` and `GeminiItemAnalyser: analysed N items` | | | |
| S-02 | Scan | Long / dense receipt photo **over 1 MB** | 200 (no 500); same log lines as S-01 | | | |
| S-03 | Scan | Upload over 10 MB | 400 "Image must be smaller than 10MB" | | | |
| S-04 | Scan | Non-image file (wrong content type) | 400 "File must be an image" | | | |
| S-05 | Scan | Photo with no text (e.g. a wall) | 400 "No text found — try a clearer photo of the receipt" | | | |
| S-06 | Scan | Utility bill | saved with type UTILITY (or editable afterwards) | | | |
| S-07 | Scan | Gemini fallback — check logs for any scan | **no** `GeminiReceiptParser falling back` / `GeminiItemAnalyser falling back` lines (a fallback still returns 200 with worse data) | | | |
| S-08 | Scan | Bill total vs. line items on a real receipt | total matches the receipt (known risk: total comes from the heuristic parser) | | | |
| S-09 | Scan | Scan time on mobile data | completes within the app's 30 s timeout | | | |
| S-10 | Scan | Free scan cap (`free-scan-limit`, 30/month) — optional, only if cheap to reach | 31st scan → 402 + paywall, no Vision/Gemini call logged | | | |
| S-11 | Scan | Offline capture → reconnect | queued, then synced; toast; bill appears in History | | | |
| **Step 5 — Mobile screen matrix** (release-style build pointed at production) | | | | | | |
| M-01 | Auth | Phone entry → OTP → onboarding (new user) | 3-slide onboarding, then Home | | | |
| M-02 | Auth | Existing user sign-in | goes straight to Home (no onboarding) | | | |
| M-03 | Auth | Stay signed in > 1 hour, keep using the app | no sign-out (silent refresh) | | | |
| M-04 | Home | Empty state, then after a scan | empty state → stats, recent bills, monthly card, trend chart | | | |
| M-05 | Scan | Camera + gallery, result screen | suggestions, savings pill, category labels, feedback thumbs | | | |
| M-06 | History | List, search, detail, long-press edit, share | all work; edit saves | | | |
| M-07 | Lists | Create list, add item, duplicate warning, toggle, delete | duplicate toast for an item bought in the last 10 days | | | |
| M-08 | Pantry | List after a scan | items from the scanned receipt | | | |
| M-09 | Insights | Weekly insights + narrative | data shown; narrative or fallback text | | | |
| M-10 | Profile | Household size, currency, budget save | saved; "Preferences saved" | | | |
| M-11 | Profile | Budget alerts card, PDF card, privacy switch, invite row (free user) | locked states shown correctly | | | |
| M-12 | Referral | Referral screen, copy/share code, redeem a code | code shown; redeem result message | | | |
| M-13 | Paywall | Opens from each entry point (trends, profile, budget alerts, PDF, coach) | paywall with packages | | | |
| M-14 | Errors | Airplane mode on a data screen | offline banner / retry, no crash | | | |
| M-15 | Sign out | Sign out from Profile | back to phone entry; signing in again works | | | |
| **Step 6 — Push** | | | | | | |
| P-01 | Push | Token registered after sign-in on a real device | `POST /api/users/me/push-token` 200; `users.push_token` set (not the placeholder) | | | |
| P-02 | Push | Budget alert: set a low budget, scan | notification on the device; log `Push notification sent, status=200` | | | |
| P-03 | Push | Tap the budget-alert notification (app running) | opens Insights | | | |
| P-04 | Push | Notifications turned off in Profile | **known gap:** budget alerts still push (record result) | | | |
| P-05 | Push | Tap a notification when the app is closed | **known gap:** app opens, no deep navigation (record result) | | | |
| **Step 7 — Scheduler** | | | | | | |
| J-01 | Scheduler | Coach job runs (temporarily set `APP_COACH_CRON` to a few minutes ahead, then remove it) | log `Weekly coach run week=…: users=… ai=… fallback=…` | | | |
| J-02 | Scheduler | Sunday reminder (temporarily set `APP_REMINDER_CRON`, then remove it) | log `Sending weekly insights reminder to N users` | | | |
| J-03 | Scheduler | Kill switches `APP_COACH_ENABLED=false` / `APP_REMINDER_ENABLED=false` | log "disabled … skipping"; remove the variables afterwards | | | |
| J-04 | Scheduler | Times are UTC | log timestamps end in `Z`; job fires at the UTC time | | | |
| **Step 8 — Pro / RevenueCat** | | | | | | |
| R-01 | RevenueCat | Webhook "Send test event" from the RevenueCat dashboard | 200; log shows the event ignored (test user id) — no error | | | |
| R-02 | RevenueCat | Webhook with the wrong secret | 401; log `invalid Authorization header` | | | |
| R-03 | RevenueCat | Sandbox purchase in the app | log `Subscription updated for user …`; `isPro` true after refresh | | | |
| R-04 | Pro | After purchase: PDF report, coach, custom budget alerts | 200 instead of 402 | | | |
| R-05 | Pro | Restore purchases | Pro restored | | | |
| R-06 | Pro | Free user hits a Pro feature | 402 → toast + paywall | | | |
| R-07 | RevenueCat | Sandbox events grant real Pro in production | **known gap** — record; switch webhook to Production-only before launch | | | |
| **Step 9 — Admin** | | | | | | |
| A-01 | Admin | Non-admin token on `/api/admin/overview` | 404 "Not found" | | | |
| A-02 | Admin | Make the test user admin by SQL, open `/admin/` and sign in | overview loads with aggregates only | | | |
| A-03 | Admin | Lookup by `<TEST_PHONE>` | shows last 4 digits only, no receipts/amounts | | | |
| A-04 | Admin | Grant bonus Pro (1 day, reason), then revoke | both work; both rows in the audit log | | | |
| A-05 | Admin | `/admin/` response headers | CSP, `Cache-Control: no-store`, `X-Robots-Tag: noindex` | | | |
| A-06 | Admin | Remove admin from the test user afterwards | `is_admin = FALSE` | | | |
| **Step 9 — Analytics** | | | | | | |
| N-01 | Analytics | Events arrive in the **prod** Mixpanel project from a release build | `app_opened`, `login_completed`, `screen_viewed`, `scan_succeeded` visible | | | |
| N-02 | Analytics | No personal data in event properties | no phone, amounts, store/item names, bill ids | | | |
| N-03 | Analytics | Privacy switch off | no further events | | | |
| **Step 10 — Resilience** | | | | | | |
| X-01 | Resilience | Redeploy while the app is open | brief errors at most; app recovers without sign-out | | | |
| X-02 | Resilience | Rollback drill: redeploy previous healthy deployment, then latest | health UP after each | | | |
| X-03 | Resilience | Weekly narrative after a redeploy | regenerates (in-memory cache cleared) or shows fallback | | | |
| X-04 | Resilience | Slow network during scan | either succeeds or shows a clear error; offline queue retries | | | |
| X-05 | Resilience | Memory after a day of use (Railway metrics) | stable, well under the container limit | | | |
| **Step 10 — Security** | | | | | | |
| Y-01 | Security | Another user's bill id (`GET /api/bills/{id}`) | 404/401, never the data | | | |
| Y-02 | Security | Another user's shopping list item (toggle/delete) | rejected | | | |
| Y-03 | Security | Expired / tampered access token | 401; app refreshes or signs out cleanly | | | |
| Y-04 | Security | `/actuator/**` other than health with a valid token | not exposed (currently 500 — **known gap**, record) | | | |
| Y-05 | Security | Webhook with **no** Authorization header | rejected (currently 500 — **known gap**, record) | | | |
| Y-06 | Security | `POST /api/users/sync` with any phone | **known gap** — record; remove endpoint (Day 49) | | | |
| Y-07 | Security | Logs contain no phone numbers, OTPs, tokens or keys | only last-4 / UUIDs | | | |
| Y-08 | Security | Repeated `send-otp` for the same number | Supabase rate limit kicks in (no app-level limit — **known gap**) | | | |
