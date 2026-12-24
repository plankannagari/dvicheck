// Railway Infrastructure as Code (Day 39).
//
// NOT railway.toml: Railway's docs (checked 2026-11-27) say Config as Code is deprecated,
// "New services cannot opt into Config as Code", and existing files stop being read on
// 2026-12-01. This file uses ONLY keys listed in docs.railway.com/infrastructure-as-code/reference.
//
// Not expressible here (not in that reference) — set in the Railway dashboard instead:
//   - Restart policy: On Failure, max 5 retries
//   - Builder: Railway uses the Dockerfile automatically when one exists in the root
//     directory (backend/Dockerfile)
//   - Variables: SPRING_PROFILES_ACTIVE=prod, PG* (reference the Postgres service), secrets
//
// ALWAYS run `railway config plan` and read it before `railway config apply`.
import { defineRailway, github, project, service } from "railway/iac";

export default defineRailway(() => {
  const backend = service("dvicheck-backend", {
    source: github("plankannagari/dvicheck", { branch: "main", rootDirectory: "backend" }),
    healthcheck: "/actuator/health",
    healthcheckTimeout: 120,
    // ONE replica: the weekly coach + Sunday reminder @Scheduled jobs have no distributed lock
    replicas: 1,
  });

  return project("dvicheck", {
    resources: [backend],
  });
});
