# Net Plus maintenance
- Continue from this source, matching Android release 1.2.0 (versionCode 6). Preserve package ID, visual identity and the permanent production signer.
- Read README.md and app/build.gradle.kts first. Start with local tests and an isolated Staging project. Never point development tests at production.
- Do not display, copy into source or commit credentials, private signing keys, OAuth client secrets, customer data or recovery codes. Do not weaken RLS, manager MFA, release checks, or financial idempotency.
- Keep catalog visibility separate from purchase availability. Do not publish unverified prices or turn on payment methods or sales without authorization.
- Do not deploy migrations, change production accounts, publish an APK or add paid services without the owner's explicit authorization. Report tests run and what you could not verify.

## Owner decision recorded 2026-12-15
- TOTP enrollment and public publication of the TOTP-based 2.4.1/22 APK were stopped at the owner's request. Do not resume them automatically.
- The owner selected two independent static manager passwords and acknowledged this is not true MFA. The exact proposed policy exception and coordinated SQL/API/client/release changes are documented in docs/MANAGER-DUAL-PASSWORD-POLICY-20261215.fa.md. No exception to the current MFA guard has yet been formally recorded; do not fake MFA evidence or silently remove guards.
- Preserve all valid optimizations, customer access, financial records/idempotency and unrelated Novatech services. See docs/DELIVERY-20261215.fa.md for verified current state.
