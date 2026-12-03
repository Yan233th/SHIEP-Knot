# SHIEP Knot campus data

This branch publishes public academic calendars and classroom timetables from Shanghai University of Electric Power. Configure GitHub Pages to serve `/docs` on `gh-pages`. All paths below are relative to the published site.

## Update

Run once from this worktree.

```sh
uv run tools/sync.py
```

The script requires Python 3.10+, curl, Poppler's `pdftotext` for historical calendars, and xlrd for classroom workbooks. The inline script metadata pins xlrd for uv. With the dependencies already installed, `python3 tools/sync.py` runs the same command.

Pass `calendar` or `rooms` to update one catalog. Each run discovers listed years and terms, validates local snapshots, downloads new or changed attachment URLs, and retains archived periods. Use `--refresh` to reread attachments after an in-place revision or converter change. Inspect the Git diff before committing. Run the offline conversion tests with `PYTHONPATH=tools python3 -m unittest discover -s tests`.

## Calendar

Read `data/calendar/index.json` for `academicYears`, then `data/calendar/<academicYear>.json`. Each schema-version-1 document records the year, the official attachment URL in `source`, two `terms`, and dated `events`. [School calendar catalog](https://xxgk.shiep.edu.cn/502/list.htm)

Dates use `YYYY-MM-DD` and both ends are inclusive.

- `week0StartDate` through the Sunday before `week1Monday` is week zero.
- From `week1Monday` through `endDate`, the teaching week is one plus the number of complete seven-day intervals since that Monday.
- A date outside both term intervals has no teaching week.

The events transcribe notes and explicitly printed vacation ranges. Course substitutions and makeup teaching days require a separate notice.

## Classrooms

The `terms` array in `data/rooms/index.json` contains pairs of `academicYear` and `termNumber`. Fetch `data/rooms/<academicYear>/<termNumber>.json` for the attachment URL, `excludedRows` counts, and `rooms`. Each room carries its `campus`, `name`, and `meetings`. Both the index and each term file carry `schemaVersion: 1`. [Teaching services catalog](https://jwc.shiep.edu.cn/226/list.htm)

Use the campus and room name together. To look up a slot, match its teaching week against `weeks`, its weekday against `weekday` (Monday = 1, Sunday = 7), and its period against the inclusive `startPeriod` and `endPeriod`. A room can have overlapping entries. Any match means scheduled use.

The archive counts cancelled, online and unspecified-location rows separately. An unlisted term or room has unknown coverage. A listed room with no matching meeting has no class scheduled in this source. Bookings and last-minute changes can still affect access.
