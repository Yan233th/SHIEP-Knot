"""Synchronize the public SHIEP calendar archive into docs/data."""

import argparse
import io
import json
import re
import subprocess
import sys
import tempfile
import unicodedata
import zipfile
from datetime import date, timedelta
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlsplit
from xml.etree import ElementTree as ET


CATALOG = "https://xxgk.shiep.edu.cn/502/list.htm"
CALENDARS = Path(__file__).resolve().parents[1] / "docs" / "data" / "calendar"
DAY = timedelta(days=1)
NUMERALS = "一 二 三 四 五 六 七 八 九 十 十一 十二 十三 十四 十五 十六 十七 十八 十九 二十".split()


def check(condition, message):
    if not condition:
        raise ValueError(message)


def fetch(url):
    return subprocess.run(
        ["curl", "--fail", "--silent", "--show-error", "--max-time", "40", url],
        check=True, stdout=subprocess.PIPE,
    ).stdout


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
    return years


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


def period_table(rows):
    periods = []
    for name, hours in rows:
        number = len(periods) + 1
        check(name == f"第{NUMERALS[number - 1]}节课", f"Unexpected period: {name}")
        hours = re.sub(r"\s+", "", unicodedata.normalize("NFKC", hours))
        match = re.fullmatch(r"(\d{1,2}:\d\d)[—–~-](\d{1,2}:\d\d)", hours)
        check(match, f"Invalid bell times: {hours}")
        start, end = (clock.zfill(5) for clock in match.groups())
        check(all(re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", s) for s in (start, end))
              and start < end and (not periods or periods[-1]["end"] <= start), hours)
        periods.append({"number": number, "start": start, "end": end})
    check(periods, "Missing period table")
    return periods


def day_matches(token, day):
    # The source prints the month in Chinese on the first visible day of a month.
    return token in (str(day.day), NUMERALS[day.month - 1])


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
        check(len(tokens) == length and all(day_matches(t, first + i * DAY)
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
    for term, number_col, days, note_col in zip(terms, "BK", ("CDEFGHI", "LMNOPQR"), "JS"):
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
    period_rows = [(v, cells["V" + k[1:]]) for k, v in cells.items()
                   if k.startswith("U") and v.endswith("节课")]
    # The winter vacation uses the same weekday columns below the term grid.
    labels = [int(k[1:]) for k, v in cells.items() if v == "寒假时间" and k.startswith("B")]
    check(labels, "Missing winter vacation grid")
    lower = date.fromisoformat(terms[0]["endDate"]) + DAY
    upper = date.fromisoformat(terms[1]["week0StartDate"])
    vacation = []
    for row in range(min(labels), max(int(k[1:]) for k in cells if re.fullmatch(r"[C-I]\d+", k)) + 1):
        for weekday, col in enumerate("CDEFGHI"):
            value = cells.get(col + str(row), "")
            if value and not value.startswith("（"):
                d = lower + len(vacation) * DAY
                check(d < upper and weekday == d.weekday() and day_matches(value, d),
                      f"Unexpected vacation cell {col}{row}: {value}")
                vacation.append(d)
    check(vacation, "Empty winter vacation grid")
    events.append(event("寒假", vacation[0], vacation[-1]))
    return terms, period_table(period_rows), events


def parse_pdf(raw, year):
    text = subprocess.run(["pdftotext", "-raw", "-", "-"], input=raw,
                          stdout=subprocess.PIPE, check=True).stdout.decode()
    terms = read_terms(text, year)
    periods = period_table(re.findall(r"^(第\S+节课)\s+([^\n]+)$", text, re.M))
    notes = re.findall(r"^0 ([^*\n]+)(\*.*?)(?=^\d+ )", text, re.M | re.S)
    check(len(notes) == 2, "Unknown PDF calendar layout")
    grids = [{0: days.split()} for days, _ in notes]
    for row in text.splitlines():
        if not re.match(r"^[1-9]\d* ", row):
            continue
        fields = row.split()
        week = int(fields[0])
        start = date.fromisoformat(terms[0]["week1Monday"]) + (week - 1) * 7 * DAY
        count = min(7, (date.fromisoformat(terms[0]["endDate"]) - start).days + 1)
        check(count > 0 and fields[count + 1:count + 2] == [str(week)], f"Invalid PDF row: {row}")
        grids[0][week] = fields[1:count + 1]
        grids[1][week] = fields[count + 2:]
    events = []
    for term, grid, (_, note) in zip(terms, grids, notes):
        week_grid(term, grid)
        events.extend(notes_events(note, term))
    return terms, periods, events


def write_json(path, data):
    payload = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    if path.exists() and path.read_text(encoding="utf-8") == payload:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, mode="w", encoding="utf-8", delete=False) as f:
        f.write(payload)
    temp = Path(f.name)
    temp.chmod(0o644)
    temp.replace(path)


def sync(refresh):
    catalog = discover()
    pending = {}
    for year, listing in sorted(catalog.items()):
        url = attachment(listing)
        path = CALENDARS / f"{year}.json"
        if not refresh and path.exists() and json.loads(path.read_text())["source"] == url:
            print(f"{year} current")
            continue
        parser = parse_xlsx if urlsplit(url).path.endswith(".xlsx") else parse_pdf
        terms, periods, events = parser(fetch(url), year)
        pending[path] = {"schemaVersion": 1, "academicYear": year, "source": url, "terms": terms,
                         "periods": periods, "events": sorted(events, key=lambda e: e["startDate"])}
    for path, data in pending.items():
        write_json(path, data)
        print(f"{data['academicYear']} converted")
    years = sorted(p.stem for p in CALENDARS.glob("*.json") if re.fullmatch(r"\d{4}-\d{4}", p.stem))
    write_json(CALENDARS / "index.json", {"schemaVersion": 1, "academicYears": years})


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--refresh", action="store_true", help="also recheck unchanged attachment URLs")
    try:
        sync(cli.parse_args().refresh)
    except (ValueError, OSError, KeyError, IndexError, ET.ParseError, zipfile.BadZipFile,
            subprocess.CalledProcessError) as exc:
        sys.exit(f"Calendar sync failed: {exc}")
