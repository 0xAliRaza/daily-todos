# AGENTS.md — Daily Todos

Guidance for AI coding agents and contributors. `CLAUDE.md` imports this file.

## What this is

Daily Todos is a native Android to-do app for one person's daily use: Kotlin and Jetpack Compose, fully
offline, licensed GPL-3.0-or-later. Its promise is that a reminder always fires. Android only.

- `PLAN.md` is the implementation plan: stack, data model, the reminder engine design, milestones with
  their acceptance checks, the decision log and open questions. Keep it true to the code.
- This file wins where the two disagree; then fix the plan.

## Principles

- **Only what is needed.** A feature earns its place by being used. No speculative features, settings or
  abstractions; see the non-goals below.
- **Offline and private.** No network access, accounts, telemetry, analytics or update checks. Data stays in
  a private database on the device and leaves it only through the user's own export.
- **Native.** Kotlin and Compose, Android's own scheduling, notifications and settings screens.
- **Designed, not left over.** Empty, loading and error states are designed. Light, dark and black are all
  first-class, every pairing meets WCAG AA, and reduced motion is respected.

## Commands

All scripts run under bash (`scripts/env.sh` sets the JDK and Android SDK paths).

| Command | What it does |
| --- | --- |
| `bash scripts/verify.sh` | Every check: detekt, unit tests (`:core` and `:app`), lint, debug build. Run before every commit. |
| `bash scripts/device-test.sh` | Instrumented tests on a connected phone or emulator. |
| `bash scripts/stop-dev.sh` | Stops emulators, the adb server and the Gradle and Kotlin daemons. |
| `bash scripts/release.sh` | Signed release APK, after every check passes. Needs the maintainer's key. |

detekt and lint run with no baseline: every finding fails the build.

## Layout

- `core/`: pure Kotlin, no Android. The quick-add parser (`parse`), models, backup format and codec
  (`backup`), sorting, time and the reminder rules.
- `app/`: the Android app.
  - `data/`: Room database, migrations and repositories. Schemas live in `app/schemas/`.
  - `reminder/`: the one scheduling path (`ReminderScheduler`), alarms, receivers and notifications.
  - `ui/`: Compose screens by area (`tasks`, `calendar` for Upcoming's views, `settings`), shared
    `components`, and `theme` (`ColorTokens.kt` is the only place colours are defined).
- `docs/backup-format.md`: the backup file format.

## Decided scope

**Tasks**

- Lists: simple named groups (Groceries, Events). One built-in default list, "Inbox", holds every task not
  filed elsewhere, dated or not; it can be renamed but not deleted. No nesting, no sections. Two lists can't
  share a name (case ignored), so a `#tag` always means one list.
- Sub-tasks: one level of checkboxes inside a task. A row folds them behind a "1/3" count that opens them
  in place; they are added only in the task sheet.
- Three priorities, optional. No labels.
- Four tabs: Inbox, Today, Upcoming, Lists; the app opens on Today. The Inbox tab is the Inbox's
  own page, dated and undated, under the list's own name. Today and Upcoming show only dated tasks, from
  every list. Lists holds the user's other lists, each with its own page. Search covers titles, notes and
  sub-tasks.
- Upcoming lists overdue tasks first (with Reschedule), then seven days from today under a week strip
  (month, week arrows, the seven days from the week start with dots for days with tasks). Runs of empty
  days fold into one quiet line, and everything after the seventh day sits in a "Later" group. Tapping a
  day jumps the list to it.
- Upcoming's header has one view pill: List (the default, as above), Day, 3 days, Week and Month. The
  calendar views show dated tasks; switching carries the picked day across. Timed tasks sit at their time
  on an hour grid, as tall as their planned length when they have one (up to the next task's start);
  tasks with a date and no time sit in a "No time" row above it.
  Month shows dots per day (grey for done tasks) and the picked day's tasks below, then what was done that
  day with the time each was ticked, and folds to that day's week as the list scrolls. Past days are greyed.
- Gestures: swipe a task right to reschedule it (the date view, with undo), left to delete it (with undo);
  screen readers get the same Reschedule and Delete actions. Tap opens a task, long-press starts
  multi-select, the round box completes.
- Rescheduling: a swipe right, the task sheet's date row, the Reschedule button in multi-select, and the
  overdue header in Today. Each offers today, tomorrow, next week, a picked date or no date, with undo. The
  add bar's Date chip and the task sheet use the same date view.
- Lists show their open counts; a list's menu renames it or deletes it with its tasks (undo right after).
- Undo on every action, naming the task when there is one. A task that leaves the screen in front, or is
  added somewhere else, says where it went ("“Call bank” added · No date · Inbox", with View).
- Snackbars replace each other rather than queue, and a sideways swipe dismisses one.
- Multi-select: Select all, and Complete, Reschedule, Move to a list and Delete in a bar that replaces the
  tabs. Drag to reorder; drag handles show only in multi-select.
- Sorting: inside a list, manual order with new tasks added at the bottom. In Today, overdue first (its
  header reschedules them all at once), then timed tasks by time, then the rest in manual order.

**Adding a task**

- One line of natural language carries the date, time, priority and list ("Call bank tomorrow 4pm p1",
  "Milk #groceries"). Date and time parsing is the most important part of the app.
- Recognised words get a quiet tint while typing; tapping one un-recognises it.
- Date, repeat, priority and list can also be picked from chips under the line. A pick sets the chip and
  takes typed words of the same kind out of the line; a recognised word typed after it wins over the
  chip. The chips show what the task will get ("Today", "Tomorrow, 4:00 PM", "p1", "Groceries").
- A "#name" that matches no list creates that list when the task is added ("#weekend-trip" makes
  "Weekend trip"); its chip says "New list · Weekend trip" first. Numbers alone ("Issue #42") stay text.
- Each place pre-sets the chips, never the line: Today and Upcoming the date (today, or the picked day),
  a list screen its list, the Inbox nothing. The Date chip's × or "No date" leaves the task undated, in
  its list (the Inbox by default). After an add the bar stays open, empty, its chips back on the
  screen's pre-sets.
- A planned length, optional on any task, 1 minute to 24 hours: typed after "for" with a unit ("for 1
  hour", "for an hour", "for 30 min", "for 90m", "for 1h30", "for 1.5 hours", "for half an hour"), or
  picked in the date sheet's Duration row and the task sheet's Duration row. Without "for" or a unit it
  stays text ("Read 2 hours of notes", "Table for 2", "for 3 days"). The Date chip and the row's meta line
  show it ("Today, 4:00 PM · 1 h"). It has no effect on reminders.
- A task with a date and no time gets the default reminder time (10:00 unless changed). One dated today
  and added after that time reminds the next morning, as overdue, not at once.
- Repeats: "every day", "daily", "every weekday", "every mon wed", "every 2 weeks", "every month on the
  5th", "every year" and the like, or the Repeat chip and the task sheet's Repeat row. A repeat with no
  date starts on its first day. Ticking a repeating task keeps a done copy for the day and moves the task
  to its next day (counted from its due date, never into the past), with undo.

**Reminders**

- One notification per task: the task's title, then when and which list ("Today 4:00 PM · Work", "In 10 min
  · 11:30 AM · Work", "Overdue · Tue 9:00 AM · Inbox"), with Complete and Snooze (a fixed 10 minutes).
  Never a summary notification of our own; Android stacking several in the shade is fine.
- Early heads-up: one setting makes timed tasks remind 10, 30 or 60 minutes early, or not (Off). There is
  no per-task choice.
- Overdue: a task left undone reminds again on the following mornings, one notification per task, at its
  own overdue time (separate from the default reminder time). The time can be changed and the whole thing
  switched off in settings.
- A reminder must never be missed because of battery saving: exact scheduling through the system alarm
  path, re-registered after reboot, app update, and time or time-zone change.
- Settings has a direct "Battery optimisation" row that opens the phone's battery setting for this app.
- "Reminder health" checks every permission and battery setting, puts what needs fixing first, shows the
  steps for the phone's maker (Samsung, Xiaomi, Oppo, Vivo, OnePlus, Huawei, Tecno, Infinix, with a
  generic fallback) and can send a test reminder one minute out. The test goes through the one scheduling
  path and adds nothing to the lists.
- Its reminder history lists recent reminders with when each was due and when it fired, so a late or
  missed one can be diagnosed. It stays on the device and stores no titles; the screen looks titles up
  live and shows "Deleted task" for one that is gone.
- Reminders use the standard channel with the phone's own notification sound. A run that posts reminders
  lights a dark screen for about 3 seconds, once however many it posts, so a morning of overdue reminders
  wakes it once. No full-screen view for reminders, and no Do Not Disturb override.

**Data**

- Private SQLite database on the device. Android's cloud backup of app data is switched off.
- Export and Import in settings, on demand, as one JSON file (`docs/backup-format.md`). Import accepts only
  the app's own backups.
- Settings shows when the last backup was made. No backup nagging, no automatic backups.

**Settings**

- Groups: Reminders, Reliability (Reminder health with its status, Battery optimisation), Appearance,
  General and Your data. A "Reminders may be late" banner leads when a health check fails.
- Every choice is the same pill control; on/off settings are switches.
- Appearance: theme (System, Light, Dark), a black background for the dark theme, and the accent (ink
  blue, violet, teal or graphite).
- General: time format, 12-hour by default; week starts on, following the phone by default, or Monday or
  Sunday; haptic feedback, on by default, for completing a task.

**Design**

- One accent on plain neutrals: white in light, near-black grey in dark, or pure black for OLED; system
  font. The accent is chrome only (buttons, the add button, selection, the active tab, links, the today
  marker, the now line) and never colours a task's ring, date or calendar block.
- Signal colours, not extra accents: the check-box ring shows priority (P1 red, P2 orange, P3 blue). A due
  date is red when overdue, ink in semi-bold for today, and grey after that; a time already passed today
  stays grey. Red is kept for overdue and deleting. No priority and done are neutral.
- Ticking a task flashes its ring in the accent, then it settles to the done grey.
- Flat lists split by hairlines, no cards. Adding a task starts from a round + button and is one line: the
  text, chips for what was understood, and send.

## Rules that must hold

Where a rule names a test, that test enforces it; a rule that can be checked by a machine should get one.

- The manifest never declares the internet permission (`PermissionTripwireTest`).
- Export then import restores everything without loss (`BackupRoundTripTest`). New backup fields are
  optional with defaults so older files still import.
- Every reminder goes through the one scheduling path; no second mechanism.
- Time zone is read only through `DeviceClock` (`DeviceClockTest`).
- The app's name lives only in the `app_name` string; other strings take it as an argument
  (`AppNameTripwireTest`).
- No other to-do app is named, mentioned or compared against in code, docs, screenshots or posts.
- Every colour pairing meets WCAG AA in every accent and mode (`ThemeContrastTest`).
- Database changes ship with a migration and a `MigrationTest` case.
- Screenshots and tests use made-up data only.
- Agents never push, tag, release or publish; the maintainer does. Stop any emulator, adb server or Gradle
  daemon a session started when it is done (`scripts/stop-dev.sh`).

## Non-goals

Habit tracking (streaks, check-ins), labels, nested projects and sections, a focus or pomodoro timer, a
global quick-add or home-screen shortcut flow, keyboard shortcuts, encryption, sync, accounts,
collaboration, AI features, points or streaks, location reminders, importers for other apps' files, and
desktop or web versions.

## Platform and release

- Application id: `com.aliraza.dailytodos` (renamed from Daily Tasks; its backups still import).
- Minimum Android 8.0 (API 26).
- Released as an APK on GitHub; F-Droid maybe later. Not planned for Google Play.
