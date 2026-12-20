# SHIEP Knot — design language

This document is the **source of truth** for Knot’s behavior and UI conventions.
Treat deviations as debt, not precedent.

## User intent

**Do nothing until necessary. Do only what is necessary.**

The user chooses the outcome. Knot handles the steps required to achieve it.

- Keep observation passive. Show VPN status without creating the service. Show that a password is saved without decrypting it.
- Read what is already available. Fetch missing data only when a requested action needs it. Refresh usable data only on request.
- Let the task determine its lifetime. Switching tabs or changing the device configuration must neither cancel a timetable sync nor start another one.

## Data ownership

**The user decides what Knot keeps.**

Settings → Local data lists saved semesters for the current account and groups other accounts’ schedules without recording a list of usernames.
Delete courses and exams together by source semester, including deferred exams.
Academic calendars and classroom downloads are independent of personal schedules and of each other.
Measure only local files; do not fetch data or initialize a WebView for storage statistics.

Confirm the scope before deleting, invalidate affected in-memory copies and never repopulate deleted data without a new request.
Logs are transient and do not belong in storage management.

Saving an empty password keeps the username. Saving an empty username clears its password too.
Clearing or switching credentials never deletes schedules or browser profiles.
**Local data → Remove account** clears that account’s credentials, all its semesters and its browser profile.
Keep the VPN server and public downloads. Ask the user to stop an active VPN first.

---

## UI implementation

- `app/.../ui/theme/Theme.kt` — color schemes, dynamic color
- `app/.../ui/theme/Type.kt` — type scale, log mono metrics, log panel colors
- `app/.../ui/Chrome.kt` — stroke-first dimens, `FramedPanel`, `IconWell`
- `app/.../ui/ShiepKnotApp.kt` — shell (top bar, bottom bar, destination host)
- `app/.../ui/HomePage.kt` / `SchedulePage.kt` / `LogsPage.kt` / `SettingsPage.kt` — pages
- `app/.../ui/log/AnsiLog.kt` — Pipeline log coloring

---

## Goals

1. **Quiet and native** — Material 3 components, no third-party UI kit.
2. **Stroke-first structure** — elements are defined by frames and wells, not by soft full-card recolors or heavy elevation.
3. **Color is secondary** — Material You may tint surfaces and brand actions; structure must still read when colors change.
4. **English product copy** — single `values/strings.xml`; no multi-language packs unless explicitly reopened.
5. **Logs stay technical** — Pipeline output is for operators; keep density and mono alignment over marketing polish.

---

## Information architecture

The main screen and campus browser request portrait orientation. Android may override this on large screens.

Four peer destinations (bottom navigation):

| Tab | Role |
|-----|------|
| **Home** | Tunnel start/stop, status and shortcuts grouped by where they open |
| **Schedule** | Weekly timetable with weekdays across and class periods down. Tap an event for its time and location. Tap an empty cell to find classrooms with no scheduled class that day and period. |
| **Logs** | Session output (in-memory rolling buffer) |
| **Settings** | School account, optional VPN server and app settings |

The **Campus VPN** card shows the phase once. Only a failure adds a line explaining why.
Home groups the campus card, academic portal and electricity service under **Open in Knot**.
The shared **IDS auto sign-in** label describes a capability of all three shortcuts, not the current sign-in state.
The **Campus network** label on the academic and electricity rows describes the service requirement, not the current connection.
**Open externally** lists E上电 and eHall with an external-link icon on each row.

Schedule opens the current week with the account's saved courses and exams.
Swipe the dates or timetable horizontally to change weeks. The time column stays in place and the vertical scroll position carries over.
Swipes and arrows keep the selected weekday. The heading changes when the page settles.
The heading follows the selected date, even when a break starts or ends midweek.
Name winter and summer breaks only for dates explicitly marked in the saved calendar.
Use **Between Terms** for other dates bracketed by two known terms and **Week ?** when coverage is unknown.
These labels never hide or reschedule courses or exams.
Course cards use the same hue for the same course name across weeks.
The title, room and instructor are centered within the occupied periods.
Tapping a card shows the date, teaching week, time, location and available course details.
Teaching weeks refer to that section's meetings with the same weekday, time, instructor and room.
Opening **Sync** shows local data for the displayed term without contacting a server.
Keep the menu available during sync. Rotate the Sync icon while busy and show progress on each pending source. When viewing another term, show the target week beside that source.
**Sync all** dims without a spinner. Its four rows show progress from the start and stop individually as each source finishes or is skipped.
Leave the menu open after selection and update saved counts and dates in place. Disable duplicate requests. **Sync all** runs only when idle and reserves every source.
Expand the menu from the Sync button across the week controls and down over the grid.
Keep Close in Sync’s position and place **Sync all** at the opposite end of the same surface.
Separate the action row from **Public data** with a divider.
Group the academic calendar and classroom schedules under **Public data**, courses and exams under **EAMS**.
Label **Campus network** once on the EAMS heading; it describes a requirement, not connection status.
Each row refreshes just that source. Fetch a missing calendar only when needed to resolve a term. Overlapping course and exam requests share a short-lived sign-in and run one at a time.
**Sync all** refreshes the calendar once, then uses the resolved term for classroom schedules and personal imports.
If the refresh fails, use the saved calendar when available. Report any missing updates together.
Show a count of zero for an empty import and no count for a missing one.
Changing the school account cancels a personal import but leaves public downloads alone.
The date and week heading opens the date picker for jumping to another term.

Do not bury logs only on Home.
Do not put a separate “Campus” tab unless the product decision is reopened.

---

## Element expression (the important part)

Borrow the *structural* habits of calm store-style UIs (e.g. framed chips and cards), **not** their marketing layout or a fixed blue skin.

### Stroke-first rules

| Rule | Practice |
|------|----------|
| Borders define objects | Panels, shortcut groups, icon wells, and the bottom bar use a **1.dp** edge |
| Fills stay quiet | Prefer `surfaceContainer*` over saturated full-card fills |
| Small radii | Panels ~**12.dp**, controls/wells ~**6–8.dp** — not large soft pills everywhere |
| Icon wells | Square well: light fill **+** stroke; icon inside — not a floating tinted glyph |
| Primary actions | Start and Stop are **both solid** fills (they never appear together). Start = brand primary; Stop = error |
| Status lamp | **Traffic light** (fixed hues, not Material You): green = running, amber = starting/stopping, red = failed, dim red = stopped. Circular lamp housing — not a square icon well |
| Status card | Lamp + subtle border tint; do not repaint the whole card as a mood color |
| Bottom bar | Own layer: **top hairline** + solid paper strip vs page `background` |
| Destination motion | One `updateTransition(destination)` drives **page** (`AnimatedContent`) and **nav chrome** colors — same duration and `FastOutSlowInEasing` |

### Anti-patterns

- Relying on wallpaper tint alone to separate layers (no stroke, no contrast).
- Huge 24.dp+ cards with zero border and soft shadow as the only hierarchy.
- Treating “design refresh” as a **palette swap** without revisiting frames.
- Dynamic color that dissolves borders into the background.

---

## Color

### Dynamic color (default on)

- `ShiepKnotTheme(useDynamicColor = true)` uses Material You on Android 12+ (`dynamicLightColorScheme` / `dynamicDarkColorScheme`).
- Light/dark follows `isSystemInDarkTheme()`.
- Cards and wells **should** use scheme tokens that take dynamic tint (`surfaceContainer`, `primaryContainer`, `primary`, `outlineVariant`).
- Bottom bar stays a **lighter paper strip** (`surfaceContainerLowest` + top hairline) so chrome does not melt into the page.

### Seed / fallback (when dynamic is off or unavailable)

Original **teal** product seed (not store blue):

| Role | Light | Dark |
|------|-------|------|
| Primary | `#0F6B5C` | `#8EDBC8` |
| Background / surface | `#F4F6F4` | `#0F1412` |
| On-surface | `#171D1B` | `#DEE4E0` |

Seed exists so the app still has a coherent brand without wallpaper colors.
It is not a second “APKCube blue” theme.

### What color is for

- **Brand / CTA / selection / Running accents** — `primary` family
- **Surfaces and hierarchy** — `background`, `surfaceContainer*`
- **Structure** — `outline` / `outlineVariant` strokes
- **Logs** — ANSI from Pipeline when forced; dark panel independent of brand mood

---

## Typography

- UI: system sans (`Type.kt` — slightly dense titles, quiet body).
- Logs: **monospace**, denser metrics than body UI:

  - about **11.sp** size, **14.sp** line height
  - slight negative tracking is acceptable
  - `includeFontPadding = false` for tighter boxes

Do not use a custom font file unless there is a concrete product need.

---

## Logs

- Logs is a **dedicated full-bleed terminal destination** (no large top app bar, no framed card chrome).
  Switching to the tab should feel like entering the console; only the bottom nav remains as chrome (toned to the terminal surface).
- Logs always uses light status/navigation-bar icons because its full-bleed surface is dark even when the rest of the app follows the system light theme.
- Pipeline is a black-box process; UI does not parse log lines as connection truth.
- Force ANSI from Pipeline with `CLICOLOR_FORCE=1` (see `PipelineProcess`).
- Render SGR / 256-color in the Logs page (`AnsiLog`); strip for any plain-text use.
- Keep each emitted log line intact: no soft wrapping.
  The log body uses one shared horizontal viewport while vertical line virtualization remains in place.
- App diagnostic lines end with `\n` so they do not glue to Pipeline chunks.
- User-facing empty-state copy is English; Pipeline content stays as emitted.
- Log typeface: **do not embed** a font file by default.
  Prefer loading a system mono **file** (`/system/fonts/DroidSansMono.ttf`, …) via [SystemMono] when the platform `monospace` / `Typeface.MONOSPACE` alias is broken (some OEMs map it to proportional metrics while still shipping DroidSansMono).
  Fall back to the alias only if no usable file is found.
  ANSI bold = color brighten, not weight.
- The **Environment** panel in Logs shows concise version, device, network, DNS, and typeface information, sampled once when the panel is first composed (not on each log line).
  It is static and omits session state and low-value diagnostic detail.
- **Jump to bottom** keeps that copy.
  It is an opaque terminal chip (fill + hairline), not a transparent text button sitting on the log stream.

---

## Motion and chrome

- Home and Settings titles scroll with the page. The bottom bar stays fixed.
- Short page transitions (horizontal fade/slide) are fine; avoid decorative motion.
- No default elevation on primary buttons or main cards.
- Settings supports screenshots and screen sharing.
  The password is masked until the user chooses to reveal it. Recreating the field masks it again.
- Keep the Settings draft in memory across configuration changes and visits to Local data.
  Leaving the Settings tab discards unsaved edits. Only Save writes them to storage.
- Settings Save is enabled only while the form differs from the saved settings.
- A draft covers the saved password. Clearing the draft brings back the saved label without reading the password.
  Clearing the saved password itself takes effect on Save.
- Keep the clear button visible while using a saved password. For typed text, show it only in the focused, nonempty field.
- Show the campus VPN hostname as a placeholder, not an editable value. Clearing a custom server and saving restores the default.
- Local data → Web data clears all accounts in the [campus browser](CAMPUS-SIGN-IN.md#clearing-web-data) after confirmation.
- Show **Before you start** on first launch, including upgrades from versions without the notice.
  Remember dismissal on this device across updates and account changes. Keep the same text visible in Settings About.
- Settings About shows the installed version, source repository, project license, core runtime components, and the unofficial/no-warranty notices.
  **Feedback** opens the repository’s GitHub Issues list without attaching logs or device information.
  External links open in the system browser; About does not introduce a WebView.

---

## Checklist for UI changes

Before merging shell or theme changes, confirm:

1. New surfaces still read as **framed objects** (stroke or equivalent).
2. Dynamic color still works; nothing hard-codes a one-off brand hex in widgets except seed theme / log ANSI mapping.
3. Bottom bar remains visually separate from content.
4. Logs remain mono, dense, and selectable.
5. Copy stays English in `strings.xml`.

---

## Related docs

- Agent constraints: `AGENTS.md`
- Repo overview: `README.md`
