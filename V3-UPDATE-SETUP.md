# V3 update notices
Both apps check Firebase appUpdates when opened and have a manual Check for updates link. The prompt compares versionCode with the installed version. Later suppresses reminders for the same version for 24 hours; a higher version can prompt immediately. A failed check does not prevent using the app.
## One-time Firebase setup
Publish database.rules.json in Realtime Database Rules. Existing family rules are unchanged. The only public-readable path is appUpdates, which must contain non-sensitive release metadata only. Client writes remain denied.
## Publish a release
After a successful build and device testing, copy the JSON in the GitHub Actions job summary into the appUpdates node using the Firebase Console. Keep versionCode numeric, versionName string, runId string and notes string. Use the run ID of the tested build. Do not place credentials or family data under this path. This announcement is manual; clients detect it automatically. V1 and V2 have no update checker and must install V3 first.
## Installation
Update Now opens the fixed private repository's GitHub Actions run page. Users must have repository access, sign in, download and extract the ZIP, and confirm Android installation. Debug signing may vary by runner. Do not uninstall a linked anonymous child app before unlinking it; reinstall requires pairing again. Production in-place upgrades require consistent release signing. No silent install or embedded GitHub token.
