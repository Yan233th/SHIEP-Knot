"""Read the JWC teaching-services catalog and its room-use workbooks."""

import json
import re
import sys
import unicodedata
from collections import Counter, defaultdict
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlsplit

from public_data import check, fetch, write_json


CATALOG = "https://jwc.shiep.edu.cn/226/list.htm"
SPRING_2026 = ("https://jwc.shiep.edu.cn/_upload/article/files/3f/07/4bdf0e69491caa41f6f1669612f1/"
               "b4c7d616-69c9-4d22-aebb-a8283ab20036.xls")
ROOMS = Path(__file__).resolve().parents[1] / "docs" / "data" / "rooms"
ROOM_REGISTERS = Path(__file__).resolve().parents[1] / "sources" / "room-registers.json"
COLUMNS = ("使用教室", "星期", "节次", "周次", "校区")


class CatalogLinks(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = []
        self.active = None

    def handle_starttag(self, tag, attrs):
        if tag == "a":
            self.active = (dict(attrs), [])

    def handle_data(self, data):
        if self.active is not None:
            self.active[1].append(data)

    def handle_endtag(self, tag):
        if tag == "a" and self.active is not None:
            attrs, parts = self.active
            self.links.append((attrs, "".join(parts)))
            self.active = None


def official(page, href):
    url = urljoin(page, href)
    parsed = urlsplit(url)
    check(parsed.scheme == "https" and parsed.netloc == urlsplit(CATALOG).netloc,
          f"Unexpected room catalog URL: {url}")
    return url


def discover():
    terms = {}
    visited = set()
    page = CATALOG
    while page:
        check(page not in visited, f"Room catalog pagination loop: {page}")
        visited.add(page)
        links = CatalogLinks()
        links.feed(fetch(page).decode("utf-8-sig"))
        links.close()
        next_page = None
        for attrs, text in links.links:
            href = attrs.get("href", "")
            if "next" in attrs.get("class", "").split() and href and not href.startswith("javascript:"):
                next_page = official(page, href)
            title = re.sub(r"\s+", "", unicodedata.normalize("NFKC", text))
            if "教室使用情况" not in title and "排课表" not in title:
                continue
            match = re.search(r"(\d{4})[-—－]?(\d{4})学年第([一二12])学期", title)
            check(match and int(match[2]) == int(match[1]) + 1, f"Unrecognized room catalog entry: {text.strip()}")
            year = f"{match[1]}-{match[2]}"
            term = 1 if match[3] in ("一", "1") else 2
            source = official(page, href)
            path = urlsplit(source).path
            check(path.startswith("/_upload/article/files/") and path.endswith(".xls"),
                  f"Expected a room-use XLS attachment: {source}")
            check(terms.get((year, term), source) == source, f"Multiple room workbooks for {year} term {term}")
            terms[year, term] = source
        page = next_page
    check(terms, "No room-use workbooks found in the teaching-services catalog")
    # The March 26 teaching observation notice links the spring workbook separately.
    terms.setdefault(("2025-2026", 2), SPRING_2026)
    return terms


def week_numbers(text):
    weeks = set()
    for token in text.split(","):
        match = re.fullmatch(r"(?:\[(\d+)-(\d+)\]|(\d+))([单双]?)", token.strip())
        check(match, f"Unrecognized teaching weeks: {text}")
        first = int(match[1] or match[3])
        last = int(match[2] or match[3])
        check(1 <= first <= last <= 53, f"Invalid teaching weeks: {text}")
        parity = {"单": 1, "双": 0}.get(match[4])
        segment = {week for week in range(first, last + 1) if parity is None or week % 2 == parity}
        check(segment, f"Empty teaching-week segment: {token}")
        weeks.update(segment)
    return weeks


def workbook_rows(raw, source):
    import xlrd

    book = xlrd.open_workbook(file_contents=raw, on_demand=True)
    try:
        if source == SPRING_2026:
            # Only these tabs contain timetables. Each row identifies its own campus.
            sheets = [book.sheet_by_name(name) for name in ("临港校区", "杨浦校区")]
            columns = ("地点", *COLUMNS[1:])
        else:
            sheets = book.sheets()
            columns = COLUMNS
        for sheet in sheets:
            if not sheet.nrows:
                continue
            headers = [str(value).strip() for value in sheet.row_values(0)]
            check(all(headers.count(column) == 1 for column in columns),
                  f"Missing or duplicate room-use columns in sheet {sheet.name!r}")
            cols = [headers.index(column) for column in columns]
            for i in range(1, sheet.nrows):
                values = sheet.row_values(i)
                if any(value != "" for value in values):
                    yield [unicodedata.normalize("NFKC", format(values[col], "g") if isinstance(values[col], float)
                                                 else str(values[col])).strip() for col in cols]
    finally:
        book.release_resources()


def exclusion(location):
    if location == "停课":
        return "cancelled"
    if location.endswith("线上课") or location in {"临港线上课2", "临港虚拟教室"}:
        return "online"
    if (not location or re.fullmatch(r"待定\d*", location)
            or location in {"具体安排咨询开课学院或任课教师", "具体安排咨询开课学院或任课老师"}):
        return "unspecified"
    return None


def room_names(location, campus):
    for token in re.split("[,、]", location):
        name = token.strip()
        prefix = re.match(r"^\((临港|杨浦)\)", name)
        given_campus = campus
        if prefix:
            given_campus = prefix[1] + "校区"
            check(not campus or given_campus == campus, f"Conflicting campuses for {name}: {campus}")
            name = name[prefix.end():].strip()
        check(name, f"Empty room name: {location}")
        yield name, given_campus


def convert(rows):
    campuses = defaultdict(set)
    slots = []
    excluded = Counter()
    for location, day, periods, weeks, campus in rows:
        reason = exclusion(location)
        if reason:
            excluded[reason] += 1
            continue
        weekday = re.fullmatch(r"星期([一二三四五六日天])", day)
        check(weekday, f"Unrecognized weekday: {day}")
        day_number = min(7, "一二三四五六日天".index(weekday[1]) + 1)
        interval = re.fullmatch(r"(\d+)-(\d+)", periods)
        check(interval and 1 <= int(interval[1]) <= int(interval[2]) <= 13,
              f"Invalid period interval: {periods}")
        occurrence = (day_number, int(interval[1]), int(interval[2]))
        active_weeks = week_numbers(weeks)
        for name, given_campus in room_names(location, campus):
            if given_campus:
                campuses[name].add(given_campus)
            slots.append((name, given_campus, occurrence, active_weeks))

    occupied = defaultdict(lambda: defaultdict(set))
    for name, campus, slot, weeks in slots:
        if not campus:
            check(len(campuses[name]) == 1, f"Cannot determine campus for room {name!r}")
            campus, = campuses[name]
        occupied[campus, name][slot].update(weeks)
    check(occupied, "The room workbook has no scheduled physical rooms")
    rooms = [{"campus": campus, "name": name, "meetings": [
        {"weekday": day, "startPeriod": first, "endPeriod": last, "weeks": sorted(weeks)}
        for (day, first, last), weeks in sorted(slots.items())
    ]} for (campus, name), slots in sorted(occupied.items())]
    return {"excludedRows": dict(sorted(excluded.items())), "rooms": rooms}


def validate(data, year, term):
    def integer(value, first, last):
        return type(value) is int and first <= value <= last

    check(type(data["schemaVersion"]) is int and data["schemaVersion"] == 1
          and data["academicYear"] == year and integer(data["termNumber"], 1, 2)
          and data["termNumber"] == term, "Unexpected room schema version or term")
    url = data["source"]
    check(url == official(CATALOG, url) and urlsplit(url).path.endswith(".xls"), "Invalid room workbook URL")
    excluded = data["excludedRows"]
    check(isinstance(excluded, dict) and excluded.keys() <= {"cancelled", "online", "unspecified"}
          and all(type(n) is int and n >= 0 for n in excluded.values()), "Invalid exclusion counts")
    check(isinstance(data["rooms"], list) and data["rooms"], "Empty room inventory")
    seen = set()
    for room in data["rooms"]:
        key = room["campus"], room["name"]
        check(all(isinstance(v, str) and v.strip() for v in key) and key not in seen,
              "Missing or duplicate room identity")
        seen.add(key)
        check(isinstance(room["meetings"], list) and room["meetings"], f"No meetings for {key}")
        for meeting in room["meetings"]:
            check(integer(meeting["weekday"], 1, 7) and integer(meeting["startPeriod"], 1, 13)
                  and integer(meeting["endPeriod"], meeting["startPeriod"], 13), f"Invalid slot for {key}")
            weeks = meeting["weeks"]
            check(isinstance(weeks, list) and weeks and all(integer(w, 1, 53) for w in weeks)
                  and weeks == sorted(set(weeks)), f"Invalid teaching weeks for {key}")


def registered_rooms():
    inventory = defaultdict(set)
    for source in json.loads(ROOM_REGISTERS.read_text(encoding="utf-8")):
        check(set(source) == {"academicYear", "termNumber", "campus", "names"},
              "Room registers accept only the term, campus and room names")
        year, term, campus = source["academicYear"], source["termNumber"], source["campus"]
        match = re.fullmatch(r"(\d{4})-(\d{4})", year)
        check(match and int(match[2]) == int(match[1]) + 1 and type(term) is int and term in (1, 2),
              f"Invalid term in room register: {year} / {term}")
        names = source["names"]
        check(campus.strip() and isinstance(names, list) and names and len(names) == len(set(names))
              and all(isinstance(name, str) and name.strip() == name and name for name in names),
              f"Invalid room identities for {campus} in {year} term {term}")
        for name in names:
            inventory[campus, name].add((year, term))
    return inventory


def term_key(year, term):
    return {"academicYear": year, "termNumber": term}


def sync(refresh):
    catalog = discover()
    archived = {(p.parent.name, int(p.stem)): p for p in ROOMS.glob("????-????/[12].json")
                if re.fullmatch(r"\d{4}-\d{4}", p.parent.name)}
    pending = {}
    inventory = registered_rooms()
    terms = sorted(catalog.keys() | archived.keys())
    for year, term in terms:
        source = catalog.get((year, term))
        path = ROOMS / year / f"{term}.json"
        data = None
        if (year, term) in archived and (not refresh or source is None):
            try:
                data = json.loads(path.read_text(encoding="utf-8"))
                validate(data, year, term)
            except (AttributeError, KeyError, TypeError, ValueError) as exc:
                if source is None:
                    raise ValueError(f"Invalid archived room data for {year} term {term}: {exc}") from exc
                print(f"{year} term {term} invalid local copy, rereading source: {exc}", file=sys.stderr)
                data = None
            else:
                if source is None or source == data["source"]:
                    print(f"{year} term {term} rooms {'archived' if source is None else 'current'}")
                else:
                    data = None
        if data is None:
            data = {"schemaVersion": 1, **term_key(year, term), "source": source,
                    **convert(workbook_rows(fetch(source), source))}
            validate(data, year, term)
            pending[path] = data
        for room in data["rooms"]:
            inventory[room["campus"], room["name"]].add((year, term))
    for path, data in pending.items():
        write_json(path, data)
        print(f"{data['academicYear']} term {data['termNumber']}: {len(data['rooms'])} scheduled rooms")
    write_json(ROOMS / "inventory.json", {"schemaVersion": 1, "rooms": [
        {"campus": campus, "name": name, "terms": [term_key(*term) for term in sorted(observed)]}
        for (campus, name), observed in sorted(inventory.items())]})
    write_json(ROOMS / "index.json", {"schemaVersion": 1, "terms": [term_key(*term) for term in terms]})
