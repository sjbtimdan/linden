#!/usr/bin/env python3
"""Unit tests for linden_report.

Run from the repo root:
    python3 -m unittest reports.test_linden_report
or from this directory:
    python3 -m unittest
"""

import io
import os
import sys
import unittest
import zipfile
from datetime import date, datetime, timezone

sys.path.insert(0, os.path.dirname(__file__))

import linden_report as report


def epoch_ms(year, month, day):
    return int(datetime(year, month, day, tzinfo=timezone.utc).timestamp() * 1000)


def entry(entry_id, type_, category_id, account_id, amount, month=1):
    return {
        "id": entry_id,
        "type": type_,
        "categoryId": category_id,
        "description": None,
        "accountId": account_id,
        "amount": amount,
        "toAccountId": None,
        "toAmount": None,
        "createdAt": epoch_ms(2026, month, 15),
        "createdZone": "UTC",
    }


def make_data(entries, categories, accounts):
    return {
        "formatVersion": 2,
        "accounts": accounts,
        "categories": categories,
        "entries": entries,
        "settings": [],
        "fxRates": [],
        "budgets": [],
    }


ACCOUNTS = [
    {"id": 1, "name": "UK Current", "currency": "GBP", "initialBalance": 0},
    {"id": 2, "name": "HK Savings", "currency": "HKD", "initialBalance": 0},
    {"id": 3, "name": "US Broker", "currency": "USD", "initialBalance": 0},
]

CATEGORIES = [
    {"id": 10, "name": "Salary", "type": "Income", "icon": None, "split": "AlwaysWant"},
    {"id": 11, "name": "Groceries", "type": "Expense", "icon": None, "split": "AlwaysWant"},
    {"id": 12, "name": "Bills", "type": "Expense", "icon": None, "split": "AlwaysWant"},
    {"id": 13, "name": "Dividend Income", "type": "Income", "icon": None, "split": "AlwaysWant"},
    {"id": 14, "name": "Tax", "type": "Expense", "icon": None, "split": "AlwaysWant"},
]

RATES = {"2026-01": {"GBPUSD": 1.25, "USDHKD": 7.80, "EURUSD": 1.08}}


class ReportTest(unittest.TestCase):
    def build_rows(self, entries):
        data = make_data(entries, CATEGORIES, ACCOUNTS)
        rows, warnings = report.build_report(data, RATES, ["2026-01"])
        return rows[0], warnings

    def test_converts_and_buckets_by_category(self):
        row, _ = self.build_rows([
            entry(1, "Income", 10, 1, 300000),   # Salary: GBP 3000.00
            entry(2, "Expense", 11, 2, 50000),   # Groceries: HKD 500.00
            entry(3, "Expense", 12, 2, 10000),   # Bills: HKD 100.00
            entry(4, "Income", 13, 3, 20000),    # Dividend Income: USD 200.00
            entry(5, "Expense", 14, 1, 40000),   # Tax: GBP 400.00
        ])

        # GBPHKD = 1.25 * 7.8 = 9.75; GBP 3000 -> 29250, GBP 400 -> 3900.
        self.assertAlmostEqual(row["Salary"], 29250.0, places=2)
        self.assertAlmostEqual(row["Groceries"], 500.0, places=2)
        self.assertAlmostEqual(row["Bills"], 100.0, places=2)
        self.assertAlmostEqual(row["Dividend Income"], 1560.0, places=2)
        self.assertAlmostEqual(row["Tax"], 3900.0, places=2)

    def test_derived_columns(self):
        row, _ = self.build_rows([
            entry(1, "Income", 10, 1, 300000),
            entry(2, "Expense", 11, 2, 50000),
            entry(3, "Expense", 12, 2, 10000),
            entry(4, "Income", 13, 3, 20000),
            entry(5, "Expense", 14, 1, 40000),
        ])

        self.assertAlmostEqual(row["Gross Income"], 30810.0, places=2)
        self.assertAlmostEqual(row["Net Income"], 26910.0, places=2)
        self.assertAlmostEqual(row["Gross Expenditure"], 4500.0, places=2)
        self.assertAlmostEqual(row["Expenditure - Investments"], 4500.0, places=2)
        self.assertAlmostEqual(row["Cash Surplus"], 22410.0, places=2)
        self.assertAlmostEqual(row["Net Savings"], 22410.0, places=2)
        self.assertAlmostEqual(row["Net Savings - Divis"], 20850.0, places=2)
        self.assertAlmostEqual(row["Total Saved (% income)"], 83.28, places=2)

    def test_fx_columns(self):
        row, _ = self.build_rows([entry(1, "Income", 10, 1, 300000)])
        self.assertEqual(row["GBPUSD"], 1.25)
        self.assertEqual(row["USDHKD"], 7.80)
        self.assertEqual(row["EURUSD"], 1.08)
        self.assertAlmostEqual(row["GBPHKD"], 9.75, places=3)
        self.assertAlmostEqual(row["EURHKD"], 8.424, places=3)

    def test_unmapped_categories_fall_back(self):
        data = make_data(
            [
                entry(1, "Income", 999, 1, 1000),   # unknown category -> Misc
                entry(2, "Expense", 998, 2, 2000),  # unknown category -> Other living expenses
            ],
            CATEGORIES,
            ACCOUNTS,
        )
        rows, _ = report.build_report(data, RATES, ["2026-01"])
        self.assertAlmostEqual(rows[0]["Misc"], 10.0 * 9.75, places=2)           # GBP 10.00
        self.assertAlmostEqual(rows[0]["Other living expenses"], 20.0, places=2)  # HKD 20.00

    def test_transfers_are_excluded(self):
        data = make_data(
            [
                entry(1, "Income", 10, 1, 300000),
                {
                    "id": 2, "type": "Transfer", "categoryId": None, "description": None,
                    "accountId": 1, "amount": 999999, "toAccountId": 2, "toAmount": 999999,
                    "createdAt": epoch_ms(2026, 1, 15), "createdZone": "UTC",
                },
            ],
            CATEGORIES,
            ACCOUNTS,
        )
        rows, _ = report.build_report(data, RATES, ["2026-01"])
        self.assertAlmostEqual(rows[0]["Gross Income"], 29250.0, places=2)

    def test_missing_rate_warns_and_excludes(self):
        data = make_data(
            [entry(1, "Expense", 11, 1, 1000)],  # GBP, but no rates provided
            CATEGORIES,
            ACCOUNTS,
        )
        rows, warnings = report.build_report(data, {}, ["2026-01"])
        self.assertEqual(rows[0]["Groceries"], 0.0)
        self.assertTrue(any("GBP" in w for w in warnings))

    def test_round_trips_through_zip(self):
        import json
        payload = make_data([entry(1, "Income", 10, 1, 300000)], CATEGORIES, ACCOUNTS)
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as archive:
            archive.writestr("linden-backup.json", json.dumps(payload))
        buf.seek(0)
        path = os.path.join(os.path.dirname(__file__), ".tmp-backup.zip")
        with open(path, "wb") as handle:
            handle.write(buf.read())
        try:
            loaded = report.load_backup(path)
            self.assertEqual(loaded["entries"][0]["amount"], 300000)
        finally:
            os.remove(path)


class FormatTest(unittest.TestCase):
    def test_money_and_rate_formatting(self):
        self.assertEqual(report.fmt_money(29250.0), "29250.00")
        self.assertEqual(report.fmt_money(-0.001), "0.00")
        self.assertEqual(report.fmt_money(None), "")
        self.assertEqual(report.fmt_rate(9.75), "9.75")
        self.assertEqual(report.fmt_rate(8.424), "8.424")
        self.assertEqual(report.fmt_rate(None), "")


class TimeTest(unittest.TestCase):
    def test_local_month_uses_entry_zone(self):
        # 2026-01-31 23:30 UTC is 2026-02-01 in UTC+8.
        stamp = int(datetime(2026, 1, 31, 23, 30, tzinfo=timezone.utc).timestamp() * 1000)
        self.assertEqual(report.local_month(stamp, "UTC"), "2026-01")
        self.assertEqual(report.local_month(stamp, "UTC+08:00"), "2026-02")

    def test_month_range(self):
        self.assertEqual(report.month_range("2026-11", "2027-02"), ["2026-11", "2026-12", "2027-01", "2027-02"])


class FrankfurterTest(unittest.TestCase):
    def test_to_supply_rates(self):
        supply = report.to_supply_rates(
            {"EUR": 1.0, "USD": 1.2, "GBP": 0.8, "HKD": 9.6, "CHF": 0.95}
        )
        self.assertEqual(supply["USDHKD"], 9.6 / 1.2)
        self.assertEqual(supply["GBPUSD"], 1.2 / 0.8)
        self.assertEqual(supply["EURUSD"], 1.2)
        self.assertAlmostEqual(supply["CHFHKD"], 9.6 / 0.95, places=5)
        self.assertNotIn("EURHKD", supply)
        self.assertNotIn("HKDHKD", supply)

    def test_supply_then_normalize(self):
        supply = report.to_supply_rates({"EUR": 1.0, "USD": 1.2, "GBP": 0.8, "HKD": 9.6})
        rates = report.normalize_rates(supply)
        self.assertAlmostEqual(rates["GBPHKD"], 9.6 / 0.8, places=5)   # GBPUSD * USDHKD
        self.assertAlmostEqual(rates["EURHKD"], 9.6, places=5)         # EURUSD * USDHKD
        self.assertEqual(report.rate_to_hkd("USD", rates), 9.6 / 1.2)
        self.assertEqual(report.rate_to_hkd("HKD", rates), 1.0)

    def test_frankfurter_url(self):
        url = report.frankfurter_url("2026-01-31", {"GBP", "USD", "HKD"})
        self.assertEqual(
            url,
            "https://api.frankfurter.dev/v1/2026-01-31?base=EUR&symbols=GBP%2CHKD%2CUSD",
        )

    def test_end_of_month(self):
        self.assertEqual(report.end_of_month("2026-01"), date(2026, 1, 31))
        self.assertEqual(report.end_of_month("2026-02"), date(2026, 2, 28))
        self.assertEqual(report.end_of_month("2024-02"), date(2024, 2, 29))

    def test_rate_date_for(self):
        self.assertEqual(report.rate_date_for("2026-01", today=date(2026, 2, 1)), date(2026, 1, 31))
        self.assertEqual(report.rate_date_for("2026-12", today=date(2026, 12, 27)), date(2026, 12, 27))
        self.assertEqual(report.rate_date_for("2026-06", today=date(2026, 1, 15)), date(2026, 1, 15))

    def test_symbols_for(self):
        accounts = [
            {"id": 1, "name": "UK", "currency": "GBP", "initialBalance": 0},
            {"id": 2, "name": "HK", "currency": "HKD", "initialBalance": 0},
            {"id": 4, "name": "CH", "currency": "CHF", "initialBalance": 0},
        ]
        entries = [
            entry(1, "Income", 10, 1, 1000),                     # GBP, Jan
            entry(2, "Expense", 11, 2, 1000),                    # HKD, Jan
            entry(3, "Expense", 11, 4, 1000),                    # CHF, Jan
            entry(4, "Income", 10, 1, 1000, month=2),            # GBP, Feb (excluded)
        ]
        data = make_data(entries, CATEGORIES, accounts)
        symbols = report.symbols_for(data, ["2026-01"])
        self.assertEqual(symbols, {"GBP", "USD", "EUR", "HKD", "CHF"})


if __name__ == "__main__":
    unittest.main()
