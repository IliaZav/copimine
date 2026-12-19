# CopiMine platform 0.15.0 / production release note

- **Game:** Minecraft 26.4 / Fabric 0.20.1. Exact CopiMine 0.15.0+26.4 SHA-256: `09ace174ac0ec9e268a3f6fd80e872c5f1491bbba2cceefa769f68ffbfdc2574`.
- **Black R4:** 72 combined local regressions passed, plus separate PostgreSQL and quota checks. The production web update includes the separately owned CM audit and the public `/elections` page. The existing AR checkout and legacy CM shop remain working. This does not open real-money top-ups.
- **Movement monitor:** exact separate server-only JAR SHA-256 `525e91ada62cb372b8520bfd5dffd30c7e73a286328653c24bb85405e59a4d22`. Only its CopiMine dependency pin changed to 0.15.0+26.4; executable code and mixin configuration stayed byte-identical. The local benign-world fixture passed. The monitor is live in observe mode only and does not sanction players. It is not shipped with the public client.
- **HTTPS request limits:** only the six authentication forms, login, register, confirm, recover, reset and resend. No DDoS simulation or load tests were performed; these limits are not DDoS protection.
- **Still off:** strict game-IP registration policy, the 150-game-CM extra registration slot, automatic bans and real-money top-up.

See [the reproducibility pack](defense/compat-0150/) for the metadata-only build, exact hashes and local witness. This release note reflects deployment status at this milestone, not a deployment script. No host configuration, credentials or runtime JARs are stored here.
