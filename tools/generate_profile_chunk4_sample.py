#!/usr/bin/env python3
"""Regenerate the 50,000-row CSV used by Chunk 4 profiling verification."""

import csv
from pathlib import Path

OUTPUT = Path(__file__).resolve().parents[1] / "PROFILE_CHUNK4_50000.csv"
ROW_COUNT = 50_000
HEADERS = [
    "id",
    "metric",
    "category",
    "mixed",
    "blank",
    "customer`); DROP TABLE users; --",
]
CATEGORIES = ("north", "south", "east", "west")


def main() -> None:
    with OUTPUT.open("w", encoding="utf-8", newline="") as csv_file:
        writer = csv.writer(csv_file, lineterminator="\n")
        writer.writerow(HEADERS)

        for row_number in range(1, ROW_COUNT + 1):
            metric = ((row_number - 1) % 2001) - 1000
            category = "" if row_number % 10 == 0 else CATEGORIES[row_number % 4]
            mixed = "unknown" if row_number == ROW_COUNT else str(row_number)

            writer.writerow(
                [row_number, metric, category, mixed, "", "safe"]
            )

    print(f"Created {OUTPUT} with {ROW_COUNT:,} data rows.")


if __name__ == "__main__":
    main()
