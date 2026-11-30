# Backup file format

Settings → Export writes one JSON file; Settings → Import reads it back and replaces everything after a
confirmation. Only files written by this app are accepted. Files from before the rename to Daily Todos carry
`"format": "daily-tasks-backup"` and still import.

## Version 4

```json
{
  "format": "daily-todos-backup",
  "version": 4,
  "exportedAt": "2026-11-18T12:00:00Z",
  "settings": {
    "defaultReminderTime": "10:00",
    "dateOnlyGetsReminder": true,
    "headsUpMinutes": 0,
    "overdueReminders": true,
    "overdueReminderTime": "09:00",
    "theme": "SYSTEM",
    "accent": "INK_BLUE",
    "blackBackground": false,
    "clockFormat": "H12",
    "weekStart": "PHONE",
    "haptics": true,
    "lastBackupAt": "2026-11-18T12:00:00Z"
  },
  "lists": [{ "id": "default", "name": "Inbox", "position": 0, "isDefault": true }],
  "tasks": [{
    "id": "…", "listId": "default", "title": "Call bank", "notes": "", "priority": 1,
    "dueDate": "2026-11-19", "dueTime": "16:00", "repeat": "w/1/MO,TH", "durationMinutes": 60, "position": 0,
    "snoozedUntil": null, "notifiedFor": null, "completedAt": null,
    "createdAt": "2026-11-18T09:00:00Z", "updatedAt": "2026-11-18T09:00:00Z"
  }],
  "subtasks": [{ "id": "…", "taskId": "…", "title": "Find statement", "done": false, "position": 0 }],
  "reminderHistory": [{
    "taskId": "…", "dueAt": "2026-11-18T15:00:00Z", "firedAt": "2026-11-18T15:00:01Z", "firedBy": "ALARM"
  }]
}
```

- Dates are ISO dates, times are 24-hour `HH:mm` wall-clock values (no time zone), and instants are
  ISO-8601 UTC timestamps.
- `priority`: 0 none, 1 to 3 (1 is the most urgent). `headsUpMinutes`: 0, 10, 30 or 60.
  `theme`: `SYSTEM`, `LIGHT` or `DARK`. `clockFormat`: `H12` or `H24`. `weekStart`: `PHONE`, `MONDAY` or `SUNDAY`.
  `accent`: `INK_BLUE`, `VIOLET`, `TEAL` or `GRAPHITE`.
  `firedBy`: `ALARM`, `CATCH_UP` or `BEFORE_UNLOCK`.
- A file without `clockFormat`, `weekStart` or `haptics` reads them as `H12`, `PHONE` and `true`.
- `accent` is the colour of the app's buttons and selection; `blackBackground` gives the dark theme a pure
  black page. A file without them reads `INK_BLUE` and `false`.
- `repeat` is how a task repeats, in a compact form, or `null` for a task that does not; a file without it
  reads `null`. `d/N` every N days, `wd` Monday to Friday, `w/N/DAYS` on the given days every N weeks
  (two-letter days from `MO` to `SU`, comma-separated, each at most once), `m/N/D` on day D (1 to 31) every N
  months, and `y/N/MM-DD` on that day every N years. N is 1 to 365 with no leading zero. A repeating task's
  `dueDate` is its current occurrence.
- `durationMinutes` is how long a task is planned to take, 1 to 1440, or `null` for no plan; a file
  without it reads `null`.
- Exactly one list has `isDefault: true`.
- Deleted tasks and lists are not exported.

## Older versions

Every older version still imports; each is brought up one version at a time.

- Version 3 carries the focus timer's data, which version 4 dropped with the timer: `focusSessions`
  and the settings `focusMinutes`, `breakMinutes`, `focusCustomMinutes`, `breakCustomMinutes`,
  `timerSignal` and `keepScreenOn`. It also carries `settings.dndOverride`, dropped because reminders use
  only the standard notification channel. On import all of these are dropped; a version 4 file that
  carries any of them is refused.
- Version 2 carries `settings.undatedGetsTomorrow`, which version 3 dropped: a task without a date now
  stays undated. On import the setting is dropped. Version 2 tasks have no `repeat` or `durationMinutes`.
- Version 1 also has no `focusSessions` and carries `settings.breaksEnabled`; on import the setting is
  dropped and the file is read as version 2 with no focus sessions.

## What import refuses

A file that is not this format, a newer version, unknown or missing fields, more than 1,000 lists, 50,000
tasks, 200,000 sub-tasks or 1,000 history entries, a file over 20 MB, blank or overlong text (a `repeat`
over 32 characters), a `durationMinutes` outside 1 to 1440, duplicate ids, a task in a list that does not
exist, a sub-task of a task that does not exist, anything but exactly one default list, invalid UTF-8, and
any value this app would never write.

## Changing the format

A new optional field with a default keeps the version: older files still read, and the field takes its
default. Removing a field, renaming it or changing what it means is a new version with an upgrade path.
The app keeps reading every older version it has written.
