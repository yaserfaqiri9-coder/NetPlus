# NetPlus recovery checkpoint

## 2026-12-15 — CLI access restored

- Workspace verified: `F:\NetPlus`.
- HEAD: `17f1cee` on `feature/hawala-web-parity-20261213`. Existing dual-password changes remain uncommitted and preserved; no reset, clean or revert performed.
- Initial Git command failed because the sandbox cannot read the user's `.gitconfig`. Read-only Git inspection succeeded with process-local `GIT_CONFIG_GLOBAL=NUL`, `GIT_CONFIG_NOSYSTEM=1`, `GIT_OPTIONAL_LOCKS=0`; no configuration file was changed.
- Prior verified evidence: 14 synthetic secondary-password checks; 15 synthetic financial integration groups; Staging APK 2.4.1/code 23. These predate the final IP-throttle edit.
- Last source edit: persistent secondary-password IP throttle added to `backend/sql/20261215-manager-secondary.sql` and `backend/src/manager-secondary.mjs`. It still requires targeted tests.
- Android prior validation log did not record successful completion of unit tests/lint. Preserve the existing APK and logs; complete only missing checks.
- Last live observation earlier in this conversation: production API revision `46fa03d3b67ad93f632eb6bc12a28873b86bba3c`; secondary-password schema absent; public APK 2.4.0/code 21, SHA256 `3039560beb9a68bc97c7f302963f296b88ed072a10b650e672579162e693d424`. Recheck before publication; this is not a fresh CLI observation.
- TOTP enrollment and APK 22 publication remain stopped. No real owner acceptance of the new two-password login has been recorded. Never manufacture release evidence.
- Next: inspect the persisted IP edit, extend/run its isolated Docker checks, finish Android code-23 validation, verify current server/distribution, then complete authorized release stages subject to actual owner acceptance, fresh verified backup and permanent signing checks.

Checkpoint rules: append a dated entry after each significant stage; retain prior entries and evidence. No secrets, account values, tokens or customer/financial data in this file.

## 2026-12-15 — persistent IP throttle verified

- Preserved and tested the interrupted SQL/API IP-throttle edit. Added focused coverage to `backend/test/manager-secondary-local.mjs`.
- `node --check` passed for the route and test harness.
- Isolated Docker test passed: **21 checks**. Evidence: `backend/build/optimization/manager-secondary-23.json`.
- Verified digest-only IP storage, shared-IP budget across accounts, DB-persistent IP/account limits after new API instance, expiry reset, atomic concurrent reservations, expired/replayed grants, honest AAL1, live server proof and customer/financial gates.
- Started only the existing labelled synthetic Docker lab; original volumes/lab preserved. Disposable schema-only test database was cleaned by its harness; production was not accessed by these tests.
- Android `ManagerPasswordFormTest`: **2 passed**, zero skipped/failures/errors; XML under `app/build/test-results/testDebugUnitTest/`. Lint still running at this checkpoint, so Android validation is not yet declared complete. Log: `build/secondary23-cli-android.log`.
- ADB sees the handset as `unauthorized`; no install, data clear, uninstall or account operation performed.
- Next: finish Lint; validate browser flow; recheck live server and APK before any release action. Owner's real two-password acceptance is still outstanding.

## 2026-12-15 — Android and browser validation completed

- Android scoped manager tests and `:app:lintDebug` completed: `BUILD SUCCESSFUL in 4m 20s`; no rerun needed after daemon restart. Log: `build/secondary23-cli-android.log`.
- Existing APK verified as package `com.aistudio.arianagame.k7m2px.staging`, version `2.4.1-staging`, code **23**. SHA256: `07b0a8caa1dce90b4939a4f10e57c206c7d5974d89c8405d429979446b18f1c9`. This is not a permanent-signer production artifact.
- Browser test identified a real keyboard bug: password inputs were outside the form. Moved fields into the form and made required fields explicit; Enter now submits normally.
- Browser rerun passed **7 checks** (synthetic mocked API, localhost only): rejected password clearing, keyboard submit, enrollment grant, confirmation mismatch, recovery, stale-session response and bootstrap fields. Evidence: `build/recovery/secondary23-browser.json`; screenshot alongside it. This is not real-owner/server end-to-end acceptance.
- Existing 15-group synthetic finance evidence is retained; no redundant finance/scale/image test rerun.
- After another daemon restart, verified that source edits and successful reports still exist; did not rerun completed work.
- Next: current read-only production/distribution inspection; complete release preparation. Production migration/enablement, real owner enrollment/login, fresh backup, permanent-signer release and exact-artifact upgrade acceptance remain uncompleted.

## 2026-12-15T15:22Z — live release state reconfirmed

- Fresh read-only server/public observation: API **2.4.1**, revision `46fa03d3b67ad93f632eb6bc12a28873b86bba3c`; service active/running. Secondary-policy table and secondary-password predicate are both absent.
- Public APK remains **2.4.0/code 21**, 20,942,925 bytes, SHA256 `3039560beb9a68bc97c7f302963f296b88ed072a10b650e672579162e693d424`; matches the preserved local official APK. No duplicate publication performed.
- APK22's manifest and permanent certificate reconfirmed locally; signer SHA256 `4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847`. Do not distribute APK22 as the new policy.
- Private release repository's latest 12 runs and 12 artifacts show v22 as the latest candidate; no v23/higher appeared in that inspected window. No CI workflow triggered or remote source changed.
- Saved read-only infrastructure snapshot: 223 services and 402 configuration hashes. Evidence: `build/recovery/secondary23-services-before.json`; preflight: `build/recovery/secondary23-live-preflight.json`.
- Current Backend unit suite: **36 passed**, no failed/skipped. Legacy TOTP tests exercise synthetic compatibility only; no real enrollment enabled.
- Final Android Lint: **0 errors/fatal, 90 warnings**. Validation manifest with source hashes: `build/recovery/secondary23-validation-manifest.json`.
- `git diff --check` passes with the existing Windows `core.autocrlf=true` interpretation. The initial check with user Git configuration disabled misclassified CRLF as whitespace; source files were not rewritten to address that tooling artifact.
- New-source secret-pattern scan: six new code paths checked, no private-key/token/credential-URI pattern flagged. Secrets and customer data have not been copied into source.
- Release is NOT complete: no production migration/account mutation, policy enforcement, signed code-23 artifact or public publish performed. Real owner acceptance/recent independent enrollment approval and fresh verified backup remain required. Handset was last observed unauthorized by ADB.

## 2026-12-15 — handoff ready; owner acceptance pending

- Recovery/delivery report saved: `docs/RECOVERY-SECONDARY-23-20261215.fa.md`. README and the historical code-22 delivery report now point to the current recovery status while retaining their historical content.
- Final changed/new-source scan covered **28 paths**; secret-pattern and Git diff checks passed. Source-path SHA256 manifest: `build/recovery/secondary23-source-checkpoint.json`. No commit/push was performed.
- All independent local validation described above is complete. Do not rerun successful unit, finance, IP, browser or Lint checks unless their relevant source changes or a new concern appears.
- Awaiting owner's response to readiness for private secondary-password setup and actual login acceptance. Do not request passwords/tokens in chat. USB authorization on the handset is also required for its update test.
- Next execution must first check current state. Then coordinate recent independent owner identity/enrollment approval, fresh verified JahanNet-only backup, controlled migration/API/web transition, actual owner login, guarded permanent-signer build (code >=23 and above any newly found candidate), exact-artifact upgrade acceptance, and only then public publication/hash verification.
- Do not claim completion or fabricate any pending evidence. No TOTP enrollment, production migration, account reset, financial write, public APK replacement or unrelated Novatech server/service change occurred during this CLI continuation.

## 2026-12-15 — owner present; private acceptance preparation started

- Owner explicitly requested the private secondary-password setup form and authorized online/APK23 publication after actual successful login. No passwords are to enter chat, logs or source.
- Rechecked live API/service/schema: still revision `46fa03d3b67ad93f632eb6bc12a28873b86bba3c`; secondary schema/method absent. No migration to repeat.
- Browser/Computer Use initialization failed with `Cannot read package config ... operation not permitted`; no browser form has been opened yet.
- Fresh independent owner challenge created at `build/recovery/owner-secondary23-challenge.json`. Owner was asked to place its public proof through their own independently authenticated SSH/Contabo Console session. Agent must not create that proof with its deployment access.
- Fresh non-destructive JahanNet-only backup/restore started using `ops/native/backup_secondary_23.py`. Completion is not yet asserted; inspect its receipt and running command before rerunning.
- Next: verify backup and independent proof, prepare scoped private enrollment/acceptance surface, then await the owner's personal form entry. Do not copy the expired TOTP approval or mark new identity/acceptance successful without evidence.

## 2026-12-15T15:35Z — fresh backup verified

- Fresh JahanNet-only backup passed a separate restore and exact digest comparison of **86 tables**; production DB writes: false.
- Backup: `/opt/netplus/native-private/before-secondary23-20261215T153543Z`; manifest SHA256 `f4533f0add88b44ff2c5f60ddb2f8dcf802be31c073f73d100a23804a95aaf73`.
- Private restore retained, not deleted: `jahan_private_restore_20261215_153543`, with connection limit zero. No previous backup/restore removed.
- Receipt: `build/recovery/backup-secondary23-20261215T153541Z.json`; also referenced by `backup-secondary23-latest.json`.
- Before any cutover, check backup age and financial digests again; a changed database is a stop condition, not permission to bypass verification.
- Independent owner proof is still pending. No new grant, production auth-policy enablement or public APK publication is claimed.

## 2026-12-15 — independent-proof gate inspected

- `ops/native/verify_secondary_owner_23.py` performed a read-only check. Result: `pending`, reason `independent_owner_proof_not_present`.
- The agent did not create the independent proof using its own deployment access. No grant was issued and no second password was set.
- The private setup form has **not** been opened; do not state otherwise on resume. Browser automation initialization failed, and the fresh independent enrollment prerequisite is not yet satisfied.
- Owner action pending: run the public challenge command already provided through their own independently authenticated SSH/Contabo Console, then report completion. The challenge expires at the timestamp in `owner-secondary23-challenge.json`; preserve old challenges if a successor is needed.
- Resume with one read-only proof check after the owner responds, not a backup or test rerun. If valid, continue the scoped private enrollment/real-login workflow; recheck backup freshness before any production change.
- `PROJECT-CHECKPOINT.md` records all completed stages. Production remains on its prior API and APK21; no TOTP resumed, no financial/customer/account reset, no unrelated service/configuration change.

## 2026-12-15 — switch independent proof to Samsung Contabo panel

- Owner's personal SSH is unavailable (`Permission denied (publickey)`). Do not change SSH keys/configuration, server passwords or shared services to work around it.
- Prior provider review was genuinely verified at `2026-12-15T13:10:54.615Z`, but scope was `manager-totp-recovery-only` and the existing verifier required age <600 seconds. Preserve it as history; do not relabel or refresh its timestamp for secondary-password enrollment.
- Samsung `SM-A025F` is now authorized over the existing USB ADB connection. The intended independent verification is a fresh, read-only observation of the authenticated official Contabo panel and its server response for the matching VPS.
- Reopening `https://my.contabo.com` on the phone and creating a temporary local USB browser-inspection forward; inspect `phone-secondary23-review-port.json` before any retry. No password/editable values or cookies are to be read/recorded.
- Current production policy, APK and other server systems remain unchanged. No TOTP or Google Authenticator setup is authorized.

## 2026-12-15 — private enrollment prepared; phone unlock pending

- Official Contabo tab exists over temporary USB forward (receipt `phone-secondary23-review-port.json`). Target server labels were observed, but this alone is not fresh authentication evidence.
- Initial inspector mistakenly included hidden password controls; corrected it to consider visible controls/text only, without reading any input value. Async fresh-response inspection then timed out while the phone was `mWakefulness=Dozing`. No verified provider receipt was issued.
- Owner was asked to unlock the phone, personally complete Contabo login/CAPTCHA if needed, display VPS `157.173.109.255` / `vmi2995128`, and keep the screen awake. Do not change any provider/server settings.
- `ops/native/inspect_provider_secondary_23.mjs` now captures only safe facts and a fresh authenticated GET response, with a bounded timeout. `verify_secondary_owner_23.py` accepts that new secondary-enrollment-scoped evidence only if all HTTPS/server-match checks pass and age is <600 seconds; it does not reuse/relabel the old TOTP receipt.
- Prepared `manager-private-setup.html`/`.mjs`: username + primary password, grant-protected personal secondary enrollment, then logout and a real second login with both passwords. Credentials/sessions stay in page memory, not browser storage. Nothing is deployed yet.
- Added a limited `managerSecondaryEnrollment` server mode to allow private enrollment without switching the public policy before owner acceptance. It preserves the legacy primary-password-change handler until the final approved transition. This is not TOTP enrollment/activation.
- Focused synthetic enrollment-only integration: **21 passed**, public policy preserved; **36 backend unit tests passed**; private-page browser flow: **6 passed**, with mocked localhost-only API. Android source was not changed; its successful tests/Lint were not repeated.
- New source hashes/evidence: `build/recovery/private-secondary23-validation.json`. Public policy/website, accounts, financial data, shared server settings and APK download remain unchanged.
- Next: after the phone is awake, obtain and verify fresh provider evidence; then continue scoped migration/private grant/form opening. Do not refresh backup, issue a grant or run cutover until checking actual evidence/freshness first.

## 2026-12-15T15:58Z — fresh Contabo owner proof observed

- Authenticated visible Samsung Chrome panel at official `https://my.contabo.com` showed the exact target VPS. A fresh HTTPS response from `https://api.contabo.com/v1/compute/instances` returned HTTP 200 and matched both target IP and hostname.
- New evidence scope is `manager-secondary-enrollment-only`, method `dual-static-password-v2`; receipt `provider-secondary23-latest.json` references the timestamped receipt. Credentials/cookies/raw provider data were not recorded and no provider settings were changed.
- Two official tabs were present; inspection selected only the visible tab. The authenticated API response (not the SPA HTML shell or stale DOM alone) supplied fresh proof.
- Next: verify this proof with the server clock (<600s), recheck fresh backup/financial baseline, execute only scoped additive migration/private-enrollment activation, issue one owner-bound grant and open the private form. Public dual-password enforcement/APK publication still waits for actual subsequent owner login.
