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

## 2026-12-15 — private activation health gate stopped and reverted only API override

- Reviewed source committed locally as `7f0786461c35ad97f28f8b0e3a1cffe6ae03e414`; no source push performed.
- The additive secondary-policy migration was applied once with enforcement false. Existing protected data matched the verified backup; no credential/grant issuance is claimed.
- Private activation health check did not reach the candidate revision. The script restored the previous API configuration by retaining the failed override in the backup directory and restarting only `jahannet-api.service`.
- Investigate drop-in ordering: the new `zz-secondary23-private.conf` sorts before the existing `zz-v241-source.conf`, so the previous ExecStart may have overridden it. Do not repeat backup, migration, archive upload, or tests; inspect actual state and resume only the missing activation step.
- Do not mark the private form open or public policy changed. Nginx/general web/APK and unrelated services were not altered.

## 2026-12-15 — private enrollment activation completed without repeating migration

- Resumed only the API override using `zzzz-secondary23-private.conf`, which correctly sorts after the existing source override. No repeat migration, archive upload, backup or test run.
- Private candidate source revision: `7f0786461c35ad97f28f8b0e3a1cffe6ae03e414`; receipt `build/recovery/secondary23-private-activation.json`.
- API health and exact private asset hashes passed. Protected tables match the backup; Nginx bytes unchanged; only `jahannet-api.service` restarted.
- Public policy remains its prior value during the private transition; `enforce_secondary=false`. No primary password/factor/account reset, no general web/app replacement and no APK publication.
- HTTPS private form is available at `https://netplus.novatechsoft.com/manager-private-setup.html`. Availability is verified; opening on the phone and owner enrollment are separate next steps.
- Next: issue one owner-bound grant using the still-fresh provider proof and backup, open the form on Samsung, let the owner enter credentials personally, then verify subsequent normal two-password login before final enforcement/publication.

## 2026-12-15T16:05Z — owner enrollment grant issued

- One account-bound, single-use enrollment grant issued after fresh authenticated Contabo verification and exact live API database/backup checks. Receipt: `build/recovery/owner-secondary23-grant.json`.
- Grant lifetime is 15 minutes from `2026-12-15T16:04:59.181960Z`; the token remains only in the private server file. It was not printed, copied into source or sent in chat.
- Protected data unchanged; primary password unchanged; no factors reset. Do not issue a replacement without inspecting consumption/expiry and fresh independent approval.
- Opening the verified HTTPS private form on Samsung. Owner must enter username/primary password and personally choose/submit the independent secondary password. Subsequent logout/normal login is required before public policy enforcement and official publication.

## 2026-12-15 — private form handoff requested

- Android VIEW intent was sent for the exact HTTPS private-form URL. Subsequent inspection did not yet find that path in Chrome; the phone had returned to `Dozing`. Screen was woken with KEYCODE_WAKEUP only; no lock was bypassed.
- Owner received the verified first-party form link and was asked to personally enter username/primary password, then report that the secondary-password step is visible. Do not claim successful opening/enrollment yet.
- `ops/native/fill_secondary_grant_23.mjs` is ready to deliver the grant through a private pipe into only the exact HTTPS grant field. It does not read personal password values, print the token or submit the password form. Initial inspection returned `single_private_form_not_open`; no token was fetched/injected.
- Grant expires 15 minutes after its recorded issuance. Inspect actual enrollment/grant state before reissuing. If expired unused, fresh independent proof is required for a replacement; never silently bypass it.
- Next: owner opens/unlocks the private form; prepare the grant field, let the owner personally set/submit the secondary password, then require logout plus subsequent normal two-password login and verify real server audit/proof. Public enforcement and APK release remain pending.

## 2026-12-15T16:09Z — other-server protection verified; manual form entry pending

- Post-activation infrastructure comparison passed: same boot, zero changed other services, zero new failures, Nginx unchanged. The only configuration difference is the intended JahanNet API private-enrollment drop-in. Evidence: `secondary23-private-services-after.json`.
- Private-form HTTPS assets are verified on the server. Phone intent did not yield an inspectable private-form tab while the device slept; Chrome Android also rejected DevTools new-tab creation. Do not equate server availability with owner form submission.
- Owner has the exact first-party HTTPS form link and was asked to open it personally and enter username/primary password. No personal password was read, stored, supplied by the agent or reset.
- One existing grant remains the current authorization (issued 16:04:59Z; 15-minute lifetime). No duplicate grant or replacement was issued. Inspect stage/expiry before resuming; never reuse an expired token.
- Public policy enforcement, general online UI publication, permanent-signer APK23 build, exact-artifact upgrade acceptance and APK download replacement are still pending actual owner enrollment plus subsequent two-password login.

## 2026-12-15T16:23Z — private grant securely inserted; owner submits password next

- Owner reported the secondary-password step and private grant field visible. The previous grant was expired; helper refused it before retrieving/inserting the token.
- Read-only DB check confirmed owner not enrolled, exactly one unused expired grant and no active unused grant. No existing secondary credential was overwritten.
- Refreshed authenticated official Contabo server-response proof through already-observed tab 18 in the background, preserving the visible private form. Receipt at `provider-secondary23-latest.json`, verified `2026-12-15T16:22:56.488Z`; server-clock verification passed. No provider settings, passwords or cookies read/recorded.
- Issued a replacement only after server-side validation that the exact prior grant was expired and unused. Previous local/root receipts retained; old authorization revoked by the scoped issuer. New issuance: `2026-12-15T16:23:39.486325Z`, lifetime 15 minutes. Current receipt: `owner-secondary23-grant.json` and timestamped history alongside it.
- At `2026-12-15T16:23:47.169Z`, private pipe delivery into the exact HTTPS grant field succeeded. Evidence: `secondary23-grant-field.json`. Token not printed or copied into source/chat; personal passwords not read; form not submitted.
- Owner must now personally choose/confirm/submit their independent secondary password, then use logout and a subsequent ordinary username/primary/secondary login. No public-policy enforcement or publication before actual successful server proof and owner acceptance.
- Protected data remains unchanged by issuance; primary password/factors unchanged. Other systems/settings untouched. On resume, inspect consumption/enrollment/login first; do not renew or reinsert automatically.

## 2026-12-15T16:30Z — actual login verified; private dashboard navigation defect diagnosed

- Owner reported no dashboard after entering both passwords. Read-only DB confirmed one secondary credential enrollment, one subsequent normal `secondary_login_verified` event and one live version-matching secondary session. No password hash/token was retrieved.
- Browser safe diagnostics confirmed all relevant auth/status/enroll/verify requests returned 200, the success notice was visible, but there was no dashboard shell and `window.startPortal` was absent. Only generic error source metadata was captured, not raw console messages/form/session values.
- Server-side checks under the actual live session's claims returned `public.is_admin()=true` and `jahan_hawala_is_manager()=true`. Evidence: `secondary23-real-login-before-dashboard-fix.json`.
- Root cause is the private form implementation: successful login only displayed a confirmation notice and never loaded/navigated to the real dashboard. This is a client navigation defect, not incorrect passwords or missing enrollment.
- Local correction started: private page now reuses the real complete application shell; shared app loader selects a scoped private copy of the real portal module and restricts this route to the owner. Public root files are not yet published. No credential, grant, auth-policy or server-service change is needed for this correction.
- Next: targeted browser regression test (primary-only/wrong secondary denied, valid secondary shows real dashboard; owner isolation; no password/session logging), then publish only private UI assets with retained originals and Nginx/API untouched. Ask owner to retry login. Final web/APK publication remains held until actual dashboard entry is verified.

## 2026-12-15T16:35Z — private dashboard navigation repaired; owner retest required

- Local commit `9610ddb7ace71b24a1c7eefbfa0a76ce2777f78a` replaces the standalone confirmation-only private page with the actual application shell and shared real dashboard renderer. Scoped private app loading remains owner-only; credentials and sessions remain in memory.
- Targeted browser regression passed **7 checks** with synthetic localhost-only API: primary-only denial, wrong-secondary denial, real dashboard render after valid proof, owner isolation, no token/password persistence, and server denial not treated as dashboard success. Evidence: `private-dashboard23-browser.json`.
- Published only `manager-private-setup.html`, `manager-private-app.js` and `manager-private-portal.mjs`. These are scoped private aliases/copies of the shared application code; public root `index.html`/`app.js`/`portal.js` were verified unchanged.
- Old private HTML and exact reviewed inputs retained at `/opt/netplus/native-private/private-dashboard-fix23-20261215T163507Z`; no account/credential/financial writes, no API or Nginx restart/configuration change. API revision/PID/start timestamp unchanged. Receipt: `private-dashboard-fix23-latest.json`.
- Retest URL (cache-busted, no secret): `https://netplus.novatechsoft.com/manager-private-setup.html?privateFix=20261215T163507Z`.
- Owner's secondary password is already enrolled and subsequent two-password authentication was server-verified. Do not re-enroll, reset passwords or issue another grant. Owner should use existing username, primary password and secondary password for this retest.
- Current open page may still be the old confirmation-only document; do not infer acceptance from it. Owner must open the retest URL and reach the real dashboard. Inspect only safe UI state/API status and SQL proof afterward; no personal password/session-value capture.
- Final general web and signed APK publication remain explicitly stopped pending actual dashboard acceptance, per the owner's latest instruction.

## 2026-12-15T16:45Z — owner accepted dashboard; final release authorized

- Owner explicitly confirmed successful dashboard entry and authorized final online/APK publication and data-preserving handset update.
- Server Audit confirms a subsequent normal secondary-password login at `2026-12-15T16:40:58.004165Z`, after the private-dashboard repair. Existing live-session SQL manager/hawala gates passed earlier. Record owner-reported UI acceptance as such; old hidden-tab snapshots are not fresh dashboard observations.
- A fresh backup/independent restore verified **93 tables**, including the new secondary credential/proof schema. Backup `/opt/netplus/native-private/before-secondary23-20261215T164558Z`; manifest SHA256 `3ecdd2183b9c80d832ab407b3d63a8144cf847eb2267f0beb19e23c6fa51a1d5`. Restore retained; no old backup/DB deleted.
- Handset still package `com.aistudio.arianagame.k7m2px`, code 22, permanent installed UID 10288 and original first-install timestamp. Latest inspected CI candidate is still v22; select v23 unless a newer code appears before signing.
- Permanent encrypted signer artifact exists and is not expired. Sign only in the established private CI using its existing sealed secret; do not download/copy signing keys into source.
- Safety finding: 2 active managers, only 1 enrolled. Do not globally disable all legacy manager access before the other manager's personal enrollment. Preserve approved transitional compatibility for unenrolled managers; require secondary proof for enrolled managers and disallow new TOTP enrollment. Do not invent a password or modify another account.
- Next: record actual owner/server acceptance, build signed v23 through the V2 release guard with real evidence, validate scoped transition behavior in isolation, activate only JahanNet online changes, verify exact-artifact upgrade and handset retention, then publish the verified APK and confirm direct-download bytes.

## 2026-12-15T16:53Z — official v23 CI submitted; input-hash correction

- Real owner/server acceptance saved in `owner-secondary23-acceptance.json`; fresh 93-table backup is used in V2 release evidence. No TOTP/AAL2 evidence copied or asserted.
- Exact Android source archive SHA256 `f6489cea90988f96d4fe3704ed24cffd553bb9c9028d95a278b3cb8effd49fd3`; source revision `9610ddb7ace71b24a1c7eefbfa0a76ce2777f78a`.
- Private CI branch `codex/jahannet-2.4.1-v23-20261215`; submission details in `build/release23-private/ci-submission.json`.
- Run `49594966822` stopped in input verification before signer retrieval, Gradle build or APK creation. Exact cause: Windows `git hash-object` normalized CRLF in the local evidence while the uploaded blob retained raw CRLF.
- Confirmed actual evidence blob hash `edb76c0d07d0b489247844af70a3222177755268` matches GitHub. Correct only workflow byte verification to `git hash-object --no-filters` and that exact hash; preserve source archive, all release guards and signer. Do not retry the same uncorrected run or claim a v23 signed artifact yet.

## 2026-12-15 — scoped final transition verified; signing in progress

- Corrected CI run `49595531025` (commit `82f121d1774d18e5508e7c53e50c6b8b9ad4268f`) is the current official v23 build. Do not trigger another build while it is running; inspect jobs/artifacts on resume.
- The 2-manager/1-enrolled safety finding is handled by the already-approved safe-transition policy: enrolled managers must use valid versioned secondary proof; existing valid legacy proof for the other unenrolled manager remains until personal enrollment. New TOTP enrollment is denied. No other manager password/factor is invented/reset.
- Added versioned `20261215-manager-secondary-transition.sql` and scoped API legacy-proof checks. Local isolated Docker verification passed **26 checks**, including enrolled legacy denial, unenrolled legacy preservation, and denial of new TOTP enrollment; **36 backend unit tests passed**.
- No production transition SQL or final API/public web cutover has been applied yet at this checkpoint. The current successful private path remains operational. Next: commit exact reviewed transition source, activate only JahanNet with fresh 93-table backup/protected-data checks, then finish the exact signed artifact acceptance and handset upgrade.

## 2026-12-16 ? read-only outage recovery confirmed

- Current Git HEAD dba660169a1ad09793eecafda00b72374224562a; three preserved local commits ahead of the existing feature remote. Remaining source changes: signing preparation, default-config repair and final online publisher.
- Yesterday final online activation SUCCEEDED after a fresh coordinated 93-table backup at /opt/netplus/native-private/before-secondary23-20261215T170513Z (manifest d42a9879b39be61a3da4f885dd476e4d4af0fa01fb3be3d0bff59daa3e218417). Receipt secondary23-online-activation.json confirms protected data unchanged, only own API restarted, Nginx unchanged. Today public /api/version and active service working directory independently confirm dba6601 and dual-static-password-v2. Do not repeat deployment or migration.
- CI 49595531025 failed because .env.example was omitted; corrected run 49596754878 at 911945f2b66a142d9b43e2b8acd17ecd3b8a68e1 has SUCCESS for signed-apk AND upgrade-acceptance. Official artifact 16908800724; isolated acceptance artifact 16907732912. Do not rebuild or retrieve signer again.
- Public stable APK is still code21 baseline SHA256 3039560beb9a68bc97c7f302963f296b88ed072a10b650e672579162e693d424, 20942925 bytes. No new public APK publication yet.
- USB phone currently absent from ADB; owner asked to reconnect. Owner real dashboard acceptance remains valid; no credential reset, enrollment or new grant needed.

## 2026-12-16T15:32Z - exact APK and infrastructure verification complete

- Official APK downloaded once; SHA256 2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2; 21172613 bytes, code23/name2.4.1, permanent certificate 4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847. Signature/package/non-debuggable/zipalign verified. CI log links exact hash to successful isolated 22-to-23 upgrade retaining UID, first-install time and private marker. Receipt official-secondary23-verification.json.
- Final infrastructure comparison PASS: same server boot, no unexpected configuration or other-service changes, no new failures; Nginx unchanged. Only own approved API override differs from pre-cutover snapshot. Evidence secondary23-final-services-after.json.
- Phone still absent from ADB after environment restart; no install attempted. Prepared guarded resumable upgrade_secondary_device_23.py. Owner has been asked to connect USB and authorize debugging. Public APK still21; do not claim23 published.
- Remaining: physical update, fresh verified backup before guarded APK publication, versioned+stable public byte verification, final delivery update. Successful web deployment, SQL and official build must not be repeated.

## 2026-12-16 - reviewed source synchronized

- Source/report commit 8188d5fd360316fe3d7928fe28b8563de7108946 pushed WITHOUT force to existing origin feature/hawala-web-parity-20261213. Independent git ls-remote matched the local commit; first transient network failure did not publish, retry succeeded. Three earlier valid commits preserved. Explicit source/docs only; staged secret-pattern and diff checks passed. No APK, credentials, backup or signing key committed.
- Handset remains absent from ADB. No physical update or public APK publication performed; only necessary owner action is connecting the known Samsung USB device and authorizing debugging. Continue with guarded device upgrade, then verified fresh backup and limited exact-APK publication.

## Owner deferred physical handset acceptance

- Owner explicitly authorized official publication of the existing verified APK23 using successful exact-artifact emulator upgrade and essential release checks. Physical handset test NOT performed and deferred; no fabricated evidence. No rebuild or reenrollment. Fresh backup and restricted public APK publisher being prepared.

## Official APK23 published

- Stable and versioned downloads now serve exact SHA256 2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2. Previous21 preserved; no DB writes, service restart or unrelated change. Receipt apk-publication-secondary23.json. Physical handset test explicitly deferred by owner; successful isolated exact-artifact upgrade used honestly. Next: independent external download/signature/version verification and final docs/source push.

## 2026-12-16T16:27Z - public release complete and independently verified

- Fresh backup/independent restore PASS: 93 tables, before-secondary23-20261216T162425Z, manifest 5fb4f94c449e2a9d6ff553b34fbf43e0cc8ef505f87bcb40caac4f71ec7a5d2b. Restore retained; no production writes.
- Stable public URL serves official23. Downloaded again externally; SHA256 2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2, permanent signature, package and code23/name2.4.1 verified. Receipt secondary23-final-public-verification.json.
- Initial post-publication check found versioned URL 404 under existing Nginx allowlist, AFTER both APK files were correctly written. Read-only inspection confirmed successful writes; resumed receipt verification without rewriting identical files or changing Nginx. Use only stable public URL; versioned server file retained. Old APK21 and previous-stable rollback retained.
- Public web three assets match exact local reviewed source; API dba6601 and dual-static-password-v2 healthy. Current credential presence, successful post-dashboard-fix login audit and scoped server predicate verified read-only. No password collection/new login. Previous real owner dashboard acceptance remains basis.
- Post-publication other-service comparison PASS: no unrelated service/config changes or new failures, same boot, Nginx unchanged. No service restart or database write in APK publication.
- Physical handset acceptance NOT performed, explicitly deferred by owner; isolated exact-artifact upgrade PASS. Remaining nonblocking: future handset check and other manager personal secondary enrollment. Do not repeat deployment, signing, migration or APK publication on resume.
