import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import rooms


class RoomTests(unittest.TestCase):
    source = "https://jwc.shiep.edu.cn/_upload/article/files/sample.xls"
    sample_rows = [("101", "星期日", "1-1", "[2-4]双", "杨浦校区")]

    def snapshot(self, term):
        return {"schemaVersion": 1, "academicYear": "2025-2026", "termNumber": term,
                "source": self.source, **rooms.convert(self.sample_rows)}

    def test_week_suffix_applies_only_to_its_range(self):
        self.assertEqual(rooms.week_numbers("[1-4],[6-8]双,11,[13-17]单"),
                         {1, 2, 3, 4, 6, 8, 11, 13, 15, 17})
        for invalid in ("[3-1]", "[1-6]x", "[2-2]单", ""):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                rooms.week_numbers(invalid)

    def test_multiple_rooms_infer_campus_and_union_identical_periods(self):
        schedule = rooms.convert([
            ("A101,(临港)B205", "星期一", "3-4", "3", ""),
            ("A101", "星期一", "3-4", "[1-3]", "杨浦校区"),
            ("A101", "星期一", "4-5", "6", "杨浦校区"),
            ("停课", "", "", "", ""),
            ("线上课", "", "", "", ""),
            ("具体安排咨询开课学院或任课教师", "", "", "", ""),
            ("待定12", "", "", "", ""),
        ])
        self.assertEqual(schedule["excludedRows"], {"cancelled": 1, "online": 1, "unspecified": 2})
        self.assertEqual(schedule["rooms"], [
            {"campus": "临港校区", "name": "B205", "meetings": [
                {"weekday": 1, "startPeriod": 3, "endPeriod": 4, "weeks": [3]}]},
            {"campus": "杨浦校区", "name": "A101", "meetings": [
                {"weekday": 1, "startPeriod": 3, "endPeriod": 4, "weeks": [1, 2, 3]},
                {"weekday": 1, "startPeriod": 4, "endPeriod": 5, "weeks": [6]}]},
        ])

    def test_ambiguous_campus_is_not_guessed(self):
        with self.assertRaisesRegex(ValueError, "Cannot determine campus"):
            rooms.convert([("101", "星期日", "1-1", "2", campus)
                           for campus in ("临港校区", "杨浦校区", "")])

    def test_spring_virtual_locations_keep_physical_simulation_lab(self):
        for location in ("临港线上课2", "临港虚拟教室"):
            self.assertEqual(rooms.exclusion(location), "online")
        self.assertIsNone(rooms.exclusion("电计楼B104(虚拟仿真实验室)"))

    def test_offline_archive_survives_and_unchanged_url_skips_download(self):
        with tempfile.TemporaryDirectory() as tmp:
            archive = Path(tmp)
            for term in (1, 2):
                path = archive / "2025-2026" / f"{term}.json"
                path.parent.mkdir(exist_ok=True)
                path.write_text(json.dumps(self.snapshot(term)))
            with patch.object(rooms, "ROOMS", archive), \
                 patch.object(rooms, "discover", return_value={("2025-2026", 2): self.source}), \
                 patch.object(rooms, "fetch", side_effect=AssertionError("unexpected download")):
                rooms.sync(refresh=False)
            self.assertEqual(json.loads((archive / "index.json").read_text())["terms"], [
                {"academicYear": "2025-2026", "termNumber": 1},
                {"academicYear": "2025-2026", "termNumber": 2}])

    def test_invalid_snapshot_is_repaired_only_when_source_is_listed(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(rooms, "ROOMS", Path(tmp)):
            path = Path(tmp) / "2025-2026" / "1.json"
            path.parent.mkdir()
            invalid = self.snapshot(1)
            invalid["rooms"][0]["meetings"][0]["weeks"] = [0]
            path.write_text(json.dumps(invalid))
            with patch.object(rooms, "discover", return_value={}):
                with self.assertRaisesRegex(ValueError, "Invalid archived room data"):
                    rooms.sync(refresh=True)
            self.assertFalse((Path(tmp) / "index.json").exists())
            with patch.object(rooms, "discover", return_value={("2025-2026", 1): self.source}), \
                 patch.object(rooms, "fetch", return_value=b"workbook") as fetch, \
                 patch.object(rooms, "workbook_rows", return_value=self.sample_rows):
                rooms.sync(refresh=False)
            fetch.assert_called_once_with(self.source)
            self.assertEqual(json.loads(path.read_text()), self.snapshot(1))
            self.assertIn('"weeks": [2, 4]', path.read_text())

    def test_inventory_joins_registered_and_scheduled_rooms_by_campus_and_term(self):
        with tempfile.TemporaryDirectory() as tmp:
            archive = Path(tmp) / "rooms"
            source = Path(tmp) / "registers.json"
            register = {"academicYear": "2025-2026",
                        "termNumber": 2, "campus": "临港校区", "names": ["101", "501"]}
            source.write_text(json.dumps([register]))
            for term, campus in [(1, "杨浦校区"), (2, "临港校区")]:
                term_path = archive / "2025-2026" / f"{term}.json"
                term_path.parent.mkdir(parents=True, exist_ok=True)
                document = self.snapshot(term)
                document["rooms"][0]["campus"] = campus
                term_path.write_text(json.dumps(document))

            with patch.object(rooms, "ROOMS", archive), patch.object(rooms, "ROOM_REGISTERS", source), \
                 patch.object(rooms, "discover", return_value={("2025-2026", 2): self.source}), \
                 patch.object(rooms, "fetch", side_effect=AssertionError("unexpected download")):
                rooms.sync(refresh=False)
            inventory = json.loads((archive / "inventory.json").read_text())
            t1, t2 = ({"academicYear": "2025-2026", "termNumber": n} for n in (1, 2))
            self.assertEqual(inventory, {"schemaVersion": 1, "rooms": [
                {"campus": "临港校区", "name": "101", "terms": [t2]},
                {"campus": "临港校区", "name": "501", "terms": [t2]},
                {"campus": "杨浦校区", "name": "101", "terms": [t1]},
            ]})
            self.assertEqual(len(json.loads(term_path.read_text())["rooms"]), 1)
