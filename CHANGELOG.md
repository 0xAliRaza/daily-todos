# Changelog

All notable changes are listed here. The format follows Keep a Changelog, and versions follow semantic
versioning.

## 0.4.0 — 2026-11-30

Daily Todos goes back to its one job: tasks, and reminders that always fire. The focus timer is removed.

### Removed

- The focus timer: the Focus tab, the timer screen and its notifications, the bar showing a running round,
  focus stats, the task's focused time and Focus button, and Settings › Focus (end signal, sounds,
  previews and Caffeinated). Updating to this version deletes your focus history; export a backup first
  if you want to keep it as a file.
- The Do Not Disturb setting and its Reminder health row. Reminders follow your phone's Do Not Disturb
  rules like any other notification.
- Backups from earlier versions still import; their focus history, timer settings and Do Not Disturb
  setting are skipped.

### Added

- A reminder turns a dark screen on for a moment, once however many arrive together. This adds the wake
  lock and turn-screen-on permissions.

### Changed

- Swiping a task right reschedules it: the date view opens, with undo. Screen readers get the same
  Reschedule action.
- Reminders use the phone's own notification sound on the standard reminders channel.
- Upcoming's Month view lists what was done on the picked day and when, without focus time.
- Four tabs: Inbox, Today, Upcoming and Lists.

### Fixed

- Opening the app no longer flashes the default theme or an empty Today before your own.

## 0.3.0 — 2026-11-26

### Added

- Planned lengths: type "for 1 hour", "for 30 min" or "for 1h30", or pick one in the Duration row. The
  Date chip and the task's row show it, the calendar draws the task that tall, and its focus timer shows
  what is left, starts the round on it and offers Complete once the planned time is reached.
- Repeating tasks: type "every day", "every weekday", "every mon wed", "every 2 weeks" or "every month on
  the 5th", or pick one from the Repeat chip or the task's Repeat row. Ticking one keeps a done copy for
  the day and moves the task to its next day, with undo.
- A Focus tab: type what you're working on, an open task or a new one (typing the same title again
  reuses it), and start. Focus stats open from its chart button: 7 days, 30 days or all time, with where
  the time went by task and by list.
- Settings can play the exact focus-end and break-end signals.
- An Inbox tab, first in the bar: everything not filed in a list of your own, dated or not.
- Tapping an "added" note goes to where the task went.
- A note says where a task went when it lands off the screen you're on ("“Call bank” added · No date ·
  Inbox"), with View.

### Changed

- The default list is now the Inbox ("Daily" lists that were never renamed are renamed).
- Upcoming holds the calendar: one pill switches between List, Day, 3 days, Week and Month.
- Upcoming starts with overdue tasks and today, then the days ahead.
- The add bar's chips start on the screen's day and list (today on Today, the picked day in Upcoming),
  and a pick from a chip sets the chip instead of writing words into the line. An undated task stays
  undated: the "undated gets tomorrow" setting is gone.
- Recognised words in the add line get a quieter tint.
- Snackbars swipe away, and a new one replaces the one showing instead of waiting behind it.
- Search also finds tasks by their sub-tasks.

### Fixed

- A task added with its day tapped away showed only inside its list, with no word of where it went.
- Changing a task's date or time in its sheet, and deleting a sub-task, had no undo.
- A half-typed sub-task was lost when the sheet closed, and a date picked and swiped away was dropped.
- "tonight 10pm" was read as 8 PM; a clock time beside "tonight" or "this evening" now wins, before or
  after it.
- Back with the add bar open left the app; it now closes the bar and keeps the draft.
- A tap on the end of a short chip label could hit its × and clear it instead of opening it.
- Two lists could share a name, so a tag could mean either.
- Upcoming and the calendar kept yesterday as today after midnight until reopened.

## 0.2.1 — 2026-11-21

### Fixed

- A task set inside its own early heads-up (11:33 PM set at 11:31 PM with a 10-minute heads-up) never
  reminded. It now reminds at the task's own time.

## 0.2.0 — 2026-11-21

### Changed

- A new look: a bolder type scale, a large title that collapses on scroll, one outlined icon set, one
  filled selection style everywhere, sheets with handles that open to full height, and a new app icon,
  the through-ring.
- Pick an accent (ink blue, violet, teal or graphite) and a pure black background for the dark theme.
- Reminders read better: the task's title, then when and which list, with Complete and Snooze (10 min).
- Today pins Completed at the bottom when everything is done, with "See tomorrow". Upcoming folds empty
  days and groups everything after the week under Later. The calendar gets a "No time" row.
- Multi-select can move tasks to another list and select all. Undo names the task.
- The add bar grows to three lines and its Date chip shows the date and time it understood.
- Sub-tasks start folded in lists.

### Fixed

- The test reminder no longer adds a task to the Daily list.
- "yesterday" and "next week" are understood when adding a task.
- "Week starts on" no longer shows the phone's day twice; the date picker follows it on every Android
  version.

## 0.1.0 — 2026-11-19

The first release.

### Added

- One-line quick add that reads the date, time, priority and list as you type ("Call bank tomorrow
  4pm p1", "Milk #groceries"), with recognised words highlighted and tap-to-undo; pickers for date,
  priority and list; a new "#tag" makes a new list.
- Lists with open counts, rename and delete; one built-in "Daily" list; sub-tasks; three priorities.
- Today (overdue first, with "Reschedule" for all of them) and Upcoming with a week strip and a Day,
  3-day, Week and Month calendar in its own tab; search; swipe right to focus on a task, left to delete
  it; multi-select with Reschedule; drag to reorder; undo on every action. Swipe sideways on an empty
  area to move between tabs. Times typed without a colon ("429pm", "4p", "1030a", "at 1630") work too.
- The calendar shows what was done on a picked day and how long each task was focused.
- Reminders that always fire: exact alarms, one notification per task with Done and snooze, early
  heads-up, overdue reminders on following mornings, catch-up after the phone was off, re-arming after
  restart, update and clock changes, and reminders before the first unlock.
- Reminder health: permission and battery checks with steps per phone maker, a test reminder, and a
  history of when each reminder was due and when it fired.
- Focus timer for each task: focus and break rounds whose ends are scheduled like reminders, nothing
  starting by itself, and the time spent kept even when stopped early. A now-focusing bar shows the
  running round on every screen. Ends signal with the phone's notification sound, a long vibration, or
  both; notifications name the task and offer the next step. Drag around the dial to set a round's
  length. Caffeinated keeps the screen on while a round counts down.
- Focus stats: the all-time total, today, this week, sessions, a 7-day chart, the top tasks, and a
  comparison with something that takes a known time.
- Settings: a 12-hour or 24-hour clock, the week start (the phone's, Monday or Sunday), haptic feedback,
  and export and import of everything as one JSON file (format version 2, which includes focus sessions;
  see `docs/backup-format.md`).
- Light and dark themes with one ink-blue accent, and a focus-dial app icon.
