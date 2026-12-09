# JAPZ Family 360 — V1 preview
Two Android APKs from a single Gradle project. Parent: verified email/password. Child: anonymous Firebase account, explicit pairing with a parent UID, optional aggregate screen-time sharing using Android Usage Access. Parent can see shared daily minutes and set an informational daily goal. No location, background tracking, app blocking, remote locking, or enforced limits in this preview.
## Setup
1. In Firebase Authentication, enable Email/Password and Anonymous.
2. In Realtime Database > Rules, paste database.rules.json and Publish. Never use public test rules. Test using two devices and test accounts before real family data.
3. In GitHub Actions run Build Android preview; download the two APK artifacts. These are debug APKs for testing only, not signed production releases.
4. Parent registers, verifies email, signs in and shares parent UID privately. Child reads disclosure, creates a device account, enters parent UID and explicitly links. Child shares child UID privately. Parent enters child UID. Child enables Usage Access only if desired, then taps Share today's minutes. Parent refreshes to see the report, or sets a daily goal. Child can unlink at any time; access ends immediately. Goals are informational.
No service-account key is needed. Firebase client configuration is not an authorization mechanism. Database rules protect data; test them before use. To clear a child account, unlink and clear shared minutes first; administrator can remove account and residual records via Firebase console. This preview is not production-ready.
