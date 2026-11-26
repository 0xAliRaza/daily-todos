# Daily Todos — implementation plan

Read `AGENTS.md` first: it holds the product decisions, the rules that must hold and the non-goals.
This file is how to build it. Tick milestones as they ship and keep the plan true to the code.

Facts marked **(verified)** were checked against Android documentation or this machine on 2026-11-18.
Facts marked **(verify)** are from the planner's memory or community reports and must be confirmed on the
test phone before the design depends on them.

## 1. Environment

- Android Studio 2026.2 is installed. There is no system Java: use the bundled JDK 25 for command-line
  Gradle, `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` **(verified)**.
- SDK at `~/Library/Android/sdk`: platforms `android-36` and `android-37.0`, build-tools `37.0.0`, one
  emulator `Pixel_API_37`. `adb` is at `~/Library/Android/sdk/platform-tools/adb` and is not on `PATH`
  **(verified)**.
- Real test device: Samsung Galaxy A54 (One UI). Reminder reliability is only proven on a real phone; the
  emulator proves logic, not battery behaviour.
- Git is local only. No remote exists and none is added without the owner's explicit yes.
- When a session's work is done, run `./scripts/stop-dev.sh` (section 9) so nothing keeps running.

## 2. Stack

- Kotlin, Jetpack Compose with Material 3, single activity, Navigation Compose.
- `compileSdk` and `targetSdk` 37, `minSdk` 26. `java.time` is available natively from API 26.
- Room (with KSP) for storage, kotlinx.serialization for the backup file, coroutines and Flow.
- Manual dependency injection: one `AppContainer` built in `Application`. No Hilt, no Koin.
- Settings live in a single-row Room table, not DataStore: one storage mechanism, and the backup stays one
  source.
- Versions: take the latest stable AGP, Kotlin, Compose BOM, Room and KSP at scaffold time from the
  official release pages or the Android Studio new-project template. Do not trust remembered version
  numbers. Pin everything in `gradle/libs.versions.toml` and commit the Gradle wrapper.
- Scaffolded on 2026-11-18 with Gradle 9.9.1, AGP 9.5.1 (its built-in Kotlin support, so no
  `kotlin-android` plugin), Kotlin 2.4.21, KSP 2.3.14, Room 2.8.5 and Compose BOM 2026.09.00.
- detekt is pinned to `2.0.0-alpha.6`: the last stable line (1.23) cannot run on JDK 25 or read Kotlin
  2.4. Move to 2.0.0 stable when it ships. Formatting comes from detekt's ktlint wrapper.
- Third-party code beyond AndroidX, Kotlin and Material: none by default. The one candidate is a
  drag-to-reorder helper for lazy lists; compare a small hand-rolled version first, and if a library wins,
  pin it and list it in `THIRD_PARTY_NOTICES.md`.
- Before targeting 37, read the official "behavior changes" pages for Android 15, 16 and 17 (all apps and
  targeting apps) for anything touching alarms, notifications, broadcasts and edge-to-edge. A search on
  2026-11-18 found no alarm or notification changes for API 37, but that search was not exhaustive.

## 3. Modules

| Module | Contains | Tests |
| --- | --- | --- |
| `:core` | Pure Kotlin, no Android imports: domain model, quick-add parser, reminder maths (what is due when), sort rules, backup schema and validation | Fast JVM unit tests |
| `:app` | Room, the scheduler, receivers, notifications, focus timer, Compose UI, settings, export and import | JVM tests (Robolectric where Android classes are needed) and instrumented tests |

Put logic in `:core` whenever it does not need Android. The application id and base package are
`com.aliraza.dailytodos`.

## 4. Data model

Room database in normal (credential-protected) app storage. Export the schema to `schemas/` and commit it;
write a migration test from the first schema change.

- `tasks`: `id` (UUID text), `title`, `notes`, `priority` (0 none, 1 to 3), `due_date` (ISO date, nullable),
  `due_time` (`HH:mm`, nullable), `position` (manual order), `snoozed_until` (epoch ms, nullable),
  `notified_for` (epoch ms of the reminder instant already posted, nullable), `completed_at`, `deleted_at`
  (soft delete for undo), `created_at`, `updated_at`, `list_id` (required), `repeat` (compact rule such as
  `w/2/MO,WE`, nullable; since version 7), `duration_min` (planned length in minutes, 1 to 1440,
  nullable; since version 7).
- `lists`: `id`, `name`, `position`, `is_default`, `deleted_at` (soft delete, so deleting a list can be
  undone). Exactly one default list, id `default`, created on first run and named "Inbox" ("Daily" before 2026-11-26); it can be
  renamed but not deleted.
- `subtasks`: `id`, `task_id`, `title`, `done`, `position`. One level only.
- `reminder_log`: `task_id`, due instant, fired-at instant, how it fired (alarm, catch-up, before unlock).
  The newest 200 rows are kept. No titles.
- `settings` (one row, written on the first change; a missing row means all defaults): default reminder time (10:00), "date-only tasks
  get a reminder" (on), early heads-up minutes (0, 10, 30 or 60; default 0), overdue reminders (on), overdue
  reminder time (09:00), Do Not Disturb override (off), focus minutes (25), break minutes (5), the custom
  focus and break minutes of the timer's fourth chip (90, 20), timer signal (sound, vibrate, both), theme
  (system, light, dark), clock format (12-hour, 24-hour; default 12-hour), first day of the week (phone,
  Monday, Sunday; default phone), haptics (on), keep screen on while focusing (off), last backup time.
- `timer_state` (one row): phase (idle, focus, break due, break), `ends_at`, `task_id` (set whenever the
  timer is not idle), `paused_remaining_ms`, `round_ms` (the length of the current round). Persisted so the
  timer survives the process being killed.
- `focus_sessions`: `id` (auto), `task_id` (nullable; set to null when the task is purged), `started_at`,
  `ended_at`, `focused_ms`. Indexed on `task_id` and `ended_at`. A row is written when focus ends on its own
  (full length) or is stopped early, by Stop, completing or deleting the task, or starting another task's
  timer (the time spent, if 1 minute or more).

Schema version 5 (2026-11-19). Migration 4 → 5 adds `keep_screen_on` (default off) to `settings`.
Migration 3 → 4 adds `clock_format` (default `H12`), `week_start` (default
`PHONE`) and `haptics` (default on) to `settings`. Migration 2 → 3 adds `focus_custom_minutes` (default 90) and
`break_custom_minutes` (default 20) to `settings`. Migration 1 → 2 adds `focus_sessions`, rebuilds `settings` without
`breaks_enabled`, and rebuilds `timer_state` with `round_ms` in place of the round number. A timer running
during the upgrade is dropped; SQLite before Android 12 cannot drop a column, and a lost countdown costs one
tap.

Rules that follow from the model:

1. Dates and times are wall-clock values with no time zone. A reminder set for 16:00 fires at 16:00
   wherever the phone is.
2. The reminder instant of a task is: `snoozed_until` if set; else `due_date` at `due_time` minus the
   early heads-up minutes; else `due_date` at the default reminder time (if that setting is on); else none.
   It is computed, never stored, so changing a setting moves every affected reminder.
3. No date is added behind the user's back: a task created without one stays undated and never reminds.
   (Until 2026-11-26 a setting gave undated default-list tasks tomorrow; section 10b.)
4. A reminder is "already posted" when `notified_for` equals its current instant. Editing the date or time
   changes the instant, which makes it eligible again.
5. Overdue: while a task is undone and its `due_date` is before today, its reminder instant is today at
   the overdue reminder time (if that setting is on). The instant moves forward each day, so rule 4 lets it
   fire once per day until the task is done or re-dated. One notification per task, never a summary.
   Undated tasks are never overdue.

## 5. Reminder engine

This is the product. Everything that must fire at a time — task reminders, snoozes and focus-timer ends —
goes through one class, `ReminderScheduler`. There is no second mechanism.

**How it works**

1. Compute the earliest pending instant across tasks and the timer.
2. Arm exactly one alarm for it with `AlarmManager.setAlarmClock()`. Android treats these as the most
   important alarms: it does not shift them and leaves low-power mode for them **(verified)**. The older
   alternative, `setExactAndAllowWhileIdle()`, may be delayed while the phone is idle and is rate-limited,
   so it is not used.
3. When the alarm fires, a receiver loads everything due at or before now, posts one notification per
   task, records `notified_for`, and arms the next alarm.
4. Catch-up: every time the scheduler runs, anything due in the past and not yet posted is posted at once.
   This covers the phone having been off, or the app having been stopped.
5. Every post writes a `reminder_log` row. The health screen shows it and flags anything that fired more
   than a minute late.

For reference, the best-known open-source Android to-do app schedules with `setExactAndAllowWhileIdle()`
and has no before-unlock handling **(verified in its source, 2026-11-18)**, and its users report late
reminders even with battery optimisation off. That is the failure this design avoids.

**When the scheduler re-runs**: every task or timer write (through the repository, never from UI code),
app process start, `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, time change, time-zone
change, and the exact-alarm permission broadcast on Android 12. Alarms do not survive a reboot or an app
update, so these are required **(verify the app-update case on the phone)**.

**Permissions** (this exact set is pinned by a test, section 9)

- `USE_EXACT_ALARM` on Android 13 and up. It is granted at install and the user is never asked
  **(verified)**. Google Play only allows it for alarm and calendar apps; this app is not released there.
- `SCHEDULE_EXACT_ALARM` with `maxSdkVersion="32"` for Android 12; nothing is needed below 12.
- `POST_NOTIFICATIONS` (asked at runtime on Android 13 and up), `RECEIVE_BOOT_COMPLETED`, `VIBRATE`,
  `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- Never `INTERNET`.

**Restart before unlock.** After a reboot the normal database is unreadable until the first unlock, and
`BOOT_COMPLETED` only arrives after it; `LOCKED_BOOT_COMPLETED` arrives before **(verified)**. Phones that
restart themselves overnight would otherwise miss every morning reminder. So:

1. The boot and alarm receivers are `directBootAware`.
2. On every run the scheduler writes a small "schedule mirror" (task id, instant, title for the next
   reminders) as a JSON file in device-protected storage.
3. Before unlock, the receiver posts notifications from the mirror and notes what it fired. After unlock it
   reconciles that into the database.
4. Notification actions need the unlocked database: if the user is not unlocked, an action leaves the
   notification in place.
5. Trade-off to state in `SECURITY.md`: the titles of upcoming reminders sit in device-protected storage,
   which is readable before the first unlock. Accepted because encryption is a non-goal.

**Notifications**

- One notification per task. Never call `setGroup` and never post a summary.
- Tapping opens the task. Actions: Done, 10 min, 1 hour (the two snooze lengths are a planner default).
- Channels: `reminders` (high importance), `reminders_dnd` (used when the Do Not Disturb override is on),
  `timer_end` (silent; the app plays the end signal itself, section 6) and `timer_running` (low, silent).
  Earlier per-signal timer channels are deleted on start.
- Do Not Disturb override **(verify)**: first try a channel whose audio usage is "alarm" with the alarm
  notification category, which community reports say passes Do Not Disturb when alarms are allowed. If that
  fails on the phone, fall back to asking for notification-policy access and `setBypassDnd(true)`.

**Side effect to know about.** `setAlarmClock()` puts the alarm icon in the status bar and shows the time
as the phone's "next alarm". On the A54 (One UI 9, Android 17) no icon showed in the status bar
(2026-11-18), so `setAlarmClock()` stays. The fallback, if ever needed, is `setExactAndAllowWhileIdle()`
plus the battery exemption, with the weaker guarantee written down.

**Limits that no app can remove** (say so in the README and on the health screen): a user force-stop, and
some makers' background blocking until the app is allowed to autostart. In both cases nothing fires until
the app is opened again; catch-up then posts what was missed.

## 6. Focus timer

1. No foreground service. The end of each round is an entry in `ReminderScheduler`, so it fires even if the
   app is killed.
2. The timer always belongs to one task (decided 2026-11-19; the separate Focus tab is gone). Swiping a
   task right opens that task's timer as a pushed screen with back; leaving it never stops the timer. The
   task sheet's Focus row ("Focused 1 h 20 min · 4 sessions") has a play button that opens it too. One
   timer runs at a time: starting another task's timer ends the running one, and the Ready screen says so.
3. Phases (`FocusTimer`, `FocusRounds` in `:core`): idle, focus, break due, break. Only focus and break:
   no long break, no round numbers, no switch to turn breaks off. Nothing starts by itself, so an
   unattended phone stops after one round.
4. The timer screen has three moods. Ready to focus: the task's title with its round check box, the dial,
   presets 15, 25 and 50 minutes plus a fourth chip with the last length stepped to that is not a preset
   (`FocusPresets`; 90 until then), with − and + either side of the dial, a Sound / Vibrate / Both switch,
   the task's focus so far under its title, and one Start focus button. The dial reads like a kitchen
   timer (`FocusDial`): a solid arc of the time left on an hour's face (or the round's length, if longer),
   so starting a round does not move it, with the end time ("until 3:42 PM") under the countdown.
   Focusing or on a break: Pause or Resume, and Stop (End break on a break). Break time, after focus
   ends: "25 min of focus done", break presets 5, 10 and 15 minutes plus the same kind of fourth chip
   (20 until then), with − and + by the green dial, Skip break and Start break. The end or skip of a
   break goes back to Ready. The last lengths, both fourth chips and the signal are remembered in settings.
   A steaming mug at the end of the task's row switches Caffeinated (keep screen on), the same setting as in Settings: while it
   is on and a round or break counts down, `MainActivity` keeps the window awake (`keepsScreenOn`,
   `View.keepScreenOn`), on any screen, only while the app is in front.
5. Focus time is kept in `focus_sessions` (section 4). A round that ends on its own records its full
   length. Stopping early, completing or deleting the task, or starting another task's timer records the
   time spent, if it is 1 minute or more. Completing the task from the timer ticks it off (with undo) and
   closes the screen; completing or deleting it anywhere stops its timer quietly.
6. A now-focusing bar (`NowFocusingBar`) sits above the tab bar, and at the bottom of other screens, while
   a round runs or a break waits: the task's title and the countdown, the accent for focus, green for a
   break, "Break time" while the break waits. Tapping it opens the timer.
7. While a round runs, an ongoing notification on `timer_running` names the task and shows "Focus · ends
   at 11:42" (or Break) with a system-drawn countdown (`setUsesChronometer`, `setChronometerCountDown`,
   `setWhen(endsAt)`), and Pause and Stop (End break on a break). Nothing has to stay alive to keep it
   counting.
8. End alerts on `timer_end` name the task. A focus end offers Start break and Skip break; a break end
   offers Start focus. They have no Stop. An alert whose next step no longer applies (after a skip, say)
   is removed.
9. The end signal is played by the app (`EndSignal`), because a channel can't repeat a sound a set number
   of times; the `timer_end` channel itself is silent. Sound and Both play the phone's default
   notification sound three times at a focus end and twice at a break end; Both adds a 400 ms buzz to each
   sound. Vibrate-only plays full-strength 900 ms buzzes with 450 ms gaps in two groups split by a 1.2 s
   pause (`EndBuzz`): 3 + 3 at a focus end (about 8.4 s) and 2 + 2 at a break end (about 5.7 s). Longer
   than a notification, not an alarm.
10. Ringer mode decides what plays: in vibrate mode the long buzz plays whatever is picked; in silent mode
    it stays quiet. The Do Not Disturb override plays it on the alarm stream regardless. Verify all three
    signal choices in each ringer mode, and under Do Not Disturb with the override on. Task reminders stay
    ordinary single-alert notifications.
11. Focus stats (Settings → Focus → Focus stats): the all-time total, tiles for Today, This week (from
    Monday) and Sessions, a 7-day bar chart, the top 5 tasks (sessions of deleted tasks grouped as
    "Deleted tasks"), and one comparison card ("That's as long as 72 journeys of sunlight to Earth").
    Plain statistics; points and streaks stay a non-goal.
12. The comparison is picked from bundled facts (`FunFacts`) whose count for the total lands in 1 to 999,
    and the pick rotates daily. Offline. The facts and their sources: a laser to the Moon and back, 2.5 s
    (NASA lunar laser ranging); sunlight to Earth, 8 min 20 s (Smithsonian); one ISS orbit, about 92 min
    (NASA JSC); an adult mayfly's life, about 1 day (New World Encyclopedia); Apollo 11 from launch to
    landing, 102 h 45 min (NASA KSC); one orbit of the Moon, 27.3 days (NASA StarChild).

## 7. Quick-add parser (`:core`)

Input: the typed line, the current date-time, the list names, a day-first flag for numeric dates, and the
ranges the user tapped to un-recognise. (A 24-hour-clock flag turned out not to change parsing: "16:30" and
"4pm" mean the same either way, so it stays a display concern.) Output: title, date, time, priority, list,
and the character ranges that were recognised (for highlighting). English only in v1.

| Kind | Recognised |
| --- | --- |
| Relative day | today, tod, tonight, tomorrow, tmrw, tom, day after tomorrow |
| Weekday | full names always; three-letter forms only after "on", "next", "this", or as the last word |
| Offset | in N minutes, hours, days, weeks (and short forms) |
| Date | 25 dec, dec 25, 25 december 2026, 25/12, 25/12/26, 2026-12-25 |
| Time | 4pm, 4:30pm, 16:30, at 4, noon, midnight; morning 09:00, afternoon 14:00, evening 18:00, tonight 20:00 |
| Priority | p1, p2, p3 as whole words |
| List | `#name`, matched case-insensitively against existing list names; an unknown `#word` stays in the title |

Rules:

1. Match whole words only. A month name with no day number is not a date ("March for science").
2. The first date and the first time win; later ones stay in the title.
3. A time with no date means today if it is still ahead, otherwise tomorrow.
4. "at 4" with no am or pm: with no date or today, the next 4 o'clock after now; with another date, 7 to 11
   is morning, 12 is noon, 1 to 6 is afternoon.
5. A date with no year that has already passed means next year. Numeric date order follows the locale flag.
6. The title is the line minus the recognised parts. If that would leave it empty, recognise nothing.
7. Tapping a highlighted part excludes it, and the parser accepts that exclusion on the next pass.
8. Repeats are read as `SpanKind.REPEAT` ("every day", "every mon wed", "every month on the 5th"); a
   repeat with no date words starts on its first occurrence (today counts if its time is still ahead).
9. A planned length is read as `SpanKind.DURATION`, only after "for" and only with a minute or hour unit
   ("for 1h30", "for half an hour"); "Table for 2" and "for 3 days" stay text.

Tests are table-driven, at least 150 rows, and include negatives ("Read Tomorrow book", "sat down with
Sam", "May I call back").

Decided while building M1 (planner defaults, changeable on request):

9. A weekday on its own, or with "on", "by" or "this", is the next such day and today counts; "next friday"
   is the next Friday strictly after today. So on a Friday, "friday" is today and "next friday" a week out.
10. "by" introduces a date like "on" does ("Pay rent by friday").
11. A relative-day word capitalised in the middle of the line is a name, not a date ("Read Tomorrow book",
    "Call Tom"). The short forms "tod" and "tom" also need "on"/"by" or to be the last word, like short
    weekdays; "call tom" in lower case is therefore read as tomorrow, and tapping it undoes that.
12. "Last word" ignores trailing priority and list tags, so "Gym fri p1" still ends with "fri".
13. Morning, afternoon and evening count only directly after a date ("tomorrow morning"), after "this"
    ("this evening" is today) or in "in the morning"; "Morning run" stays a title.
14. Bare numbers are never times ("Buy 2 apples"); a time needs am/pm, a colon, "at", or a named time.
    Dotted numeric dates (25.12) are not recognised, so "1.5 kg" stays a quantity.
15. A date-only task with "date-only tasks get a reminder" switched off still gets the overdue reminder the
    next morning; the overdue setting governs that.

## 8. Screens

1. Today: Overdue, then today's timed tasks by time, then the rest in manual order. Tasks from every list.
2. Upcoming: a week strip at the top, tasks grouped by day. Tasks from every list. Calendar (Day, 3 days,
   Week, Month) is its own tab next to it; the four tabs are Today, Upcoming, Calendar and Lists.
3. Lists: the Inbox first, then the user's lists; create, rename, reorder, delete. A row outside its own list
   shows the list name. Adding from inside a list files the task there. Deleting a list asks first and
   deletes its tasks, with undo (planner default).
4. Add: a bottom sheet with the one-line field, live highlighting, and chips for what was recognised.
5. Task sheet: title, notes, date (its row reschedules), time, priority, sub-task checkboxes, and a Focus
   row with the task's focused time and sessions and a play button that opens its timer. (The "Next
   reminder" note was removed on 2026-11-19.)
6. Focus timer: a pushed screen per task (section 6), with the now-focusing bar on the other screens.
7. Search.
8. Settings, including Reminder health, Export / Import, a direct "Battery optimisation" row that
   opens the phone's battery setting for this app (the same action as the fix button on the health screen),
   and a Focus group with Focus stats, the end signal choice and Caffeinated. The Do Not Disturb override stays under
   Reminders.

Behaviour: swipe right opens the task's focus timer, swipe left deletes; undo snackbar after complete,
delete and bulk actions (soft delete, purged later); long-press for multi-select with bulk reschedule,
complete and delete; drag to reorder inside a section; new tasks go to the bottom.
Rescheduling lives in the task sheet's date row, the multi-select Reschedule button and Today's overdue
header.

Design: tokens in one file; one accent (ink blue, violet, teal or graphite) on plain neutrals, chrome only, red kept for overdue and deleting, signal colours for priority; a black background option for the dark theme; light and dark; no wallpaper-based dynamic
colour; system font; edge-to-edge; start/end layout only (right-to-left safe); works at 200% font size;
TalkBack labels; respects the system's animation-off setting; designed empty states. The palette in
`ui/theme/ColorTokens.kt` (red on white, chosen by the owner on 2026-11-18, replacing the first rose palette);
`ThemeContrastTest` keeps every pairing at WCAG AA, the signal colours included.

**Reminder health screen**: one row per check, green or red, each with a fix button.

1. Notifications allowed, and the reminder channels not silenced.
2. Exact alarms allowed (only Android 12 can say no).
3. Battery: exempt from optimisation, and not background-restricted.
4. Maker-specific steps chosen from `Build.MANUFACTURER`: Samsung (sleeping and deep-sleeping apps),
   Xiaomi, Oppo, Vivo, OnePlus, Huawei, Tecno, Infinix, and a generic fallback. Deep links to maker settings
   are best-effort, wrapped so a missing screen falls back to the app's system settings page. Take the
   steps from dontkillmyapp.com and re-check them; do not invent them.
5. "Send a test reminder in 1 minute".
6. Reminder history from `reminder_log`: due time, fired time, and a flag on anything late.

## 9. Checks

Rules a machine can check are checks, not sentences.

- `./scripts/verify.sh` runs everything: formatting and static analysis (detekt with a cognitive-complexity
  limit, Kotlin warnings as errors so shadowing fails the build), Android lint with warnings as errors and
  an empty baseline, all JVM tests, and a debug build.
- Permission tripwire: a test reads the **merged** manifest and compares it with the exact allowed list in
  section 5. A library that adds a permission fails the build. The manifest also carries
  `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>` as the fence.
- Backup round trip: export, wipe, import, compare the whole database.
- Migration test for every schema change.
- `./scripts/device-test.sh` runs instrumented tests on the connected phone or emulator.
- `./scripts/stop-dev.sh` stops Gradle daemons, the emulator and the adb server.
- `:core` compiles against the Java 8 API (`-Xjdk-release=1.8`), the level Android 8 offers, so a newer
  Java call (for example `LocalDate.ofInstant`, Android 14+) fails the build instead of crashing old
  phones. Android lint checks the same thing in `:app`.
- A bug fix ships with a test that was seen failing before the fix.

## 10. Milestones

Logic milestones can be committed when `verify.sh` is green. Anything the owner has to see on the phone
(M4 to M7) waits for their yes before the commit.

- [x] **M0 Skeleton.** (Installed and launched on the emulator on 2026-11-18; installing on the A54 is
  still to do.) Two modules, version catalog, theme token stub, empty Today screen, the three
  scripts, permission tripwire, lint and detekt, `README.md` (what it is, non-goals), `SECURITY.md`,
  `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md`. Done when `verify.sh` is green and the debug build installs on
  the emulator and the A54.
- [x] **M1 Core.** Domain model, parser with its table tests, reminder maths (next due, catch-up), sort
  rules. Done when the tests pass with no Android dependency in `:core`.
- [x] **M2 Storage.** Entities, DAOs, repository, settings row, the default list, soft delete, schema
  export. Writes go through `TaskRepository`, `ListRepository` and `SettingsRepository`; each write that
  can move a reminder calls the one scheduler hook. Soft-deleted rows are purged after one day.
- [ ] **M3 Reminder engine.** (2026-11-18: engine code and its JVM tests are in; the A54 spike and the
  device matrix are still to do, so this stays open.) Start with a one-day spike on the A54 answering every **(verify)** in section
  5, and write the answers back into this file. Then the scheduler, receivers, notifications with actions,
  the schedule mirror and catch-up, with a bare add field to create tasks. Done when the matrix below
  passes on the A54.
- [ ] **M4 Task screens.** Section 8 items 1, 2, 4, 5 and 7 (the lists screen is M7). (2026-11-18: built in the
  plain checkbox-list style: Today, Upcoming with the week strip, Search, the task sheet, quick-add
  highlighting with chips, undo, multi-select and drag to reorder. Checked on an emulator; waits for the A54.)
  2026-11-18, later: red-on-white redesign; the add bar opens from a round + button; a Calendar tab with Day,
  3 days, Week and Month (the month folds to the picked week as its day list scrolls); Upcoming links to it
  and has a Today button. Date and time words anywhere in the line make one moment and toggle together.
  2026-11-19: four tabs, Today, Upcoming, Calendar and Lists, with Calendar its own tab again. Swipe right
  opens the focus timer; rescheduling moved to the sheet's date row, multi-select and the overdue header.
  The sheet's "Next reminder" note is gone.
- [ ] **M5 Reminder health** and the first-run permission flow. (2026-11-18: the health screen with checks, maker
  steps, a test reminder and the history is built; the first-run flow is still to do.)
- [ ] **M6 Focus timer.** Section 6. (2026-11-18: built through the scheduler; on an emulator, with the app
  killed, a 1-minute round alerted on time. 2026-11-19: rebuilt around one task per timer, with the
  three-mood timer screen, the now-focusing bar, focus sessions in schema version 2 and Focus stats.)
  Done when, on the A54: a round started from a swipe ends on time with the app killed; the focus-end
  alert offers Start break and Skip break and the break-end alert Start focus, with nothing starting by
  itself; Stop and completing the task keep the time spent; the bar and the stats show it; and the end
  signal behaves as section 6 says in each signal choice and ringer mode, and under Do Not Disturb with
  the override on.
- [ ] **M7 Lists.** The lists screen and `#list` in quick add. Until then every task lives in "Daily".
  (2026-11-18: create, rename and open lists are built; deleting a list is not.)
- [ ] **M8 Export, import, settings.** (2026-11-18: the backup format, hostile-file checks, export,
  restore and the round-trip test are in; the pickers, confirmation and settings screen are still to do.) Export through the system "create document" picker and import
  through "open document", so no storage permission is needed. Treat the imported file as hostile: size
  cap, strict schema and version check, length and count caps, and one transaction that replaces
  everything after a confirmation. Re-run the scheduler after import. `allowBackup="false"` and data
  extraction rules that exclude everything. 2026-11-19: backup format version 2 adds focus sessions and
  drops the "breaks" setting; version 1 files are upgraded on import (`BackupUpgrade`). See
  `docs/backup-format.md`.
- [ ] **M9 Release preparation.** Code shrinking, signing with a keystore kept outside the repo, dependency
  verification metadata, icon, screenshots with made-up tasks, final README. Publishing anything needs the
  owner's explicit yes.

**M3 device matrix** (each must pass on the A54, with the reminder landing within a few seconds):

1. Screen off and the phone forced idle (`adb shell dumpsys deviceidle force-idle`).
2. Battery saver on.
3. App swiped away from recents.
4. Reboot, unlock, then the reminder time arrives.
5. Reboot and do not unlock; the reminder time arrives while locked.
6. Phone switched off across the reminder time; it fires after boot.
7. Clock change and time-zone change.
8. App updated (`adb install -r`) with a reminder pending.
9. Five reminders in the same minute give five notifications.
10. Do Not Disturb on: silent with the override off, alerts with it on.
11. App placed in Samsung's sleeping and deep-sleeping lists: record what happens, and the health screen
    must flag it.
12. Force-stop: nothing fires (documented limit); opening the app posts what was missed.
13. A task left undone yesterday reminds at the overdue time today, one notification per task, and again
    tomorrow if still undone.
14. With the early heads-up at 10 minutes, a 16:00 task reminds at 15:50.

**A54 results, 2026-11-18** (SM-A546E, One UI 9, Android 17). Times are when the notification posted.

| # | Result |
|---|---|
| 1 | One UI refuses a forced deep idle from the shell. Light idle with the screen off: fired 15:20:00.1. Real deep sleep is covered overnight by #13. |
| 2 | Pass: 15:09:00.2. |
| 3 | Pass: the swipe killed the process; fired 15:34:00.5. |
| 4 | Not run; #5 is the harder case. |
| 5 | Pass: fired 15:40:01.0 from the mirror while locked, logged once after unlock. One UI blocks USB while locked, so this needs the owner's eyes. |
| 6 | Not run. |
| 7 | Time zone failed first: the clock kept the start zone. Fixed in `DeviceClock`; then 16:25:00.0 and 16:26:00.1 India time. Manual clock change not run. |
| 8 | Pass: 15:48:00.5 after `adb install -r`. |
| 9 | Pass: five notifications, all posted at 16:17:00.2. |
| 10 | Waits for the settings screen (the override has no switch yet). |
| 11 | Pass with the app set to Restricted (Samsung's deep sleeping): 16:11:00.5. The health-screen flag comes with M7. |
| 12 | Pass: nothing fired; opening the app posted it at 16:05:26 (catch-up). |
| 13 | Waiting for 09:00 on 2026-11-19. |
| 14 | Waits for the settings screen; covered by JVM tests. |

Found while testing: `notifiedFor` is an instant, so switching the zone back can remind a task again for
the same wall-clock time. It errs towards an extra reminder, never a missed one; revisit with M4.

The focus timer adds its own check in M6: the end signal sounds three times at a focus end and twice at a
break end (or buzzes 3 + 3 and 2 + 2 when vibrate-only), then stops, in each of the three signal modes.

## 10a. Design refresh (2026-11-21)

The approved design boards (kept outside the repo) replaced the first look. Decisions, delegated by the
owner:

1. Accents ink blue (default), violet, teal and graphite; rose and orange clash with the signal colours.
   A "Black background" switch applies only in dark. Settings fields `accent` and `blackBackground`
   (database version 6, optional backup fields with defaults, so backups stay version 2).
2. The accent is chrome only. "Today" in a row is ink at weight 600; a time passed today stays grey.
3. Ticking: the ring flashes the accent at 1.12× for 180 ms and settles to done grey at 600 ms; no scale
   with reduced motion.
4. Sub-tasks folded by default; adding them happens in the task sheet only.
5. Upcoming: seven days by day, empty runs folded into one line, then "Later".
6. Calendar Day, 3-day and Week get a "No time" row for date-only tasks.
7. Multi-select: rounded-square markers, accent-container rows, a bottom bar with Complete, Reschedule,
   Move and Delete, and Select all.
8. No list sorting. Pause on the focus bar, Skip on the break bar, "See tomorrow" on All done.
9. Notifications: title = task, body = when · list, Complete and Snooze (10 min).
10. "today 11:30" after 11:30 stays 23:30 (section 7.4); the Date chip now shows the resolved time.
11. The parser learns "yesterday" and "next week".
12. The test reminder no longer adds a task; it goes through the one scheduling path.
13. Reminder history shows titles looked up live; the log still stores none.
14. "Week starts on" offers Phone, Monday and Sunday, with the phone's day in the hint.
15. The new launcher icon is the through-ring on solid #2563EB, with a matching status-bar icon.

## 10b. Inbox, Focus tab, repeats and no hidden tasks (2026-11-26)

A task added with its day tapped away landed undated in "Daily" and showed nowhere but that list. The
owner asked for that class of caveat to go, and for a Focus tab, Upcoming and Calendar in one tab and
repeating tasks. Decisions, delegated by the owner:

1. Five tabs: Inbox, Today, Upcoming, Focus, Lists, opening on Today. The Inbox tab is the default list's
   page (found by `is_default`, since a restored backup may give it any id) and leaves the Lists screen.
   Today stays only what's due. The owner chose this proven layout over a four-tab one where the Inbox
   sat in Lists (an undated task was then one tab and a tap away) or folded under Today. Search and
   Settings stay header actions.
2. The default list is the "Inbox"; a default list still named "Daily" is renamed by the v7 migration,
   which also adds `tasks.repeat` and drops the setting below. Backups move to format version 3 (v1 and
   v2 files still import; `docs/backup-format.md`).
   "Undated tasks get tomorrow" is gone. Today and Upcoming pre-set the add bar's Date chip (today, the
   picked day) and a list screen its list chip; the line starts empty and a typed word wins over a chip.
   Chip picks set the chip rather than writing words into the line. This follows the proven pattern; an
   earlier take wrote the screen's words ("today", "#groceries") into the line, which read as leftover
   text.
3. Any add, reschedule or sheet date change that sends a task off the screen in front says where it went,
   with View (or Undo). Snackbars swipe away and replace each other; they don't queue.
4. A today task added after its reminder time reminds next morning as overdue, not at once: with Today
   pre-setting today's date, pinging at once would fire on nearly every add after 10:00.
5. Upcoming's view pill: List, Day, 3 days, Week, Month. The picked day carries across views; the view is
   kept across rotation. The list starts with overdue tasks and today, as the proven pattern does, so a
   task dated today shows in Upcoming too; the app still opens on Today.
6. The Focus tab shows the running timer's task, else a picker: today's open tasks, matches while typing,
   and "Focus on “…”". A trimmed, case-insensitive match with an open task reuses it; otherwise an undated
   Inbox task is made. Stats fold same-titled tasks into one row.
7. Focus stats move from Settings to a button at the top of the Focus tab: 7 days, 30 days or all time,
   bars per day (per month for all time), where it went by task and by list. Settings plays both end
   signals exactly as a real end would.
8. Repeats: daily (every n days), weekdays, weekly on days (every n weeks), monthly on a day (clamped to the
   month's end) and yearly. Ticking one writes a done copy (fresh id, no repeat) and moves the task to the
   first occurrence after max(due date, today), so done lists, history and search work unchanged and focus
   time stays on the one task. Undo deletes the copy and restores the task's date and reminder state.
9. List names are unique, case ignored, so a `#tag` always means one list.
10. Audit fixes: undo for the sheet's date and time and for deleting a sub-task; a half-typed sub-task is
    kept when the sheet closes; a swiped-away date pick is kept; search covers sub-tasks; Upcoming and
    the calendar follow midnight.

## 10c. Planned lengths (2026-11-26)

The owner asked for a length per task, typed or picked, shown in focus, with reaching it while
focusing completing the task "with some animation". Decisions, delegated by the owner:

1. Reaching the plan offers Complete (the break pane's main button, the focus-end notification's
   action) with the plan ring filling; it never completes by itself, since completing hides the task,
   rolls a repeat and stops its reminders.
2. Typed only after "for" with a unit, as the proven pattern does; picked in the date sheet's Duration
   row (15 min to 3 h) and the task sheet's. The Date chip shows it after the day.
3. Progress counts all focus for a one-off task and today's for a repeating one, whose focus stays with
   it across occurrences. A round starts at the set length cut to what is left; a length picked by hand
   wins.
4. The column joins the unreleased v7 migration and the field joins backup format 3, so neither bumps.
5. The calendar draws a timed task as tall as its length, up to the next task's start.

## 11. Open decisions for the owner

1. **Alarm icon.** Settled 2026-11-18: no icon shows on the A54, so it stays as built.
2. **Planner defaults**, changeable on request: snooze length (10 min; the 1-hour snooze was dropped in the
   2026-11-21 design refresh); named times of day
   (section 7); the timer waiting for a tap after each focus and each break (section 6); overdue
   reminders repeating every day at 09:00 until the task is done (section 4); the timer's end signal
   sounding three times at a focus end and twice at a break end (section 6); the timer presets (15, 25,
   50 and 5, 10, 15 minutes) and the 1-minute minimum for a kept session (section 6).

## 12. Sources

- Schedule alarms: https://developer.android.com/training/scheduling/alarms
- Exact alarms denied by default (Android 14): https://developer.android.com/about/versions/14/changes/schedule-exact-alarms
- Direct Boot: https://developer.android.com/privacy-and-security/direct-boot
- Android 17 behaviour changes: https://developer.android.com/about/versions/17/behavior-changes-17
- Maker background restrictions: https://dontkillmyapp.com
