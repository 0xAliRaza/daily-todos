# Backup file format

Settings → Export writes one JSON file; Settings → Import reads it back and replaces everything after a
confirmation. Only files written by this app are accepted. Files from before the rename to Daily Todos carry
`"format": "daily-tasks-backup"` and still import.

## Version 3

```json
{
  "format": "daily-todos-backup",
  "version": 3,
  "exportedAt": "2026-11-18T12:00:00Z",
  "settings": {
    "defaultReminderTime": "10:00",
    "dateOnlyGetsReminder": true,
    "headsUpMinutes": 0,
    "overdueReminders": true,
    "overdueReminderTime": "09:00",
    "dndOverride": false,
    "focusMinutes": 25,
    "breakMinutes": 5,
    "focusCustomMinutes": 90,
    "breakCustomMinutes": 20,
    "timerSignal": "BOTH",
    "theme": "SYSTEM",
    "accent": "INK_BLUE",
    "blackBackground": false,
    "clockFormat": "H12",
    "weekStart": "PHONE",
    "haptics": true,
    "keepScreenOn": false,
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
  }],
  "focusSessions": [{
    "taskId": "…", "startedAt": "2026-11-18T10:00:00Z", "endedAt": "2026-11-18T10:25:00Z",
    "focusedMs": 1500000
  }]
}
```

- Dates are ISO dates, times are 24-hour `HH:mm` wall-clock values (no time zone), and instants are
  ISO-8601 UTC timestamps.
- `priority`: 0 none, 1 to 3 (1 is the most urgent). `headsUpMinutes`: 0, 10, 30 or 60.
  `timerSignal`: `SOUND`, `VIBRATE` or `BOTH`. `theme`: `SYSTEM`, `LIGHT` or `DARK`.
  `clockFormat`: `H12` or `H24`. `weekStart`: `PHONE`, `MONDAY` or `SUNDAY`.
  `accent`: `INK_BLUE`, `VIOLET`, `TEAL` or `GRAPHITE`.
  `firedBy`: `ALARM`, `CATCH_UP` or `BEFORE_UNLOCK`.
- `focusMinutes` and `focusCustomMinutes` are 1 to 180; `breakMinutes` and `breakCustomMinutes` are 1 to 60.
  The two custom lengths are the timer's fourth chip; a file without them reads as 90 and 20.
- A file without `clockFormat`, `weekStart` or `haptics` reads them as `H12`, `PHONE` and `true`.
- `keepScreenOn` keeps the screen awake while a focus round or break counts down; a file without it
  reads `false`.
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
- Deleted tasks and lists are not exported. The running focus timer is not exported.
- `focusSessions` holds the focus time kept per session. `focusedMs` is between 0 and the time from
  `startedAt` to `endedAt`. A session of a task that is not in the file (a deleted task) is exported with
  `taskId: null`, so its time still counts in the stats.

## Older versions

Every older version still imports; each is brought up one version at a time.

- Version 2 carries `settings.undatedGetsTomorrow`, which version 3 dropped: a task without a date now
  stays undated. On import the setting is dropped. Version 2 tasks have no `repeat` or `durationMinutes`.
- Version 1 also has no `focusSessions` and carries `settings.breaksEnabled`; on import the setting is
  dropped and the file is read as version 2 with no focus sessions.

## What import refuses

A file that is not this format, a newer version, unknown or missing fields, more than 1,000 lists, 50,000
tasks, 200,000 sub-tasks, 1,000 history entries or 200,000 focus sessions, a file over 20 MB, blank or
overlong text (a `repeat` over 32 characters), a `durationMinutes` outside 1 to 1440, duplicate ids, a task in a list that does not exist, a sub-task of a task that does not
exist, a focus session whose non-null `taskId` names a task not in the file, anything but exactly one
default list, invalid UTF-8, and any value this app would never write.

## Changing the format

A new optional field with a default keeps the version: older files still read, and the field takes its
default. Removing a field, renaming it or changing what it means is a new version with an upgrade path.
The app keeps reading every older version it has written.
