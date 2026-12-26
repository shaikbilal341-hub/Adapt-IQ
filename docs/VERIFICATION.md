# AdaptIQ 1.1 · review and verification

**Decision on 11 December 2026** — suitable for an isolated synthetic pilot. Keep participant recruitment on hold until trusted signing, local deployment, institutional consent and physical-device checks are complete. The checkout was based on GitHub main 8739fa7. All work is on development/research-integrity. GitHub push authentication was unavailable.

## Technical audit and change log

| Priority | Evidence and action | Residual limit |
|---|---|---|
| P0 | app/build.gradle.kts could sign with a committed keystore and embedded passwords and copy a debug build to distribution. Removed fallback, key and prior APK from the new tree. Added external release signing in both modules. | Rotate any exposed or reused material. Old commits and copies remain accessible. Test signer is disposable. |
| P0 | app/.../sync/AdaptIqApiService.kt initially decoded only session IDs and a token. MainActivity.kt now previews, joins, saves the assigned version, enforces order and tracks the three game modes independently. | Check real interruptions and repeat enrollment on shared devices. Previously started recordings need a recovery plan before any reinstall. |
| P0 | RecordingService.kt, SyncWorker.kt and SyncQueueManager.kt now write versioned CSV locally, use nullable readings, preserve unconfirmed files, store per-session credentials encrypted and advance receipts only after matching counts. | Device storage exhaustion, forced termination, interrupted writes and background restrictions still require testing. Device CSV data is stored in app-specific files without separate file encryption. |
| P0 | backend/src/modules/sessions/sessions.controller.ts checks ownership, protocol labels, duplicate receipts, transaction boundaries, count mismatches and completed sessions. | Participant software supplies completion counts. Independent server proof of every performed trial remains open. No arbitrary-batch sensor deduplication. |
| P1 | backend/src/modules/experiments and Prisma migrations 3 and 4 add draft versioning, frozen enrollment, seat reservations, child consent references, nullable sensor readings and receipt hashes. | Fresh migrations passed. Rehearse upgrade against a copy of historical records. Unconfirmed legacy files without credentials remain local. |
| P1 | admin/.../ui/screens and backend/src/modules/admin/admin.controller.ts implement configuration, duplication, status changes, assignment, filters, withdrawal, deletion, health statistics and paged CSV output. | Test researcher permissions, CSV sharing and long transfers on devices. Session lists and legacy bulk JSON are memory-sensitive. Quality aggregates scan sensor history. |
| P1 | Kotlin game, activity and UI changes include practice gating, repetition, timing, original artwork, runner and driving controls, a seeded matching game, consent, history, role-specific themes and adaptive launcher vectors. | Visual inspection covers sampled states. Live gameplay, pause/resume timing, keyboard and accessibility behavior require device testing. |
| P1 | Docker and deployment scripts add local-only database networking, secret generation, provisioning through stdin, backups, restore into a separate database, health checks and APK builds. | Compose validated. Windows Docker Desktop, real tunnel changes, runtime backup and recovery remain open. |
| P2 | Delivery includes test database safeguards, a repeatable three-client harness, screenshot tasks, API and dataset documentation. | Review date-entry ergonomics, error wording, full-screen navigation and complete accessibility matrix. |
| P3 | Large study performance instrumentation and broader visual regression baselines remain future work. | No FPS, battery, startup or production-capacity claims. |

## Tests and exact boundaries

- The Android tools used Gradle 9.6, JDK 25 and Android SDK 35. Both modules assembled debug and release configurations. The four APKs passed Android apksigner verification including v2. The release configuration used a temporary key and the reserved research.example.invalid host. The test credential and private key are excluded.
- Participant JVM tests passed 61/61, including an inherited example test. Several inherited tests exercise models of behavior. Admin had no default JVM tests. Robolectric rendering is a separate task using API 35 native graphics.
- TypeScript compilation, Prisma 5.22 validation, generation and migration deployment succeeded on disposable PostgreSQL 15. Jest passed 24/24 across security, session and experiment suites. The readiness error in the log comes from an intentional database-failure test.
- The acceptance harness runs the compiled Express server twice, using the same database. Each of three synthetic clients generates 3,000 samples spaced 100 ms apart across typing and scrolling. Two submit 3,000 samples combined before the restart. One holds its queue back. All finish, replay one batch each, and finalize. It tests the host proof, ownership, unassigned task rejection, changed replay rejection, a premature finalize, filtered preview and export. The harness synthesizes five minutes of timestamps per person in accelerated time. It exercises HTTP, not phone hardware or WorkManager.
- Both Compose files passed configuration validation. PowerShell parsed all seven scripts and generated two distinct secrets in an isolated test directory. A real Windows host, connected phones, live TLS URL, private distribution signer and hardware GPU were unavailable.

| Stage | Sensor samples | Interaction events |
|---|---:|---:|
| Synthetic client input | 9,000 | 18 |
| Unique payloads across 18 accepted batches | 9,000 | 18 |
| PostgreSQL session totals | 9,000 | 18 |
| Admin dashboard API increase | 9,000 | 18 |
| Experiment CSV | 9,000 | 18 |

All three ownership groups contained 3,000 sample rows each. CSV contained 9,018 data rows plus its header. Three replayed batches produced zero additional rows. This test has no measured sampling jitter.

## Reproduction

Use a new PostgreSQL database on localhost whose name ends in _test. Set DATABASE_URL and an independent, strong JWT_SECRET for testing. Use Node 20 or later in backend. Keep research databases and credentials outside the test environment.

```text
npm ci
npx prisma validate
npx prisma generate
npx prisma migrate deploy
npm run build
npm test
node tests/acceptance.cjs
```

Run from the source root for Android. Use separate invocations for ordinary tests and rendered review. The optional connected console test expects a disposable local fixture server on port 41837 and ADAPTIQ_TEST_BEARER for that server. The standard run skips that case when the variable is absent.

```powershell
.\gradlew.bat :app:assembleDebug :admin:assembleDebug :app:testDebugUnitTest
.\gradlew.bat -PrenderScreens=true :admin:testDebugUnitTest --tests '*ScreenCaptureTest' :app:testDebugUnitTest --tests '*ScreenCaptureTest'
```

PNG captures are written to each module's build/review folder. Instructions for private release builds are in README.md.

## Physical-device acceptance sheet

1. Run a fresh synthetic study first. Record Android version, model, available sensors, APK checksum, server revision, experiment ID, protocol version and assigned order. Use three phones, unique test identities and a controlled invitation. Exercise first-use permission denial and grant. Attempt an invalid join, a full study, and a paused study.
2. Set one 150-second holding trial and one 150-second match trial. Set practice on. Confirm practice creates no official rows. Record each activity once. With the third phone enrolled, disconnect it from both cellular and Wi-Fi. Keep the others online. Confirm only completed files enter pending upload. Capture local CSV copies and the status before reconnecting.
3. Restart the API during the other transfers. Reconnect the third phone. Retry uploads twice. Confirm exactly one server session per client and no duplicate batch receipts. Compare rows where Detected_Action is sensor_sample with per-session database counts, the dashboard delta and the admin export filtered by experiment. Record actual gaps, nulls, unexpected duplicates and every discrepancy. Approximately 9,000 rows is a target. Require exact agreement between persisted local rows and exported rows.
4. Reenroll the same participant and confirm a new session with the same ID for the participant. Switch participant and check history isolation. Confirm an unrelated token cannot read another participant's records. Test withdrawal, token expiry, changed tunnel origin and recovery on synthetic data.
5. Run all 16 activity keys, several repeats per game and randomized order. Check independent completion, monotonic timers, pause, Back, rotation, app background, power loss and restart. Verify the visible notification and stop behavior. After a forced stop, open the app and inspect saved files and status before restarting the interrupted task.
6. Inspect 320, 360, 393, 412, 480, 600 and 800 dp, portrait and compact landscape, enlarged text/display, keyboard, cutout and both navigation modes. Inspect actual game frames, latency, memory and battery. Record frame intervals using Android Studio System Trace. Keep gameplay and study versions with results.
7. Back up and restore to a separate database. Compare counts and a representative export. Confirm no public database listener. Reconcile and document all losses or discrepancies before approving collection.

## Visual review

The delivered PNGs are Android Compose screens rendered in Robolectric with native graphics, API 35. They use synthetic names, test sessions and supplied callback fixtures. The connected admin overview and experiment list use the running Express and PostgreSQL test stack. Separate offline captures exercise errors. Authentication in that connected rendering test uses a test token. Live login was exercised separately through the API.

Inspection exposed white button labels on teal, an overflowing timer, a partly hidden symbol row and a tracking dot first rendered at the canvas origin. Corrections included inherited Material content colors, flexible button heights, a compact driving HUD, a bounded three-row grid and center initialization. The two apps use shared brand geometry and module-specific Compose color and typography definitions. The console has light and dark schemes. The participant app uses the controlled dark palette.

Welcome and registration were sampled at 320, 360, 393, 412, 480, 600 and 800 dp. The driving introduction is 740 × 360 dp. Registration scrolls below the initial viewport at compact widths. Captures cover all activity entry screens. They exclude live OpenGL gameplay, system keyboard and notification behavior, long scrolling paths, real touch input and every possible result or failure state. There is no complete original-build screenshot baseline.

## Evidence scorecard

A row earns full weight only when its end-to-end criteria have been verified. To avoid a subjective production score, the table uses the requested weights and reports coverage. Partial and unverified rows have no numerical grade. A total would imply unsupported precision.

| Criterion | Weight | Observed coverage and gaps |
|---|---:|---|
| Participant functionality | 10% | Partial. Build, JVM tests and entry screens. Physical session pending |
| Admin functionality | 10% | Partial. Build and connected console. Interactive CRUD and export on a phone pending |
| Admin experiments | 10% | Partial. API lifecycle, eligibility, concurrency and version tests. Device flow pending |
| Participant-to-admin integration | 15% | Partial. Synthetic clients and connected dashboard passed. Phone transfer pending |
| Sensor integrity | 10% | Physical 10 Hz capture unverified. Synthetic counts reconcile |
| Participant frontend | 10% | Partial. Sampled layouts with task entry states |
| Admin frontend | 10% | Partial. Selected login, editor, dashboard, list and export states |
| Game quality | 10% | Partial. Intro screens and mechanics. Sustained performance unverified |
| Device compatibility | 5% | Partial. Selected width matrix. Device and accessibility matrix pending |
| Security and privacy | 5% | Partial. Access tests, withdrawal implementation and test signing. Operational controls pending |
| Deployment | 5% | Partial. Build, migration, Compose and script checks. Windows environment pending |
| Total | 100% | Unverified for field use |
