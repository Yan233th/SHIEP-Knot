# Personal timetable and exams

The undergraduate academic system (EAMS) serves the signed-in student's records.
Off campus, open the academic system over the campus VPN. The entry page offers
`统一身份认证` at `/eams/login.action`, which leads to the school's HTTPS IDS
sign-in. Keep the session and personal responses on the device.
[EAMS entry](https://jw.shiep.edu.cn/eams/index.action)

## My timetable

Open `教学管理系统 → 我的课表`. The school lists course title, weekday and
periods, building and room, instructor and credits as visible information.
[SHIEP timetable notice](https://jwc.shiep.edu.cn/_t15/13/43/c269a267075/page.htm)

The following form and its search handler were inspected on a previously loaded
SHIEP EAMS page on 2026-12-04.

1. Open `/eams/courseTableForStd.action`. The page declares `courseTableForm`.
   Select `学生课表` and the desired academic term through the page's controls.
2. The form uses `POST`. Its search handler sends it to
   `/eams/courseTableForStd!courseTable.action` and puts the result in
   `contentDiv`. Keep the form's current field values.

| Field | Meaning in the observed form |
| --- | --- |
| `setting.kind` | `std` selects the student's own timetable. The page also offers a separate class view. |
| `semester.id` | Hidden value set by the academic-year/term picker. Resolve it from the page selection. |
| `startWeek` | Numbered teaching-week selector. The option for week one has value `1`. |
| `project.id` | Project selector. Preserve its selection when present. |
| `ignoreHead` | Hidden page option. Preserve the emitted value. |
| `ids` | The search handler supplies the identifier for the selected view from the signed-in page. |

The result container was empty in the retained page. The server's populated
result format, week encoding and genuine empty-result marker still need a
successful query. Treat a return to the sign-in page or a failed request as
its own outcome, even when HTTP returns 200. Read-only import only needs the
search action.

## My exams

Open `教学管理系统 → 我的考试`. SHIEP publishes personal exam times and
locations there. Makeup and deferred exams are published for a particular
academic term and can appear after the term ends. The venue can be an
instruction to contact the department or instructor. Preserve that text as a
note when there is no room. Published dates can change.
[Exam lookup and venue guidance](https://jwc.shiep.edu.cn/_t15/44/48/c269a279624/page.htm)
· [Rescheduled exams](https://jwc.shiep.edu.cn/_t15/47/1c/c227a280348/page.htm)

The exam request and response still need a signed-in observation. To finish
the adapter contract, open `我的考试` for an account whose owner has authorized
that lookup, switch terms using the displayed controls and record the method,
path, parameter names, result column headings and empty-state marker. A
redacted trace with those details is sufficient. Exclude account IDs, session
values, course records and seat assignments from shared fixtures.
