# Linden monthly report

A standalone Python 3 script that turns a Linden backup into a monthly
income/expense CSV — one row per month — suitable for a spreadsheet.

Stdlib only (`json`, `csv`, `zipfile`, `datetime`, `zoneinfo`, `argparse`);
no third-party dependencies and no build step.

## Getting your data

In the Android app, go to **Settings → Back up database** and save the backup
(a `.zip` containing `linden-backup.json`). That file is the input.

## Usage

```bash
python3 linden_report.py \
    --backup linden-backup.zip \
    --from 2026-01 --to 2026-12 \
    -o report.csv
```

Options:

| Flag | Meaning |
|------|---------|
| `--backup PATH` | The zipped Linden backup (required). |
| `--rates PATH` | Optional manual per-month FX rates JSON. When omitted, rates are fetched from Frankfurter at each month's end. |
| `--from YYYY-MM` | First month to report. |
| `--to YYYY-MM` | Last month to report (inclusive). |
| `--months YYYY-MM …` | Explicit list of months (overrides `--from`/`--to`). |
| `-o, --output PATH` | Output CSV path (defaults to stdout). |

With no month flags, every month that has entries is reported, oldest first.
Requested-but-empty months still get a row (zeros).

## FX rates

By default the script fetches rates automatically from
[Frankfurter](https://frankfurter.dev/) (the same source the app uses). For each
reported month it requests the **last calendar day of the month**; Frankfurter
settles weekends and holidays onto the prior business day, so a month gets its
true end-of-month rate. The current (unfinished) month is clamped to today.

* Base is `EUR`; the symbols requested are every currency present in your
  entries plus `GBP, USD, EUR, HKD`.
* The five FX columns are triangulated from the returned EUR rates:
  `USDHKD = HKD/USD`, `GBPUSD = USD/GBP`, `EURUSD = USD/EUR`,
  `GBPHKD = HKD/GBP`, `EURHKD = HKD/EUR`.
* Any other currency `X` converts at `XHKD = HKD/X` automatically.

A fetch failure (offline, no certificate, …) is reported on stderr and that
month's non-HKD entries are excluded, so the row is never silently wrong.

### Manual override

Pass `--rates` to bypass the network and supply rates yourself; `GBPHKD` and
`EURHKD` are derived:

```json
{
  "months": {
    "2026-01": { "GBPUSD": 1.27, "USDHKD": 7.80, "EURUSD": 1.08 }
  }
}
```

* Supplied: `GBPUSD` (USD per GBP), `USDHKD` (HKD per USD), `EURUSD` (USD per EUR).
* Derived: `GBPHKD = GBPUSD × USDHKD`, `EURHKD = EURUSD × USDHKD`.
* `HKD` entries convert at `1.0`.
* Any other currency needs a direct `<CUR>HKD` rate, e.g. `"CHFHKD": 8.6`.

An entry in a currency with no resolvable rate is excluded and reported as a
warning on stderr, so the row is never silently wrong.

## Category mapping

Categories are mapped to columns in two hardcoded dicts at the top of
`linden_report.py` (`INCOME_CATEGORIES` and `EXPENSE_CATEGORIES`). Edit the keys
to your Linden category names; the values are the report column names.

* Income entries whose category is unmapped fall back to `Misc`.
* Expense entries whose category is unmapped fall back to `Other living expenses`.
* A name may appear on both sides (e.g. `Pension`, `London Flat`) — the entry's
  own type (income vs expense) decides which side it lands on.
* Internal transfers (Linden `Transfer` entries between your own accounts) are
  excluded; a *category* literally named `Transfer` still maps normally.

## Output columns and formulas

All amounts are converted to HKD (the reporting currency) and rounded to 2 dp.

* `Gross Income` = sum of the income columns.
* `Net Income` = `Gross Income` − `Tax`.
* `Gross Expenditure` = sum of the expense columns.
* `Expenditure - Investments` = `Gross Expenditure` − `Equity` − `Fixed Income` − `Commodities`.
* `Cash Surplus` = `Net Income` − `Gross Expenditure`.
* `Net Savings` = `Net Income` − (`Expenditure - Investments`).
* `Net Savings - Divis` = `Net Savings` − `Dividend Income`.
* `Total Saved (% income)` = `Net Savings / Net Income × 100` (blank when `Net Income ≤ 0`).

The FX columns (`GBPUSD`, `USDHKD`, `EURUSD`, `GBPHKD`, `EURHKD`) echo the rates
used for that month.

Note: money math here uses Python floats (fine for a monthly report); the app
itself stores money as exact integer minor units. Rates print with up to 6
decimal places, trailing zeros trimmed.

## Tests

```bash
cd reports && python3 -m unittest -v
```
