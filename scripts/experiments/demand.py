"""Audit paired weekly results from local, anonymous demand exports."""
import json
import sys
from datetime import date, timedelta
from pathlib import Path


def audit(path: Path) -> dict:
    data = json.loads(path.read_text(encoding="utf-8"))
    sales = data["sales"]
    if len(sales) != 56 or any(type(n) is not int or n < -1 for n in sales):
        raise ValueError("Expected 56 daily quantities")
    weeks = [sales[i:i + 7] for i in range(0, 56, 7)]
    cutoff = date.fromisoformat(data["cutoff"])
    rows = []
    regressions = []
    for i in range(4, 8):
        prior = weeks[i - 4:i]
        actual = weeks[i]
        if any(-1 in week for week in [*prior, actual]):
            continue
        start = (cutoff - timedelta(weeks=8 - i)).isoformat()
        average = [int(sum(column) / 4 + 0.5) for column in zip(*prior)]
        for history, prediction in [(1, prior[-1]), (4, average)]:
            # With one receipt and no carry-in, the weekly balance determines lost sales.
            bias = sum(prediction) - sum(actual)
            rows.append(dict(start=start, historyWeeks=history, bias=bias,
                             absoluteError=sum(abs(a - p) for a, p in zip(actual, prediction)),
                             shortage=max(0, -bias), remaining=max(0, bias)))
        if rows[-1]["shortage"] > rows[-2]["shortage"]:
            regressions.append(start)
    if rows != data["scores"]:
        raise ValueError(f"Java and offline totals differ for {path.name}")
    pairs = len(rows) // 2
    errors = [sum(r["absoluteError"] for r in rows[n::2]) for n in (0, 1)]
    missing = [sum(r["shortage"] for r in rows[n::2]) for n in (0, 1)]
    eligible = pairs == 4 and errors[0] > 0 and errors[1] * 10 <= errors[0] * 9 and missing[1] <= missing[0]
    return dict(file=path.name, pairs=pairs, excluded=4 - pairs, matched=True,
                mae=[round(n / (7 * pairs), 3) for n in errors] if pairs else None,
                shortage=missing, meetsThreshold=eligible, weeksWithMoreShortage=regressions, rows=rows)


if __name__ == "__main__":
    print(json.dumps([audit(Path(name)) for name in sys.argv[1:]], ensure_ascii=False, indent=2))
