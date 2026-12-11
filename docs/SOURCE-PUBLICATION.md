# Source publication - 2026-12-11

This private repository contains the current F:\NetPlus source snapshot: Android application/resources/tests, Node backend/web frontend, SQL migrations, Supabase function/tests, branding, documentation and maintenance scripts.

The original README and AGENTS describe the 1.2.0 / versionCode 6 baseline. The supplied current app/build.gradle.kts defaults to 2.2.4 / versionCode 16. Publication preserves these existing source values, package identity and signing/release guards; it does not build, sign or distribute an APK.

Excluded intentionally: .env/local settings, private signing keys, APK/AAB files, delivery packages, archives, build outputs, dependencies, caches, logs, database backups and operational evidence inventories. These remain local. Retrieve production signing/configuration through the existing owner's secure process.

Validation in this publication session:
- Backend: npm test, 12 passed, 0 failed. Tests use synthetic fixtures.
- Supabase local PGlite suite: 4 test files passed, 4 failed. Existing failures reference missing supabase/tools/catalog-initial-draft-preview.sql, assistance-ingress.mjs and staging-only-google-test-allowlist.sql; assistance.local.test.mjs also expects a source-root environment variable not supplied by that invocation. No production connection was used.
- Android: the initial unit-test launch could not find JAVA_HOME. A retry using the existing JDK 21 and staging flag stalled during Gradle startup and was stopped before test results; Android validation is not confirmed.
- Git whitespace check reported existing whitespace warnings in supplied source/license files; application source was preserved.
- Staged text was scanned for private keys, common access tokens, JWTs, credential URLs and literal secrets. Matches reviewed were synthetic test fixtures, public/debug settings or runtime variables. No production credentials or signing keys are included.

No deployment, migration execution, production-account changes, financial transactions or paid-service setup was performed. Earlier operational reports retained in source describe historical observations and must not be treated as current acceptance evidence.
