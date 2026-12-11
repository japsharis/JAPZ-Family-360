# V6 video-inspired feature preview
Publish updated database.rules.json before using new features. Update both devices. Existing pairing and aggregate reports stay compatible.
- Home, History, Tasks, Map, Others fixed navigation. Child switcher stores locally named profiles per parent login. Removing a profile only removes this phone's shortcut; child unlinks from child app.
- Entertainment, Always available, Always blocked are advisory app categories. Parent can search shared app names, classify, and save. App usage details stay private until the child explicitly shares top 20 app names and minutes. Child can erase detailed reports/history. The history shows last seven shared daily totals, not continuous tracking. No foreground-app or message monitoring.
- Tasks: one active task per child, child marks complete, parent approves; reward remains informational. Home/school name is a reminder, not a geofence. Location remains one-time opt-in.
- OS-level blocking, device unlock, new-app installation restriction, background GPS, extra adult access, PIN and automatic exercise scoring are not implemented.
- V5 updater retained; stable signing secrets must be configured before V6+ public release publication. Debug APKs still available in Actions artifacts. If signatures differ, do not uninstall a linked child app before unlinking. No silent updates.
- Test with two test devices, including unlinked access denial and report deletion. Older child apps cannot erase V6 paths: use V6 on both devices. Daily history is retained until erased; no automated retention cleanup.
