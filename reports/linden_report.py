#!/usr/bin/env python3
"""Generate a monthly income/expense report (CSV) from a Linden backup.

Reads a zipped Linden backup (Settings -> Back up database in the app), converts
every income/expense entry into a reporting currency (default HKD) using
end-of-month FX rates fetched from Frankfurter (or a user-supplied rates file),
buckets each entry into a report column via the hardcoded category maps below,
and writes one CSV row per month.

Stdlib only (json, csv, zipfile, datetime, zoneinfo, urllib, argparse).
"""

import argparse
import calendar
import csv
import json
import os
import re
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from collections import defaultdict
from datetime import date, datetime, timedelta, timezone
from zoneinfo import ZoneInfo

# ---------------------------------------------------------------------------
# Category -> column mapping. EDIT THESE to match your Linden category names.
#
# Keys are Linden category names; values are report column names. An entry whose
# category is not listed (or has no category) falls back to "Misc" for income and
# "Other living expenses" for expenses, so the Gross totals always stay complete.
#
# A category name may appear on both sides (e.g. "Pension", "London Flat"): the
# entry's own type decides which map is consulted.
# ---------------------------------------------------------------------------

INCOME_CATEGORIES = {
    "Salary": "Salary",
    "PP Salary": "PP Salary",
    "Pension": "Pension",
    "Equity Sales": "Equity Sales",
    "Bond Sales": "Bond Sales",
    "London Flat": "London Flat",
    "Dividend Income": "Dividend Income",
    "Bonds": "Bonds",
    "Short Term Cash": "Short Term Cash",
    "Mortgage Offset": "Mortgage Offset",
    "Health Insurance": "Health Insurance",
}

EXPENSE_CATEGORIES = {
    "Tax": "Tax",
    "Education": "Education",
    "Mortgage Capital": "Mortgage Capital",
    "Mortgage Interest": "Mortgage Interest",
    "Bills": "Bills",
    "Other living expenses": "Other living expenses",
    "Groceries": "Groceries",
    "Health": "Health",
    "PP Cash": "PP Cash",
    "Resto + Food & Drinks": "Resto + Food & Drinks",
    "Holidays": "Holidays",
    "Mafi": "Mafi",
    "Transfer": "Transfer",
    "Pension": "Pension",
    "London Flat": "London Flat",
    "Exceptional": "Exceptional",
    "Equity": "Equity",
    "Fixed Income": "Fixed Income",
    "Commodities": "Commodities",
}

# Raw income columns (the derived Gross Income / Net Income are written before them).
INCOME_COLUMNS = [
    "Salary", "PP Salary", "Pension", "Equity Sales", "Bond Sales",
    "London Flat", "Dividend Income", "Bonds", "Short Term Cash",
    "Mortgage Offset", "Health Insurance", "Misc",
]

# Raw expense columns (Gross Expenditure / Expenditure - Investments precede them).
EXPENSE_COLUMNS = [
    "Tax", "Education", "Mortgage Capital", "Mortgage Interest", "Bills",
    "Other living expenses", "Groceries", "Health", "PP Cash",
    "Resto + Food & Drinks", "Holidays", "Mafi", "Transfer", "Pension",
    "London Flat", "Exceptional", "Equity", "Fixed Income", "Commodities",
]

CALC_COLUMNS = [
    "Cash Surplus", "Net Savings", "Net Savings - Divis", "Total Saved (% income)",
]

FX_COLUMNS = ["GBPUSD", "USDHKD", "EURUSD", "GBPHKD", "EURHKD"]

HEADER = (
    ["Month", "Gross Income", "Net Income"] + INCOME_COLUMNS
    + ["Gross Expenditure", "Expenditure - Investments"] + EXPENSE_COLUMNS
    + CALC_COLUMNS + FX_COLUMNS
)

# Reporting currency. All amounts are converted into this currency before summing.
REPORTING_CURRENCY = "HKD"

BACKUP_ENTRY_NAME = "linden-backup.json"

FRANKFURTER_URL = "https://api.frankfurter.dev/v1"

# Currencies always requested from Frankfurter: the reporting currency plus the
# three base currencies behind the report's FX columns. Any other currency that
# appears in the data is added automatically.
REQUIRED_SYMBOLS = {"GBP", "USD", "EUR", "HKD"}


# ---------------------------------------------------------------------------
# Time handling
# ---------------------------------------------------------------------------

def resolve_tz(name):
    """Resolve a Linden time-zone string to a tzinfo, falling back to UTC."""
    if not name:
        return timezone.utc
    if name in ("UTC", "Z", "GMT", "Etc/UTC", "Etc/GMT"):
        return timezone.utc
    offset = re.match(r"^(?:UTC)?([+-])(\d{1,2}):(\d{2})$", name)
    if offset:
        sign = 1 if offset.group(1) == "+" else -1
        hours = int(offset.group(2))
        minutes = int(offset.group(3))
        return timezone(sign * timedelta(hours=hours, minutes=minutes))
    try:
        return ZoneInfo(name)
    except Exception:
        return timezone.utc


def local_month(epoch_ms, tz_name):
    """The 'YYYY-MM' of an entry's epoch-millis timestamp in its own zone."""
    dt = datetime.fromtimestamp(epoch_ms / 1000.0, resolve_tz(tz_name))
    return f"{dt.year:04d}-{dt.month:02d}"


def parse_ym(value):
    """Parse 'YYYY-MM' into a (year, month) tuple."""
    match = re.fullmatch(r"(\d{4})-(\d{2})", value)
    if not match:
        raise ValueError(f"Expected a YYYY-MM month, got {value!r}")
    return int(match.group(1)), int(match.group(2))


def month_range(start, end):
    """Inclusive list of 'YYYY-MM' strings from start to end."""
    year, month = parse_ym(start)
    end_year, end_month = parse_ym(end)
    months = []
    while (year, month) <= (end_year, end_month):
        months.append(f"{year:04d}-{month:02d}")
        month += 1
        if month == 13:
            month = 1
            year += 1
    return months


# ---------------------------------------------------------------------------
# FX rates
# ---------------------------------------------------------------------------

def normalize_rates(raw):
    """Return a dict with GBPHKD/EURHKD derived, or None if `raw` is None."""
    if raw is None:
        return None
    rates = dict(raw)
    if "USDHKD" in rates:
        rates.setdefault("GBPHKD", rates.get("GBPUSD", 0.0) * rates["USDHKD"])
        rates.setdefault("EURHKD", rates.get("EURUSD", 0.0) * rates["USDHKD"])
    return rates


def rate_to_hkd(currency, rates):
    """HKD per 1 unit of `currency`, or raise KeyError when unresolvable."""
    if currency == REPORTING_CURRENCY:
        return 1.0
    if rates is None:
        raise KeyError(currency)
    if currency == "USD":
        return rates["USDHKD"]
    if currency == "GBP":
        return rates["GBPHKD"]
    if currency == "EUR":
        return rates["EURHKD"]
    direct = rates.get(currency + "HKD")
    if direct is not None:
        return direct
    raise KeyError(currency)


# ---------------------------------------------------------------------------
# Frankfurter fetch
# ---------------------------------------------------------------------------

def frankfurter_url(date_iso, symbols):
    query = urllib.parse.urlencode({"base": "EUR", "symbols": ",".join(sorted(symbols))})
    return f"{FRANKFURTER_URL}/{date_iso}?{query}"


def ssl_context():
    """An SSL context using a discovered CA bundle.

    A stock python.org install on macOS has no bundled certificates, so
    `urllib` cannot verify HTTPS by default. Fall back to the system/Homebrew
    bundle (or certifi, if installed) so the Frankfurter fetch works anywhere.
    """
    candidates = [path for path in [os.environ.get("SSL_CERT_FILE")] if path]
    candidates.extend([
        "/etc/ssl/cert.pem",                    # macOS system bundle
        "/opt/homebrew/etc/openssl@3/cert.pem",  # Homebrew (Apple Silicon)
        "/usr/local/etc/openssl@3/cert.pem",     # Homebrew (Intel)
        "/etc/ssl/certs/ca-certificates.crt",    # Debian/Ubuntu
    ])
    try:
        import certifi
        candidates.append(certifi.where())
    except ImportError:
        pass
    for path in candidates:
        if os.path.exists(path):
            return ssl.create_default_context(cafile=path)
    return ssl.create_default_context()


def fetch_eur_rates(date_iso, symbols):
    """Fetch Frankfurter rates ('X per EUR') for the given date and symbols."""
    with urllib.request.urlopen(frankfurter_url(date_iso, symbols), timeout=30, context=ssl_context()) as response:
        return json.load(response)["rates"]


def to_supply_rates(eur_rates):
    """Convert 'X per EUR' rates into the report's supply shape.

    Returns GBPUSD, USDHKD, EURUSD plus a '<CUR>HKD' rate for every other
    currency. Raises KeyError if HKD, USD or GBP is missing.
    """
    hkd = eur_rates["HKD"]
    usd = eur_rates["USD"]
    gbp = eur_rates["GBP"]
    supply = {
        "USDHKD": hkd / usd,
        "GBPUSD": usd / gbp,
        "EURUSD": usd,
    }
    for symbol, rate in eur_rates.items():
        if symbol not in ("EUR", "USD", "GBP", "HKD"):
            supply[symbol + "HKD"] = hkd / rate
    return supply


def fetch_supply_rates(date_iso, symbols):
    """Fetch and triangulate a date's rates; return None (with a warning) on failure."""
    try:
        return to_supply_rates(fetch_eur_rates(date_iso, symbols))
    except Exception as exc:  # network/HTTP/JSON/symbol errors degrade to no rates
        print(f"{date_iso}: FX fetch failed ({exc}); non-HKD entries will be excluded", file=sys.stderr)
        return None


def end_of_month(month):
    """The last calendar day of a 'YYYY-MM' month."""
    year, mon = parse_ym(month)
    return date(year, mon, calendar.monthrange(year, mon)[1])


def rate_date_for(month, today=None):
    """The Frankfurter date for a month: its last day, clamped to today."""
    today = today if today is not None else date.today()
    return min(end_of_month(month), today)


def symbols_for(data, month_keys):
    """All account currencies for requested months, plus the required symbols."""
    accounts = index_by_id(data.get("accounts", []))
    month_set = set(month_keys)
    currencies = set(REQUIRED_SYMBOLS)
    for entry in data.get("entries", []):
        if entry.get("type") == "Transfer":
            continue
        if local_month(entry["createdAt"], entry.get("createdZone")) not in month_set:
            continue
        account = accounts.get(entry.get("accountId"))
        if account is not None:
            currencies.add(account["currency"])
    return currencies


def fetch_all_rates(month_keys, data):
    """Fetch end-of-month rates for every requested month, cached per date."""
    symbols = symbols_for(data, month_keys)
    today = date.today()
    cache = {}
    result = {}
    for month in month_keys:
        date_iso = rate_date_for(month, today).isoformat()
        key = (date_iso, tuple(sorted(symbols)))
        if key not in cache:
            cache[key] = fetch_supply_rates(date_iso, symbols)
        result[month] = cache[key]
    return result


def resolve_rates(month_keys, data, rates_path):
    """Return {month: raw rates dict or None}, from a manual file or Frankfurter."""
    if rates_path:
        manual = load_rates(rates_path)
        return {month: manual.get(month) for month in month_keys}
    return fetch_all_rates(month_keys, data)


# ---------------------------------------------------------------------------
# Backup I/O
# ---------------------------------------------------------------------------

def load_backup(path):
    """Read the zipped Linden backup and return its decoded JSON dict."""
    try:
        with zipfile.ZipFile(path) as archive:
            with archive.open(BACKUP_ENTRY_NAME) as handle:
                return json.load(handle)
    except FileNotFoundError:
        raise SystemExit(f"Backup not found: {path}")
    except KeyError:
        raise SystemExit(f"{path} does not contain {BACKUP_ENTRY_NAME}")
    except zipfile.BadZipFile:
        raise SystemExit(f"{path} is not a valid zip archive")


def load_rates(path):
    """Read the per-month FX config; returns a { 'YYYY-MM': {rate} } dict."""
    try:
        with open(path) as handle:
            config = json.load(handle)
    except FileNotFoundError:
        raise SystemExit(f"Rates config not found: {path}")
    except json.JSONDecodeError as exc:
        raise SystemExit(f"Invalid rates config {path}: {exc}")
    if isinstance(config, dict) and "months" in config:
        return config["months"]
    return config


def index_by_id(rows):
    """Index a list of dicts by their 'id' key."""
    return {row["id"]: row for row in rows}


# ---------------------------------------------------------------------------
# Report construction
# ---------------------------------------------------------------------------

def column_for(entry_type, category_name):
    if entry_type == "Income":
        return INCOME_CATEGORIES.get(category_name, "Misc")
    return EXPENSE_CATEGORIES.get(category_name, "Other living expenses")


def build_report(data, rates_config, month_keys):
    """Build one dict-per-month of column values for the requested months.

    Returns (rows, warnings) where rows is a list of dicts keyed by column name
    (including "Month") and warnings is a list of human-readable strings.
    """
    accounts = index_by_id(data.get("accounts", []))
    categories = index_by_id(data.get("categories", []))

    entries_by_month = defaultdict(list)
    for entry in data.get("entries", []):
        if entry.get("type") == "Transfer":
            continue  # internal account-to-account moves are not income/expense
        entries_by_month[local_month(entry["createdAt"], entry.get("createdZone"))].append(entry)

    rows = []
    warnings = []
    for month in month_keys:
        rates = normalize_rates(rates_config.get(month))
        sums = {column: 0.0 for column in INCOME_COLUMNS + EXPENSE_COLUMNS}
        missing = set()
        for entry in entries_by_month.get(month, []):
            account = accounts.get(entry.get("accountId"))
            if account is None:
                continue
            category = categories.get(entry["categoryId"]) if entry.get("categoryId") else None
            column = column_for(entry["type"], category["name"] if category else None)
            try:
                rate = rate_to_hkd(account["currency"], rates)
            except KeyError:
                missing.add(account["currency"])
                continue
            sums[column] += (entry["amount"] / 100.0) * rate

        if missing:
            warnings.append(
                f"{month}: no FX rate for {', '.join(sorted(missing))}; "
                "those entries were excluded"
            )
        rows.append(build_row(month, sums, rates))

    return rows, warnings


def build_row(month, sums, rates):
    """Compute derived columns and assemble the ordered dict for one month."""
    gross_income = sum(sums[c] for c in INCOME_COLUMNS)
    tax = sums["Tax"]
    net_income = gross_income - tax

    gross_expenditure = sum(sums[c] for c in EXPENSE_COLUMNS)
    investments = sums["Equity"] + sums["Fixed Income"] + sums["Commodities"]
    expenditure_ex_invest = gross_expenditure - investments

    net_savings = net_income - expenditure_ex_invest
    net_savings_divis = net_savings - sums["Dividend Income"]
    total_saved = (net_savings / net_income * 100.0) if net_income > 0 else None

    row = {"Month": month}
    row["Gross Income"] = gross_income
    row["Net Income"] = net_income
    row.update(sums)
    row["Gross Expenditure"] = gross_expenditure
    row["Expenditure - Investments"] = expenditure_ex_invest
    row["Cash Surplus"] = net_income - gross_expenditure
    row["Net Savings"] = net_savings
    row["Net Savings - Divis"] = net_savings_divis
    row["Total Saved (% income)"] = total_saved
    for column in FX_COLUMNS:
        row[column] = rates.get(column) if rates else None
    return row


# ---------------------------------------------------------------------------
# Formatting & output
# ---------------------------------------------------------------------------

def fmt_money(value):
    if value is None:
        return ""
    if abs(value) < 0.005:
        value = 0.0
    return f"{value:.2f}"


def fmt_rate(value):
    if value is None:
        return ""
    return f"{value:.6f}".rstrip("0").rstrip(".")


def fmt_cell(column, value):
    if column in FX_COLUMNS:
        return fmt_rate(value)
    if column == "Total Saved (% income)":
        return fmt_money(value)
    return fmt_money(value)


def write_csv(rows, output):
    writer = csv.writer(output, lineterminator="\n")
    writer.writerow(HEADER)
    for row in rows:
        writer.writerow([row["Month"]] + [fmt_cell(c, row.get(c)) for c in HEADER[1:]])


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def determine_months(data, args):
    present = sorted(
        {local_month(e["createdAt"], e.get("createdZone")) for e in data.get("entries", [])}
    )
    if args.months:
        return sorted(set(args.months))
    if args.from_month and args.to_month:
        return month_range(args.from_month, args.to_month)
    if args.from_month:
        return month_range(args.from_month, present[-1]) if present else [args.from_month]
    if args.to_month:
        return month_range(present[0], args.to_month) if present else [args.to_month]
    return present


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Generate a monthly income/expense CSV report from a Linden backup.",
    )
    parser.add_argument("--backup", required=True, help="Path to the zipped Linden backup.")
    parser.add_argument(
        "--rates",
        help="Optional manual per-month FX rates JSON. When omitted, rates are "
        "fetched from Frankfurter at each month's end.",
    )
    parser.add_argument("--from", dest="from_month", metavar="YYYY-MM", help="First month to report.")
    parser.add_argument("--to", dest="to_month", metavar="YYYY-MM", help="Last month to report.")
    parser.add_argument("--months", nargs="*", metavar="YYYY-MM", help="Explicit list of months.")
    parser.add_argument("-o", "--output", help="Output CSV path (default: stdout).")
    args = parser.parse_args(argv)

    data = load_backup(args.backup)
    month_keys = determine_months(data, args)
    month_rates = resolve_rates(month_keys, data, args.rates)

    rows, warnings = build_report(data, month_rates, month_keys)
    for warning in warnings:
        print(warning, file=sys.stderr)

    if args.output:
        with open(args.output, "w", newline="") as handle:
            write_csv(rows, handle)
    else:
        write_csv(rows, sys.stdout)


if __name__ == "__main__":
    main()
