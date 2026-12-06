# Linden

An expenses tracker for Android, written with Kotlin Multiplatform and Compose Multiplatform.

## Codebase Mental Map

Read the project-intelligence files first to understand the codebase without re-reading all the source:

- `.opencode/context/project-intelligence/navigation.md` — overview of the mental map
- `.opencode/context/project-intelligence/technical-domain.md` — stack, architecture, structure, decisions
- `.opencode/context/project-intelligence/business-domain.md` — why the project exists
- `.opencode/context/project-intelligence/business-tech-bridge.md` — business → technical mapping
- `.opencode/context/project-intelligence/decisions-log.md` — key architectural decisions
- `.opencode/context/project-intelligence/living-notes.md` — gotchas, patterns, technical debt (most current; check it before large changes)

`RELEASING.md` covers signing, Play App Signing, and R8 minification.

## Skills

Read `../compose-kotlin-agent-skills/SKILL.md` first, then load the matching reference file
from `references/` for the topic (e.g. `08-kmp-cmp.md`, `01-architecture.md`, `02-compose-ui.md`, `11-testing.md`).
`context7` and `task-management` skills are installed under `.opencode/skills/`; the OAC context system
lives in `.opencode/context/` (standards/workflows under `core/`, loaded via ContextScout).

## MCP

Check if IntelliJ MCP is available (configured in `opencode.json`).
Use it for searching files, compiling and testing as it is faster.
When running tests: if a test configuration is not available (e.g. for jvmTests) then create it.

## Tests

Always run tests at the end of each change. Use `./check.sh` as that runs everything (`./gradlew check`).
Local `check` skips Kover coverage instrumentation; CI runs `./gradlew check -Pcoverage` for the 50% gate.
During development, prefer `./gradlew fastCheck` (runs `jvmTest` only) or IntelliJ MCP.
Run a single test class with `./gradlew :shared:jvmTest --tests "org.sjbtimdan.linden.ui.entry.EntryPointSaveTest"`.

## Modules

- `:shared` — shared UI and business logic (KMP library, Compose Multiplatform; targets `android` plus a `jvm()`
  target that exists to host the test suite).
  All UI lives here. `App.kt` owns screen navigation via a sealed `Screen` class with a stable `key`
  (`Entry`/`Ledger`/`Settings`/`CategoryList`/`AccountList`/`Rates`/`Budgets`/`Insights`) in a
  `NavigationBar` scaffold (bottom nav order: Ledger | Entry | Settings; app starts on Entry). The three
  top-level screens additionally swipe via `ui/TopLevelPager.kt` (a `HorizontalPager` synced with the nav bar);
  sub-screens stay outside the pager and fade in.
- `:androidApp` — Android entry (`MainActivity`, appId `org.sjbtimdan.linden`, minSdk 24, targetSdk 37, edge-to-edge).
  Firebase Crashlytics and Analytics are wired here only (`google-services.json`, BoM, plugins applied on the module —
  not `apply false`). Analytics brings the merged `AD_ID`/ads-services/install-referrer permissions, so Data safety
  declares advertising-ID usage and the privacy policy discloses anonymous usage + crash data. The manifest declares
  `android:localeConfig` (`res/xml/locales_config.xml`, the 9 app languages) so Android 13+ per-app language settings
  expose Linden; an in-app pin still wins.
- `:tools` — JVM-only build tooling; `IconRenderer.kt` renders the master icon and Play listing assets.

## Commands

```
./gradlew :shared:compileKotlinMetadata     # quick verify shared compiles
./gradlew :shared:compileKotlinJvm          # verify shared JVM target
./gradlew :shared:compileAndroidMain        # verify shared Android target
./gradlew :androidApp:compileDebugKotlin    # verify Android app
./gradlew :shared:jvmTest                   # run Kotest suite (commonTest + jvmTest)
./gradlew fastCheck                         # jvmTest only — fast dev loop
./integration-test.sh                       # manual-only integration tests (wraps :shared:integrationTest; real on-disk DB, seeded from integrationTestData/)
./gradlew :androidApp:assembleDebug         # full Android debug build
./gradlew check                             # full check — CI runs this too (.github/workflows/check.yml)
./gradlew detekt                            # formatting check (ktlint ruleset, all modules)
./gradlew detekt --auto-correct             # auto-fix formatting violations
./gradlew :tools:renderIcon                 # regenerate master icon (build/icon-render/) + Play assets (docs/store-assets/)
./gradlew dependencyUpdates -Drevision=release  # check newer dependency versions (report in build/)
```

Formatting is enforced by Detekt (plugin `dev.detekt`) with the ktlint-wrapper ruleset — see
`detekt.yml` at the repo root and `.editorconfig` (max line 140, 4-space indent, trailing commas allowed).
`./gradlew check` runs the per-module `detekt` tasks. The detekt `toolVersion` is also hardcoded in each module's
`build.gradle.kts`, so a version bump touches both it and the catalog. There is no pre-commit hook (`git config
core.hooksPath` still points at `.githooks`, but that directory doesn't exist), so run `./gradlew detekt --auto-correct` yourself after edits.

The `:shared` Android target compiles via `compileAndroidMain`, **not** `compileDebugKotlin`
(that task only exists on `:androidApp`). `:shared` uses the AGP 9 `com.android.kotlin.multiplatform.library` plugin
and also defines an instrumentation test builder (`androidx.test.runner.AndroidJUnitRunner`) — device-only tests.

Kover coverage (`koverVerifyJvm`, 50% min) is opt-in because instrumentation roughly doubles test time:
`./gradlew check -Pcoverage` runs the gate (CI does this), while local `check`/`fastCheck` skip it. Running any
`kover*` task directly also opts in. Coverage is only enforced on the shared JVM variant because the Android target
runs device tests only, which Kover doesn't support.

`shared/build.gradle.kts` has a `generateBuildInfo` task that emits `BuildInfo.kt` into commonMain (version +
git describe). It is generated code — never edit it.

## Architecture & Gotchas

- Package root `org.sjbtimdan.linden`. Models in `.model`, pure money/ledger math in `.domain.{money,accounts,ledger}`,
  DAOs in `.data`, screens/ViewModels in `.ui.<feature>`,
  backup/restore in `.backup` (`LindenBackupManager` — zipped JSON dump of all tables, invoked from Settings),
  CSV export in `.export` (`CsvExporter`), import in `.imports` (`IvyImporter`), entry prediction in `.predictions`
  (`DescriptionPredictor`, `FieldPredictor`, `QuickEntryPredictor`, `RecurringDetector` — heuristic scoring of past
  entries, pure functions, no DB) consumed via `EntrySuggestionsProvider` in `ui/entry`. Kotlin source files use PascalCase.
- **Time is always injected, never read statically** (since 2026-09-12): new code that needs "now"/"today" takes
  `clock: AppClock = SystemClock` (`time/AppClock.kt`: `now(): Instant` + `todayIn(zone): LocalDate`) and must not call
  `Clock.System.now()`/`todayIn` directly. Tests inject `FakeClock` (mutable `now`/`today`, shared `TEST_NOW`).
  Zone is injected alongside the clock as `zone: TimeZone = TimeZone.currentSystemDefault()` — new code takes the injected
  zone rather than reading it at the use site.
  Enforced by `ArchitectureInvariantsTest` (jvmTest) for app sources; the only allowed `Clock.System` caller is
  `time/AppClock.kt` itself.
- **State must survive configuration changes** (since 2026-09-10): `App` keeps the active `Screen` in
  `rememberSaveable` with `ScreenSaver`; `AppRootViewModel` owns the `AppDependencies` composition root for the host
  lifetime. `AppDependencies.close()` (cancel `appScope`, close the lazily-built `httpClient`) is called from
  `AppRootViewModel.onCleared`, **not** a `DisposableEffect` (which would fire on every rotation and hand the app a
  closed client). `MainActivity` passes `applicationContext` to `DatabaseDriverFactory` so the retained ViewModel never
  leaks the activity. A plain `remember` in either place resets navigation and loses the in-progress `EntryDraft`.
- **All UI copy lives in resources** (`shared/src/commonMain/composeResources/values/strings.xml`; per-locale dirs
  `values-it`, `values-fr`, `values-es`, `values-de`, `values-hi`, `values-id`, `values-in`, `values-zh`, `values-zh-rCN`,
  `values-zh-rHK`). Use `stringResource(Res.string.key)` /
  `pluralStringResource(Res.plurals.key, qty, qty)` — **repeat the quantity as the `%1$d` arg**. Accessors are
  top-level extensions on `Res.string`/`Res.plurals` and need explicit per-key imports (no wildcards). Never call
  `stringResource` from non-composable lambdas (resolve to a `val` first). `testTag`s and user data are never resources.
  `LocaleFileParityTest` (jvmTest) gates locale parity: every locale must define the default's keys with matching
  placeholder counts. Dates render from `DateLanguage` tables, not the raw locale; app language is `AppLanguage`
  (pin stored in `SettingsDao` under `language`, absent = follow system). See living-notes for the full i18n rules.
- **First-run flow**: `AppRoot`/`AppRootViewModel` start in `Loading`, then `FirstRun` (no default currency set) or
  `Ready`. `FirstRunScreen` opens on a Welcome step, then collects language, currency and theme together on one Setup
  step (language and theme preview live via `ApplyLanguageOverride`/`LindenTheme`; the currency is preselected from the
  device locale by `suggestedCurrency` in `ui/FirstRunCurrency.kt`, with an `initialCurrency` seam for tests). An Accounts
  step (`ui/FirstRunAccounts.kt`) then offers two editable presets — name, per-account currency and opening balance —
  validated before Continue and saved across rotation by `accountDraftListSaver`; a sample-only Categories step
  (`ui/FirstRunCategories.kt`) lists the starter categories a fresh install gets. `completeFirstRun(language,
  currency, theme, accounts)` writes the settings and seeds those accounts plus the starter categories (`SEEDED_CATEGORIES`
  in `data/DefaultDataSeeder.kt`: Groceries, Car, Bills, Salary, Interest, Dividends). A fresh
  user sees the `FirstEntryCoach` card on Entry until they dismiss it or add an entry (saveable, so rotation cannot
  replay it).
  Nothing is written at startup otherwise. Where the platform
  supports it, the same screen introduces payment capture and offers the system notification-access grant
  (`NotificationAccess` passed in for tests); the step lists how to finish setup and add a banking app (Settings →
  Payment capture → Add app → account), and once access is granted a "Choose apps now" action completes setup and opens
  Payment capture directly (`App(startInCaptureSettings)`, with Entry as the sub-screen origin, so back lands on the
  start screen). Either exit ends on Entry, which confirms the finished setup once with a snackbar (`first_run_complete`,
  driven by `AppRootState.Ready.justCompletedSetup`). The wizard's system back steps back like its on-screen arrow. The
  app allowlist itself stays in Settings, because a capture rule binds an app to an account and no accounts exist until
  Continue seeds them, and Continue is never gated on capture. `testTag("loading")` marks the spinner; startup failure
  shows `StartupError`.
- Money is stored as integer minor units (`Long`), never `Double`/`BigDecimal` — `450` = 4.50. Every currency
  (CHF/CNY/EUR/GBP/HKD/IDR/INR/JPY/SGD/USD) is stored at a fixed 2-decimal scale; `Currency.decimalDigits` is the
  display/input precision — 0 for zero-decimal IDR/JPY, 2 for the rest. `formatAmount(amount, decimalDigits)` in
  `ui/entry/MoneyFormat.kt` is an `expect`/`actual` using the platform locale (`java.text.NumberFormat`, thousands
  grouping); for zero-decimal currencies it rounds to whole units and always prints a bare integer. All currency-aware
  display/parse sites pass `currency.decimalDigits`, and zero-decimal parsing rejects fractional input. `parseAmount` is
  pure common code that accepts grouped input ("1,000", "1.000", "1 000") and normalizes Unicode digits, apostrophe
  grouping and Arabic separators. Every minor-unit text field must filter keystrokes through `filterAmountInput`.
  `formatAmountCompact(amount, decimalDigits)` (pure common code) shortens read-only displays of amounts ≥ 1,000,000.00
  to "1.25m"/"1.235b" (fixed '.', trimmed zeros, half-up rounding; below the threshold it falls back to `formatAmount`
  with the same decimal digits);
  never use it to pre-fill edit fields — `parseAmount` can't parse the suffix. `amount` columns in `.sq` files are `INTEGER`.
  `parseAmount` accepts a leading `-` (negative balance/liability); accounts may be negative, entries never are (CHECK-enforced).
  Enforced by `ArchitectureInvariantsTest` (jvmTest): no `Double`/`Float`/`BigDecimal` in `model/` and no `REAL` column
  in any `.sq`, with `FxRate.kt`/`FxRate.sq` as the documented exception (a rate is not money).
- Adjust Balance (accounts view of the ledger): `LedgerViewModel.adjustBalance` reconciles an account to a target
  balance by creating a fresh income/expense entry per adjustment (positive delta → income, negative delta → expense,
  dated now, `description = null`) — pure helpers in `domain/accounts/BalanceAdjustment.kt`. No `is_adjustment` column,
  no per-month update logic: an adjustment is just an ordinary entry.
- Amount entry in the entry dialog uses an exact calculator (`CalculatorModel`/`AmountCalculator` in `ui/entry`):
  arithmetic on reduced fractions (Long numerator/denominator, never floats), evaluated left-to-right with no
  operator precedence, rounded to two decimals only for display and commit.
- `Entry` is a sealed interface (`ExpenseEntry` / `IncomeEntry` / `TransferEntry`) in `model/Entry.kt`, carrying
  `createdAt: Instant` and `createdZone: TimeZone`. Entries carry no currency — it's defined by `account.currency`
  (`toAccount.currency` for transfers). Transfers carry `toAccount`/`toAmount` (`toAmount` is null when both accounts
  share a currency); adding a field touches all subclass branches plus the `Entry.sq` insert/update and `EntryDao` mapping.
- SQLDelight is configured with `generateAsync = true` — the generated API is async: schema creation must be awaited
  (`createLindenDatabase(driver)` in `data/DatabaseDriverFactory.kt` wraps `LindenDatabase.Schema.create(driver).await()`),
  DB ops are `suspend`, reactive reads use `.asFlow()` / `awaitAsList()`.
- `.sq` files live in `shared/src/commonMain/sqldelight/org/sjbtimdan/linden/`. Entity/query classes
  (e.g. `CategoryEntity`, `CategoryQueries`) are generated into the `.sq` file's package (`org.sjbtimdan.linden`);
  only the `LindenDatabase` class goes into the `packageName` set in `build.gradle.kts` (`org.sjbtimdan.linden.db`).
- `Import.sq` declares no table — it only exposes `last_insert_rowid()`, used by `IvyImporter` to resolve
  auto-increment IDs when restoring a backup in a transaction.
- SQLDelight schema is version 1 with no `.sqm` files (pre-release migrations were collapsed). That is correct
  today — nothing has changed since the app shipped — but the **first** actual `.sq` DDL change must ship a migration
  instead of the old workaround: bump `Schema.version` and add `sqldelight/migrations/<version>.sqm` (e.g. `2.sqm`)
  plus a test that creates a v1 database, migrates it and asserts the rows survive. Deleting the local DB (reinstall
  the app; the JVM test driver uses `~/.linden/linden.db`) was a pre-release-only remedy and would wipe a published
  user's ledger, with Auto Backup off. Do not pre-create empty/speculative `.sqm` files — an unused migration is dead
  weight.
  SQLite FKs are deliberately **not** declared/enforced — relationships are guarded in app code (`accountsWithEntries`,
  `requireNotNull` in `toEntry`). If FKs are ever added, `PRAGMA foreign_keys = ON` must be set in both driver actuals.
- `AppDependencies` (from `AppDependencies.kt`) is the composition root: DAOs, repository, the start screen's
  ViewModels (entry, capture) and the chrome's (settings, rates) are created eagerly. Screen-scoped ViewModels
  (ledger, insights, accounts, categories, budgets, capture settings) are `by lazy` and are created the first time
  their screen composes, so an unopened screen starts no database or aggregation subscriptions; the ledger's
  delegate stays available through `ledgerViewModelIfCreated()` so `App` can dismiss its dialog without creating it.
  Only `httpClient` is otherwise lazy (its engine is expensive to build and tests injecting a fake FX source never
  trigger it). Shared ViewModel flows use `SharingStarted.WhileSubscribed(5_000)` (`util/stateFlow`): they start with
  the screen that collects them and stop 5 s after it leaves, so a hidden screen does no database or aggregation work.
  Values read synchronously without a collector must opt into `SharingStarted.Eagerly`. Theme + default currency are
  read from `SettingsDao` with fallbacks `ThemeMode.SYSTEM` / `Currency.CHF`.
- FX rates power cross-currency totals: `FxRatesFetcher` (in `.data`) calls Frankfurter
  (`api.frankfurter.dev/v1/latest`) over Ktor (OkHttp on Android, CIO on JVM), responses decode via
  `parseFxRatesResponse` (kotlinx.serialization). Rates refresh only when the cached rates are older than 24 hours
  (`App.kt` `LaunchedEffect` → `ratesViewModel.refreshRatesIfStale`), cached in
  `FxRateEntity` (`FxRateDao`), consumed via `FxRatesRepository`; `RatesFlowProvider` exposes default currency + rates
  as `StateFlow`s. Tests inject `FakeFxRatesSource` — never hit the real API.
- `DatabaseDriverFactory` is an `expect class` (shared enables `-Xexpect-actual-classes`), with per-source-set
  actuals at `shared/src/{androidMain,jvmMain}/.../DatabaseDriverFactory.kt`. The JVM actual persists to
  `~/.linden/linden.db` (used by `jvmTest` and the integration tests);
  Android uses `AndroidSqliteDriver` (its `onDowngrade` is a no-op, so a DB stamped by newer code opens instead of crashing).
- **JVM-family shared code** lives in `shared/src/jvmSharedMain`: it is a `group("jvmShared")` in
  `applyDefaultHierarchyTemplate` (not manual `dependsOn` edges — those disable the template), so it depends on
  `commonMain` and both `jvmMain` and `androidMain` depend on it; pure `java.*` code needed by both JVM targets gets one
  actual instead of copy-pasted per-target files (currently only `formatAmount`, `ui/entry/MoneyFormatJvm.kt`).
- `ui/BackHandler` is a `@Composable expect`: the Android actual wires `androidx.activity.compose.BackHandler` so the
  system back cancels in-progress edits; the JVM actual is a no-op. `ui/AppLocale` (apply-language override) is also
  `expect`/`actual`.
- Balance/total aggregation happens in Kotlin outside the UI layer (`entryDeltas` / `accountBalancesMinor` in
  `domain/accounts/AccountBalance.kt`, `sumInDefaultMinor` in `domain/ledger/PeriodTotal.kt`), converted once per
  currency group into the default currency. `accountsWithEntries` (`Entry.sq`) blocks changing the currency of an
  account that has entries.
- `domain/` holds the pure money/ledger math (`money/`, `accounts/`, `ledger/`) that used to sit under `ui/`. It may
  not import `ui` — a formatter that needs UI (e.g. `ui/ledger/TotalFormat.kt` calling `formatAmountCompact`) stays in
  the UI layer. UI-facing form state (`ui/entry/EntryDraft`) stays in `ui/` too.
- `IvyImporter` replaces all rows in one transaction, infers `CategoryType` (Expense/Income/Both) from usage, maps
  "initial balance"/"adjust balance" titles onto `Account.initialBalance`, and routes currency-mismatched transactions
  to split accounts named `IVY: <name> (<currency>)`.
- Ledger has three view modes (`LedgerViewMode`: Entries/Accounts/Categories) with period navigation, search and
  type filters; "nothing in the future" and "balance at period end" rules are enforced in `LedgerViewModel`. The
  show-future toggle/notice is window-relative: it appears only when the shown window still has days ahead of today
  (`windowStart <= today < windowEnd`, or unbounded `All`); a wholly past or wholly future window shows all rows
  with no toggle (`LedgerViewModel.hideFutureBound` is the single date cutoff). Entry deletion offers undo through
  the inline `UndoDeleteBar` (no timeout); leaving the screen calls `clearLastDeleted`, making the delete final.
- Insights (`ui/insights`) pages a 12-month expense/income trend chart and breaks a selected month down by category;
  Budgets live in `ui/budget` (`BudgetScreen`, `CategoryBudget`).

## Conventions

- Conventional commits
- Version catalog at `gradle/libs.versions.toml`
- Kotlin 2.4.20, AGP 9.4.x, Compose Multiplatform 1.12.x — material3 is pinned separately at `1.12.0-alpha03`,
  it is not managed by the CMP umbrella — Gradle 9.8 wrapper, compileSdk/targetSdk 37, minSdk 24, JVM target 17.
  CI uses Temurin JDK 21 (`.github/workflows/check.yml`).
- **Every new class ships with a unit test**, unless it is pure configuration (constants/values with no behavior).
- Tests: Kotest (`StringSpec`, `shouldBe`), JUnit Platform, Compose UI tests via `runComposeUiTest` (v2 API).
  `createTestSqlDriver()` has a JVM-only actual, so the suite runs via `:shared:jvmTest`. Reuse the commonTest helpers
  instead of wiring up in-memory DBs per test: `lindenDatabase()` / `createTestSqlDriver()` live in
  `data/TestSqlUtils.kt`; Compose harnesses (`onTestMain`, `withApp`, `withViewModel`, `withAccountViewModel`,
  `withSettingsViewModel`, `withRatesViewModel`, `withEntryPoint`, `withLedgerViewModel`) live in `ui/Utils.kt`.
  JVM tests pin `user.language=en` / `user.country=US` so `formatAmount` assertions are locale-deterministic,
  and run test classes in parallel across `maxParallelForks = availableProcessors` (`shared/build.gradle.kts`).
- Configuration cache + build cache enabled (`gradle.properties`).
- Each screen or dialog Composable goes in its own file (e.g. `DayHeader` lives in `DayHeader.kt`, not inside a
  screen file). Private helpers that only serve one screen (e.g. the step composables in `FirstRunScreen.kt`) and
  composable extensions on a type (e.g. `CategoryType.displayName()` in `CategoryDialog.kt`) stay with their owner.
- Comment minimally: only add comments for obscure code which should be very rare.
- After each piece of work is done, scan through for omitted tests.
