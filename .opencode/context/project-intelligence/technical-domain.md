<!-- Context: project-intelligence/technical | Priority: high | Version: 2.3 | Updated: 2026-11-29 -->

# Technical Domain

> The technical foundation, architecture, and key decisions of the Linden expenses tracker.

## Quick Reference

- **Purpose**: Understand how the project works technically
- **Update When**: New features, refactoring, tech stack changes
- **Audience**: Developers, DevOps, technical stakeholders

## Primary Stack

| Layer | Technology | Version | Rationale |
|-------|-----------|---------|-----------|
| Language | Kotlin (KMP) | 2.4.10 | Single codebase for UI and business logic |
| UI | Compose Multiplatform | 1.12.0 (material3 `1.12.0-alpha03`) | Compose UI in shared code |
| Database | SQLDelight | 2.3.2 | Type-safe SQL, async API, KMP support |
| Networking | Ktor | 3.5.2 | FX rates fetch (OkHttp on Android, CIO on JVM) |
| Serialization | kotlinx.serialization | (via Ktor) | JSON for FX rates, backups, Ivy import |
| Testing | Kotest | 6.2.4 | `StringSpec`, `shouldBe`, JUnit Platform |
| Coverage | Kover | 0.9.9 | 50% min gate on JVM variant |
| Linting | Detekt | 2.0.0-alpha.6 | ktlint-wrapper ruleset, formatting only |
| Build | Gradle | 9.7.1 (wrapper) | AGP 9.3.2, KMP plugin |
| Android | AGP | 9.3.2 | compileSdk/targetSdk 37, minSdk 24, JVM target 11 |

## Architecture Pattern

```
Type: KMP shared library + platform entry points
Pattern: MVVM with unidirectional data flow
```

- **`:shared`** — KMP library (targets `android`; the `jvm()` target exists to host the test suite)
  containing ALL UI and business logic.
- **`:androidApp`** — Android entry (`MainActivity`, appId `org.sjbtimdan.linden`).
- **`:tools`** — JVM-only build tooling (`IconRenderer` renders the Play listing assets).

### Why This Architecture?

KMP lets the entire app (UI + business logic) live in one shared module, so the UI and the logic
stay in lockstep, and the `jvm()` target can run the whole test suite headlessly. The composition root (`AppDependencies`) creates the DAOs, repository and the
start screen's/chrome's ViewModels eagerly; screen-scoped ViewModels are `by lazy` and are built the
first time their screen composes, so an unopened screen starts no database or aggregation
subscriptions. `httpClient` is lazy too (its engine is expensive and tests injecting a fake FX
source never trigger it). ViewModels expose `StateFlow`s shared with
`SharingStarted.WhileSubscribed(5_000)` — a screen's flows stop 5 s after it is hidden, so unopened screens
start no subscriptions; values read without a collector opt into `Eagerly`. Screens collect them with
`collectAsState()`.

## Project Structure

```
linden/
├── shared/                    # KMP library — ALL UI + business logic
│   └── src/
│       ├── commonMain/        # Shared code (Kotlin + .sq files)
│       │   ├── kotlin/org/sjbtimdan/linden/
│   │   │   ├── App.kt             # Screen navigation (sealed Screen; bottom nav: Ledger | Entry | Settings)
│       │   │   ├── AppDependencies.kt # Composition root
│       │   │   ├── AppRoot.kt         # Async bootstrap + loading/error
│       │   │   ├── model/             # Account, Category, Currency, Entry, FxRate, ThemeMode
│       │   │   ├── domain/            # Pure money/ledger math (no UI imports)
│       │   │   │   ├── money/         # CurrencyConversion: toDefaultMinor, sumInDefaultMinor, ratesByQuote
│       │   │   │   ├── accounts/      # AccountBalance (entryDeltas, balances), BalanceAdjustment
│       │   │   │   └── ledger/        # PeriodTotal: period/account/category totals
│       │   │   ├── data/              # DAOs, FxRates, DatabaseDriverFactory
│       │   │   ├── backup/            # LindenBackupManager (JSON dump/restore)
│       │   │   ├── imports/           # IvyImporter (Ivy Wallet backup import)
│       │   │   ├── predictions/       # DescriptionPredictor, FieldPredictor, QuickEntryPredictor
│       │   │   └── ui/                # Screens + ViewModels by feature
│       │   │       ├── entry/         # Entry form, calculator, suggestions
│       │   │       ├── ledger/        # Ledger (entries/accounts/categories views, adjust balance)
│       │   │       ├── accounts/      # Account list + account dialogs
│       │   │       ├── categories/    # Category list
│       │   │       ├── rates/         # FX rates
│       │   │       ├── settings/      # Settings
│       │   │       └── theme/         # Colors, Theme
│       │   └── sqldelight/            # org/sjbtimdan/linden/*.sq (schema v1 — first change adds a .sqm)
│       ├── androidMain/       # Android actuals (DatabaseDriverFactory, BackHandler, file pickers)
│       ├── jvmMain/           # JVM actuals for the test target (DatabaseDriverFactory, BackHandler, file pickers)
│       ├── commonTest/        # Shared tests (Kotest)
│       └── jvmTest/           # JVM tests (locale-pinned, parallel forks)
├── androidApp/                # Android entry point
├── tools/                     # Build tooling (icon / Play asset rendering)
├── gradle/libs.versions.toml  # Version catalog
├── detekt.yml                 # Detekt config (ktlint-wrapper)
└── check.sh                   # Runs everything
```

**Key Directories**:
- `shared/src/commonMain/kotlin/org/sjbtimdan/linden/` - All shared code, organized by concern (model/domain/data/backup/imports/predictions/ui)
- `shared/src/commonMain/kotlin/org/sjbtimdan/linden/domain/` - Pure money and ledger math; must not import `ui` (formatters that need UI stay there)
- `shared/src/commonMain/sqldelight/org/sjbtimdan/linden/` - SQLDelight `.sq` files (schema v1; no `.sqm` yet — the first post-release DDL change adds `2.sqm`)
- `shared/src/commonTest/` - Shared tests (run via `:shared:jvmTest`)

## Key Technical Decisions

| Decision | Rationale | Impact |
|----------|-----------|--------|
| Money as integer minor units (`Long`) | Avoids floating-point errors; `450` = 4.50 | Every currency is stored at a fixed 2-decimal scale; `Currency.decimalDigits` controls display/input (0 for zero-decimal IDR/JPY); `amount` columns are `INTEGER` |
| `Entry` as sealed interface | `ExpenseEntry`/`IncomeEntry`/`TransferEntry`; transfers carry `toAccount`/`toAmount` | Adding a field touches all subclass branches + `Entry.sq` + `EntryDao` mapping |
| SQLDelight `generateAsync = true` | Async API: schema creation awaited, DB ops `suspend`, reactive reads via `.asFlow()`/`awaitAsList()` | `createLindenDatabase(driver)` wraps `Schema.create(driver).await()` |
| Entry amount CHECK constraints | `Entry.sq`: `amount >= 0`, `to_amount` NULL-or-`>= 0` (schema v1) | Entries are never negative; DB enforces the invariant (SQLite can't add a CHECK in place) |
| Balance adjustment = fresh entry | `adjustBalance` computes `balanceAdjustment(current, target)`; `adjustmentEntry` builds income/expense dated now, `description = null` | No `is_adjustment` column or per-month update — adjustments are ordinary, visible entries |
| `expect`/`actual` for platform code | `DatabaseDriverFactory`, `BackHandler`, `formatAmount`, file pickers | Per-source-set actuals in `androidMain`/`jvmMain` |
| Exact calculator for amount entry | `CalculatorModel`/`AmountCalculator` on reduced fractions (Long num/den), left-to-right, no precedence | `100 / 3 * 3` = 100.00 exactly; rounded only for display/commit |
| Balance/total aggregation in Kotlin, in `domain/` | `domain/accounts/AccountBalance.kt` (`entryDeltas`, `accountBalancesAtEnd`), `domain/ledger/PeriodTotal.kt`; pure functions over the shared all-entries flow so per-period windows, currency grouping and the hide-future cutoff stay testable | Converted to default currency once per currency group; `Entry.sq` keeps only the row queries |
| Composition root `AppDependencies` | DAOs/repository/start-screen ViewModels eager; screen ViewModels `by lazy`, `httpClient` lazy | Tests inject `FakeFxRatesSource`, never hit real API; unopened screens start no subscriptions |
| Startup async via `AppRoot` | `createAppDependencies(driver)` hops to `Dispatchers.IO` | Shows `CircularProgressIndicator` (`testTag("loading")`) until ready |
| Bottom nav order: Ledger \| Entry \| Settings | Entry is the most-used view; the center slot is easiest to reach with a thumb one-handed | `App.kt` `NavigationBar` item order (app still starts on Entry) |

See `decisions-log.md` for full decision history with alternatives.

## Integration Points

| System | Purpose | Protocol | Direction |
|--------|---------|----------|-----------|
| Frankfurter API (`api.frankfurter.dev/v1/latest`) | FX rates — latest only today; v1 also serves historical dates/series and v2 exists (see `decisions-log.md`) | HTTPS GET over Ktor | Outbound |
| SQLDelight DB | Persistence | SQL (async) | Internal |
| Ivy Wallet backup (ZIP+JSON) | Import | File read | Inbound |
| Linden backup (JSON) | Backup/restore | File read/write | Inbound/Outbound |

## Technical Constraints

| Constraint | Origin | Impact |
|------------|--------|--------|
| The first post-release `.sq` DDL change must add a migration | Tech | Schema is v1 with no `.sqm` files (pre-release migrations collapsed); ship `Schema.version = 2` + `migrations/2.sqm` + a v1→v2 test instead of deleting the local DB (reinstall / `~/.linden/linden.db`), which would wipe a published user's ledger |
| Accounts may be negative; entries never | Domain invariant | `initial_balance` has no CHECK (liabilities allowed); entry `amount >= 0` is CHECK-enforced since v2 |
| `:shared` Android compiles via `compileAndroidMain`, not `compileDebugKotlin` | AGP 9 KMP plugin | `compileDebugKotlin` only exists on `:androidApp` |
| Kover coverage only on JVM variant | Android runs device tests only | `koverVerifyJvm` (50% min) runs as part of `check` |
| `formatAmountCompact` not parseable by `parseAmount` | Design | Never use it to pre-fill edit fields |
| `accountsWithEntries` blocks currency change | Business rule | Can't change currency of an account with entries |

## Development Environment

```
Setup: ./gradlew build
Requirements: JDK 11+, Android SDK (compileSdk 37)
Local Dev: ./gradlew :androidApp:assembleDebug (install on a device/emulator)
Testing: ./gradlew :shared:jvmTest (or ./check.sh for everything)
```

## Deployment

```
Environment: Local (no CI/CD deployment)
Platform: Android (assembleDebug)
CI/CD: .github/workflows/check.yml runs ./gradlew check
Monitoring: N/A (local app)
```

## Onboarding Checklist

- [x] Know the primary tech stack (KMP, Compose Multiplatform, SQLDelight, Ktor)
- [x] Understand the architecture pattern (MVVM, sealed Screen navigation, composition root)
- [x] Know the key project directories and their purpose
- [x] Understand major technical decisions and rationale (money as minor units, sealed Entry, async SQLDelight)
- [x] Know integration points and dependencies (Frankfurter API, SQLDelight DB)
- [x] Be able to set up local development environment
- [x] Know how to run tests and deploy

## Related Files

- `business-domain.md` - Why this technical foundation exists
- `business-tech-bridge.md` - How business needs map to technical solutions
- `decisions-log.md` - Full decision history with context
- `living-notes.md` - Current gotchas, patterns, and technical debt
