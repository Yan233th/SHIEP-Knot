"""Synchronize the public SHIEP calendar archive into docs/data."""

import io
import json
import re
import subprocess
import sys
import zipfile
from datetime import date, timedelta
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlsplit
from xml.etree import ElementTree as ET

from public_data import check, fetch, write_json

CATALOG = "https://xxgk.shiep.edu.cn/502/list.htm"
# Official attachments from announcements no longer listed in the catalog.
HISTORICAL = {
    "2022-2023": urljoin(CATALOG, "/_upload/article/files/44/dc/b6e9097f4346abcd64e2520c7323/"
                                 "f5e757ae-3957-4c20-85d0-118bda84865f.xlsx"),
    "2023-2024": urljoin(CATALOG, "/_upload/article/files/48/41/af1abf534c239cf7901a661577b7/"
                                 "91f5493b-e161-4bfb-a0ad-f56177641741.xlsx"),
}
CALENDARS = Path(__file__).resolve().parents[1] / "docs" / "data" / "calendar"
DAY = timedelta(days=1)
MONTHS = "一 二 三 四 五 六 七 八 九 十 十一 十二".split()


class Links(HTMLParser):
    def __init__(self, url):
        super().__init__()
        self.links = []
        self.url = url
        self.feed(fetch(url).decode("utf-8-sig"))
        self.close()

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "a" and attrs.get("href"):
            self.links.append((attrs, urljoin(self.url, attrs["href"])))


def official(url):
    parts = urlsplit(url)
    check(parts.scheme == "https" and parts.netloc == urlsplit(CATALOG).netloc,
          f"Unexpected source URL: {url}")
    return url


def discover():
    years = {}
    visited = set()
    page = CATALOG
    while page:
        check(page not in visited, f"Catalog pagination loop: {page}")
        visited.add(page)
        next_page = None
        for attrs, url in Links(page).links:
            title = attrs.get("title", "")
            if "学年" in title and "校历" in title:
                match = re.fullmatch(r"(\d{4})\s*[-—－]\s*(\d{4})学年上海电力大学校历", title.strip())
                check(match and int(match[2]) == int(match[1]) + 1, f"Unknown title: {title}")
                year = "-".join(match.groups())
                check(year not in years or years[year] == url, f"Conflicting entries for {year}")
                years[year] = official(url)
            if "next" in attrs.get("class", "").split() and not url.startswith("javascript:"):
                next_page = official(url)
        page = next_page
    check(years, "No academic years found in the catalog")
    return HISTORICAL | years


def attachment(url):
    suffix = Path(urlsplit(url).path).suffix.lower()
    if suffix in (".xlsx", ".pdf"):
        return url
    check(suffix == ".htm", f"Unknown attachment format: {url}")
    links = {link for _, link in Links(url).links if "/_upload/article/files/" in link}
    for ext in (".xlsx", ".pdf"):
        candidates = [link for link in links if urlsplit(link).path.lower().endswith(ext)]
        if candidates:
            check(len(candidates) == 1, f"Ambiguous {ext} attachments at {url}")
            return official(candidates[0])
    raise ValueError(f"No calendar attachment at {url}")


def cells_from_xlsx(raw):
    with zipfile.ZipFile(io.BytesIO(raw)) as book:
        strings = ["".join(s.itertext()) for s in ET.fromstring(book.read("xl/sharedStrings.xml"))]
        sheet = ET.fromstring(book.read("xl/worksheets/sheet1.xml"))
    cells = {}
    for cell in sheet.findall(".//{*}sheetData/{*}row/{*}c"):
        value = cell.findtext("{*}v")
        if value is not None:
            cells[cell.attrib["r"]] = strings[int(value)] if cell.get("t") == "s" else value
    return cells


def read_terms(text, year):
    matches = re.findall(r"([上下])学期(\d+)年(\d+)月(\d+)日至(\d+)年(\d+)月(\d+)日", text)
    check([m[0] for m in matches] == ["上", "下"], "Expected two term headings")
    terms = []
    for num, (_, *values) in enumerate(matches, 1):
        start = date(*map(int, values[:3]))
        end = date(*map(int, values[3:]))
        check(start.weekday() == 0 and start < end and start.year == int(year.split("-")[num - 1]),
              f"Unexpected term {num} dates: {start} to {end}")
        terms.append({"number": num, "week1Monday": start.isoformat(), "endDate": end.isoformat()})
    check(terms[0]["endDate"] < terms[1]["week1Monday"], "Overlapping terms")
    return terms


def day_matches(token, day, first_visible=False):
    return token == str(day.day) or (
        (first_visible or day.day == 1) and token == MONTHS[day.month - 1])


def week_grid(term, rows):
    monday = date.fromisoformat(term["week1Monday"])
    end = date.fromisoformat(term["endDate"])
    last_week = (end - monday).days // 7 + 1
    check(set(rows) == set(range(last_week + 1)), "Week numbers disagree with term bounds")
    for week, tokens in rows.items():
        first = monday + (week - 1) * 7 * DAY
        if week == 0:
            check(1 <= len(tokens) <= 7, "Invalid week zero")
            first = monday - len(tokens) * DAY
            term["week0StartDate"] = first.isoformat()
        length = min(7, ((monday - DAY if week == 0 else end) - first).days + 1)
        check(len(tokens) == length and all(day_matches(t, first + i * DAY, week == 0 and i == 0)
              for i, t in enumerate(tokens)), f"Calendar grid disagrees at {first}: {tokens}")


def notes_events(notes, term):
    events = []
    monday = date.fromisoformat(term["week1Monday"])
    for item in re.sub(r"\s+", "", notes).strip("*").split("*"):
        match = re.fullmatch(r"(?:(\d{4})年)?(\d{1,2})月(\d{1,2})日(.+)", item)
        check(match, f"Unrecognized calendar note: {item}")
        year, month, day, name = match.groups()
        d = date(int(year) if year else monday.year + (int(month) < monday.month),
                 int(month), int(day))
        if name == "开始上课":
            check(d == monday, f"Start-of-classes note conflicts with {monday}")
        else:
            events.append(event(name, d, d))
    return events


def event(title, start, end):
    return {"title": title, "startDate": start.isoformat(), "endDate": end.isoformat()}


def parse_xlsx(raw, year):
    cells = cells_from_xlsx(raw)
    terms = read_terms(" ".join(cells.values()), year)
    events = []
    headers = sorted(k for k, value in cells.items() if value == "周" and re.fullmatch(r"[A-Z]\d+", k))
    check(len(headers) == 2, "Expected two teaching week grids")
    for term, header in zip(terms, headers):
        number_col, header_row = header[0], header[1:]
        days = [chr(ord(number_col) + n) for n in range(1, 8)]
        note_col = chr(ord(number_col) + 8)
        check([cells.get(col + header_row) for col in [*days, note_col]] == [*"一二三四五六日", "备注"],
              f"Unexpected weekday headers at {header}")
        rows = {}
        for key, num in cells.items():
            if re.fullmatch(number_col + r"\d+", key) and num.isdigit():
                row = key[1:]
                tokens = [cells.get(col + row) for col in days]
                # Week zero ends Sunday. The last teaching week starts Monday.
                present = [t for t in tokens if t is not None]
                expected = ([None] * (7 - len(present)) + present if num == "0"
                            else present + [None] * (7 - len(present)))
                check(tokens == expected and int(num) not in rows, f"Invalid week cells at {key}")
                rows[int(num)] = present
                if num == "0":
                    events.extend(notes_events(cells[note_col + row], term))
        week_grid(term, rows)
    # The winter vacation uses the same weekday columns below the term grid.
    number_col = headers[0][0]
    days = [chr(ord(number_col) + n) for n in range(1, 8)]
    labels = [int(k[1:]) for k, v in cells.items() if v in ("寒假时间", "寒假") and k.startswith(number_col)]
    check(labels, "Missing winter vacation grid")
    lower = date.fromisoformat(terms[0]["endDate"]) + DAY
    upper = date.fromisoformat(terms[1]["week0StartDate"])
    vacation = []
    for row in range(min(labels), max(int(re.search(r"\d+$", k)[0]) for k in cells) + 1):
        for col in [number_col, *days]:
            value = cells.get(col + str(row), "").strip()
            if value.startswith("（") and value.endswith("）"):
                for item in notes_events(value[1:-1].replace("，", "*"), terms[0]):
                    if item not in events:
                        events.append(item)
            elif col != number_col and value:
                weekday = days.index(col)
                d = (vacation[-1] + DAY if vacation else
                     lower + (weekday - lower.weekday()) % 7 * DAY)
                check(d < upper and weekday == d.weekday() and day_matches(value, d, not vacation),
                      f"Unexpected vacation cell {col}{row}: {value}")
                vacation.append(d)
    check(vacation, "Empty winter vacation grid")
    events.append(event("寒假", vacation[0], vacation[-1]))
    return terms, events


def parse_pdf(raw, year):
    text = subprocess.run(["pdftotext", "-raw", "-", "-"], input=raw,
                          stdout=subprocess.PIPE, check=True).stdout.decode()
    terms = read_terms(text, year)
    notes = re.findall(r"^0 ([^*\n]+)(\*.*?)(?=^\d+ )", text, re.M | re.S)
    check(len(notes) == 2, "Unknown PDF calendar layout")
    grids = [{0: days.split()} for days, _ in notes]
    for row in text.splitlines():
        if not re.match(r"^[1-9]\d* ", row):
            continue
        fields = row.split()
        week = int(fields[0])
        check(week not in grids[0], f"Duplicate PDF week: {week}")
        start = date.fromisoformat(terms[0]["week1Monday"]) + (week - 1) * 7 * DAY
        count = min(7, (date.fromisoformat(terms[0]["endDate"]) - start).days + 1)
        check(count > 0 and fields[count + 1:count + 2] == [str(week)], f"Invalid PDF row: {row}")
        grids[0][week] = fields[1:count + 1]
        grids[1][week] = fields[count + 2:]
    events = []
    for term, grid, (_, note) in zip(terms, grids, notes):
        week_grid(term, grid)
        events.extend(notes_events(note, term))
    return terms, events


def validate_calendar(year, data):
    def iso(value):
        parsed = date.fromisoformat(value)
        check(parsed.isoformat() == value, f"Expected YYYY-MM-DD, got {value!r}")
        return parsed

    check(type(data["schemaVersion"]) is int and data["schemaVersion"] == 1
          and data["academicYear"] == year, "Unexpected version or year")
    official(data["source"])
    terms = data["terms"]
    check(isinstance(terms, list) and len(terms) == 2, "Expected two terms")
    previous_end = None
    for number, term in enumerate(terms, 1):
        start = iso(term["week0StartDate"])
        monday = iso(term["week1Monday"])
        end = iso(term["endDate"])
        check(term["number"] == number and monday.year == int(year.split("-")[number - 1]),
              "Unexpected term number or year")
        check(monday.weekday() == 0 and 1 <= (monday - start).days <= 7 and monday <= end,
              "Invalid term boundaries")
        check(previous_end is None or previous_end < start, "Overlapping terms")
        previous_end = end
    check(isinstance(data["events"], list), "Expected a list of events")
    for item in data["events"]:
        check(isinstance(item["title"], str) and item["title"].strip(), "Missing event title")
        check(iso(item["startDate"]) <= iso(item["endDate"]), "Inverted event dates")


def sync(refresh):
    catalog = discover()
    archived = {p.stem: p for p in CALENDARS.glob("*.json") if re.fullmatch(r"\d{4}-\d{4}", p.stem)}
    pending = {}
    years = sorted(catalog.keys() | archived.keys())
    for year in years:
        path = archived.get(year)
        url = attachment(catalog[year]) if year in catalog else None
        if path is not None and (not refresh or url is None):
            try:
                data = json.loads(path.read_text(encoding="utf-8"))
                validate_calendar(year, data)
            except (AttributeError, KeyError, TypeError, ValueError) as exc:
                if url is None:
                    raise ValueError(f"Invalid archived calendar {year}: {exc}") from exc
                print(f"{year} invalid local copy, rereading source: {exc}", file=sys.stderr)
            else:
                if url is None or url == data["source"]:
                    print(f"{year} {'archived' if url is None else 'current'}")
                    continue
        parser = parse_xlsx if urlsplit(url).path.lower().endswith(".xlsx") else parse_pdf
        terms, events = parser(fetch(url), year)
        data = {"schemaVersion": 1, "academicYear": year, "source": url, "terms": terms,
                "events": sorted(events, key=lambda e: e["startDate"])}
        validate_calendar(year, data)
        pending[CALENDARS / f"{year}.json"] = data
    for path, data in pending.items():
        write_json(path, data)
        print(f"{data['academicYear']} converted")
    write_json(CALENDARS / "index.json", {"schemaVersion": 1, "academicYears": years})
