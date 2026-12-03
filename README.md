# SHIEP Knot calendars

Run `python3 tools/sync.py` in this worktree to synchronize the [school calendar catalog](https://xxgk.shiep.edu.cn/502/list.htm). The script uses Python 3, curl, and Poppler's `pdftotext` for historical PDF attachments.

Each run reads the listing and resolves article links. A missing academic year or a changed attachment URL triggers a download. Use `python3 tools/sync.py --refresh` to reread attachments when the school edits an existing URL or the converter changes. Review the Git diff before committing. Years removed from the listing stay in the archive.

The Pages root is `docs/`. Clients read `data/calendar/index.json`, then `data/calendar/<academicYear>.json`.

All academic years share `data/periods.json`. Each entry maps a period number to its local start and end times.

- `terms` gives each term number, the first date shown in week zero, the Monday of week one, and the inclusive last date. Week numbers advance every Monday.
- `events` transcribes dated notes and explicitly printed vacation ranges. Both ends are inclusive. Timetable changes require separate evidence from a school notice.
- `source` identifies the attachment used for that year's conversion.
