# Personal timetable and exams

The undergraduate academic system (EAMS) serves the signed-in student's records.
Off campus, open the academic system over the campus VPN.
The entry page offers `统一身份认证` at `/eams/login.action`, which leads to the school's HTTPS IDS sign-in.
Keep the session and personal responses on the device.
[EAMS entry](https://jw.shiep.edu.cn/eams/index.action)

## My timetable

Open `教学管理系统 → 我的课表`.
The school lists course title, weekday and periods, building and room, instructor and credits as visible information.
[SHIEP timetable notice](https://jwc.shiep.edu.cn/_t15/13/43/c269a267075/page.htm)

The signed-in menu links to `/eams/courseTableForStd.action`.
The page declares `courseTableForm`.
Its personal search handler supplies the student's own ID and posts the form to `/eams/courseTableForStd!courseTable.action`.

| Field | Meaning in the observed form |
| --- | --- |
| `setting.kind` | `std` selects the student's own timetable. The page also offers a separate class view. |
| `semester.id` | Hidden value set by the academic-year/term picker. Resolve it from the page selection. |
| `startWeek` | Numbered teaching-week selector. The option for week one has value `1`. |
| `project.id` | Current project returned by posting `dataType=projectId` to `/eams/dataQuery.action`. |
| `ignoreHead` | Hidden page option. Preserve the emitted value. |
| `ids` | The search handler supplies the identifier for the selected view from the signed-in page. |

The shared school term picker posts `dataType=semesterCalendar`, its input's `tagId`, its declared default `value`, and `empty=false` to the same data query endpoint.
Match the requested `schoolYear` and `name` to the returned semester ID.
The school can default to a past term.

Both an occupied term and an empty term returned `manualArrangeCourseTable` and the `table0.marshalTable(from, 1, lastWeek)` call.
Each scheduled activity supplies its course title, room and a 53-bit week mask in a `TaskActivity` constructor.
The page places it at one or more zero-based `weekday * unitCount + period` positions.
The school's `TaskActivity_New.js` maps a set bit at index `i` to teaching week `i - from + 2`.
For an empty term, the page renders the same grid with zero activities.

## My exams

Open `教学管理系统 → 我的考试`.
SHIEP publishes personal exam times and locations there.
Makeup and deferred exams are published for a particular academic term and can appear after the term ends.
Knot places each exam on its actual date but shows its original term in the details, even across semesters.
The venue can be an instruction to contact the department or instructor.
Preserve that text as a note when there is no room.
Published dates can change.
[Exam lookup and venue guidance](https://jwc.shiep.edu.cn/_t15/44/48/c269a279624/page.htm)
· [Rescheduled exams](https://jwc.shiep.edu.cn/_t15/47/1c/c227a280348/page.htm)

The signed-in menu opens `/eams/stdExamTable.action`.
Its term selector uses the same semester IDs as the personal timetable.
The page loads arrangements with `GET /eams/stdExamTable!examTable.action?semester.id=<id>`.

The eight headers in the result's `table.formTable` are 课程序号, 课程名称, 考试类型, 考试日期, 考试安排, 考试地点, 考试情况 and 其它说明.
An arranged exam provides a civil date (`YYYY-MM-DD`) and clock range (`HH:mm~HH:mm`).
When students must ask the instructor for a time and venue, the notice spans the last five columns.
Knot displays exams once the school supplies a date and time.
An empty term contains just the header row.
