import json
import tempfile
import unittest
from datetime import date
from pathlib import Path
from unittest.mock import patch

import calendars


class CalendarSyncTest(unittest.TestCase):
    def test_offset_grid_and_winter_vacation_starting_on_sunday(self):
        cells = {"C3": "上学期2022年12月26日至2022年12月30日",
                 "L3": "下学期2023年1月9日至2023年1月10日",
                 "C5": "0", "J5": "25", "K5": "*2023年1月1日元旦",
                 "L5": "0", "S5": "8", "T5": "*1月9日开始上课",
                 "C6": "1", "L6": "1", "M6": "9", "N6": "10",
                 "C8": "寒假时间", "J8": "一", "D9": "2", "D10": " （2023年1月1日元旦）"}
        for column in ("C", "L"):
            for offset, title in enumerate([*"周一二三四五六日", "备注"]):
                cells[chr(ord(column) + offset) + "4"] = title
        cells.update({col + "6": str(day) for col, day in zip("DEFGH", range(26, 31))})
        with patch.object(calendars, "cells_from_xlsx", return_value=cells):
            _, events = calendars.parse_xlsx(b"", "2022-2023")
        self.assertEqual(events, [
            {"title": "元旦", "startDate": "2023-01-01", "endDate": "2023-01-01"},
            {"title": "寒假", "startDate": "2023-01-01", "endDate": "2023-01-02"},
        ])

    def test_month_names_only_at_visible_month_boundaries(self):
        self.assertTrue(calendars.day_matches("九", date(2026, 9, 1)))
        self.assertTrue(calendars.day_matches("九", date(2026, 9, 11), first_visible=True))
        self.assertFalse(calendars.day_matches("九", date(2026, 9, 15)))

    def test_incremental_sync_repairs_invalid_data_and_retains_unlisted_year(self):
        current = "2026-2027"
        prior = "2025-2026"
        original = json.loads((calendars.CALENDARS / f"{current}.json").read_text())
        prior_bytes = (calendars.CALENDARS / f"{prior}.json").read_bytes()
        source = original["source"]
        with tempfile.TemporaryDirectory() as temp, \
                patch.object(calendars, "CALENDARS", Path(temp)), \
                patch.object(calendars, "discover", return_value={current: source}), \
                patch.object(calendars, "fetch", return_value=b"workbook") as fetch, \
                patch.object(calendars, "parse_xlsx", return_value=(original["terms"], original["events"])):
            path = Path(temp) / f"{current}.json"
            path.write_text(json.dumps(dict(original, terms=[])))
            prior_path = Path(temp) / f"{prior}.json"
            prior_path.write_bytes(prior_bytes)
            calendars.sync(False)
            calendars.sync(False)
            fetch.assert_called_once_with(source)
            self.assertEqual(json.loads(path.read_text()), original)
            self.assertEqual(prior_path.read_bytes(), prior_bytes)
            self.assertEqual(json.loads((Path(temp) / "index.json").read_text())["academicYears"],
                             [prior, current])


if __name__ == "__main__":
    unittest.main()
