# ChuoPulse

Android app (Kotlin + Jetpack Compose) for university campuses in Tanzania: timetables, announcements,
course materials, deadlines, quizzes and submissions. The backend is Supabase.

## Layout

```
core/                        Shared Android library: data, view models, theme, components and all screens
app-owner/                   com.willykez.campconnect.owner     platform owner (app manager)
app-admin/                   com.willykez.campconnect.admin     campus administrators
app-lecturer/                com.willykez.campconnect.lecturer  lecturers
app-student/                 com.willykez.campconnect.student   students (including class representatives)
supabase/migrations/         Schema, row-level security, limits, audit, hardening, quiz removal (5 files)
supabase/functions/          Edge Functions: admin-create-user, admin-manage-user, ai-analyze, ai-timetable,
                             campus-wipe-files, confirm-signup, storage-cleanup (+ _shared)
supabase/diagnostics.sql     Read-only health and security audit (run it after every deploy)
supabase/tests/              Database and Edge Function tests (run_all.sh, edge/run.ts)
tests/jvm/                   Logic tests for the offline cache, document reader, timetable assistant and app roles
.github/workflows/           Build, backend deploy, signed release
.env.example                 Build settings template
```

## The four apps

All four use the same Supabase project and the **same accounts**: one email and password works in every app.

* Each app only serves its own kind of account. Signing in with another kind shows a "wrong app" screen with a button
  that opens the right app (if installed) and a sign-out button. **Nothing is loaded** in the wrong app: no sync, no campus data.
* Sign-up exists only in the student and lecturer apps, each fixed to its own role. Owner and administrator accounts are
  created by the app manager or a campus administrator, so those apps have sign-in only.
* Tabs differ: students and lecturers get Home, Timetable, Materials, Deadlines, Profile; administrators get Home, Timetable,
  Admin (people, setup, AI timetable assistant), Deadlines, Profile; the owner app is the platform screen.
* Each app has its own colours (Student blue, Admin green, Lecturer amber, Owner slate; palettes in `core/.../ui/theme/Brand.kt`,
  names and icons in `AppIdentity.kt`), sign-in wording, icon, name and storage, so sessions are separate. Security is still enforced by the server
  (row-level security); the separate apps add clarity and control, not a replacement for it.
* Role rules live in `core/.../data/model/AppKind.kt`. Each app's `MainActivity` only sets its `AppKind`.

## Build the apps

1. Create a Supabase project, then `supabase link --project-ref YOUR_PROJECT_REF && supabase db push`.
2. Copy `.env.example` to `.env`; set `SUPABASE_URL` and `SUPABASE_ANON_KEY` (publishable/anon key only, never the service-role key).
3. `./gradlew :app-student:assembleDebug` (or `:app-owner`, `:app-admin`, `:app-lecturer`). A release build fails fast if the two values are missing.

## Deploy the backend

Run the **Deploy backend** workflow (or `supabase db push --remote` and `supabase functions deploy <name>`;
`confirm-signup` needs `--no-verify-jwt`). Then:

* Run `supabase/diagnostics.sql`: checks 1-4 must return no rows.
* Dashboard: Authentication -> Providers -> Email -> **Confirm email OFF** (people wait for an administrator to approve them).
* Set the secret `CLEANUP_SECRET` and schedule the `storage-cleanup` function every 15 minutes
  (header `x-cleanup-secret`). It removes files of deleted rows and wiped campuses.
* Enable the `pg_cron` extension to prune old notifications and queue unused files.

## Features worth knowing

* **Offline:** every sync is cached on the phone. Without a connection the app shows the last synced timetable,
  announcements and deadlines, with the sync time on the Profile screen. Changes need a connection. Signing out clears the cache.
* **AI timetable assistant** (campus administrators, Campus setup): upload a timetable or course list (PDF, Word, Excel, CSV,
  photo). The `ai-timetable` function proposes programmes, courses, lecturer assignments and weekly sessions; the administrator
  ticks, edits or removes each item, clashes with the existing timetable are flagged, and only approved items are added.
  It uses the same AI key and daily allowance as document analysis.
* **Document viewer:** PDF pages, images, Word (`.docx`, `.odt`) with headings, lists and tables, spreadsheets
  (`.xlsx`, `.ods`, `.csv`, `.tsv`) as a grid with sheet tabs, zip listings, slides and text. Legacy `.doc`, `.xls`, `.ppt` show
  the text that can be recovered and offer "open in another app".
* **Submissions:** filters by course and status, summary counts, typed file icons and a Late marker.

## Existing project (migrations were merged from 15 files into 4)

Your database already has the 15 old migration names in its history. Tell the CLI the 11 removed ones are gone
(this only edits the history table, it runs no SQL), then push:

```
supabase migration repair --status reverted 20261024000000 20261025000000 20261026000000 20261027000000 20261031000000 20261101000000 20261102000000 20261103000000 20261105000000 20261106000000 20261107000000
supabase db push
```

`20261021000000`, `20261030000000` and `20261104000000` keep their numbers, so they stay recorded as applied.
A brand-new project needs nothing special: `supabase db push --remote` applies all five in order.
`20261109000000_remove_quizzes.sql` deletes the old quiz tables and their data on an existing project.

## App manager

The manager's address is reserved in the database and nobody can claim it by signing up. Create the account in the
dashboard (Authentication -> Users -> Add user, "Auto Confirm User" ticked), then run once in the SQL editor:

```sql
select public.owner_make_manager('abcplan2023@gmail.com', 'a-long-new-password');
```

This sets the password, ends any existing session on that account and attaches the manager profile.
Administrators then enrol an authenticator app on first sign-in.

## Release

Repository secrets: `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_ACCESS_TOKEN`, `SUPABASE_DB_PASSWORD`,
`SUPABASE_PROJECT_ID`, `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, optional `AI_API_KEY`,
`AI_PROVIDER`, `AI_MODEL`, `CLEANUP_SECRET`. Push a tag such as `v1.0.1` to publish a signed APK and AAB for each of the four apps.

## Security model

The server enforces campus membership, account approval, enrolment, audience and role through row-level security on
every query; the app only filters for convenience. Never put the service-role key, database password or access token in
the app, in `.env` or in Git. The session is stored encrypted with the Android Keystore; app backup is off.


## Reports (PDF), timetable import and the student list

* **Reports (PDF)** is in the top-bar menu of the Admin, Lecturer and Student apps. The engine is `data/reports/PdfReport.kt`
  (Android's own `PdfDocument`, no library); the layouts and filters are in `ReportBuilder.kt`; the screen is `ReportsScreen.kt`.
  * Campus administrator: students by programme, lecturers by department, all programmes, all departments, all users, campus timetable.
    Filters: programme, course and sex.
  * Lecturer: *My students* (also listed on screen), *My courses* (with student counts) and *My timetable*.
  * Student: *My timetable* and *My courses*.
* Who may see which people is decided in the database by `public.report_people()` (migration `20261128000000_reports_and_roster.sql`):
  a campus administrator gets their own campus, a lecturer only the students of the courses and programmes they teach.
  The migration also adds `profiles.sex` and `set_my_sex`, `admin_set_sex`, `admin_set_sex_by_email`.
* **Sex** is set by the person (Reports screen), by the administrator (edit a person) or in bulk add
  (`name, number, email, F` or `M`, optionally followed by a password).
* **Timetable import**: a file (CSV, Excel, Word, PDF) with rows `Day, Time, Course Code, Course Name, Venue` is read by
  `TimetableTableParser` without the AI. New course codes are added with the name from the file and their programme is detected
  (programme named in the heading, else the code letters, else the programme's initials). The result goes through the same review,
  clash checks and apply steps as the AI import. Files that are not in this format still go to the AI.

## Starting passwords (first sign-in)

* A password an administrator (or the app manager) sets for someone is only a **starting password**: when an account is created
  (single add, bulk add, or a campus's first administrator) or a password is reset, the Edge Functions call
  `mark_starting_password()` (migration `20261129000000_starting_passwords.sql`).
* On the first sign-in the app shows **Choose your own password** (`FirstPasswordScreen`). Until that is done the database treats the
  account as not active (`is_active`, `is_student`, `is_lecturer`, `is_admin` are false), so the starting password opens nothing else.
  `complete_password_change()` only clears the mark when the stored hash really changed; the person cannot clear the mark themselves
  (`protect_profile_columns` guards it), and nobody can read `password_starts`.
* **Bulk add** gives every person a different starting password (like `K7MQ-X2PF`), can import an Excel/CSV/Word list (a header row
  `Name, Number, Email, Sex, Password` fixes the column order) and ends with a printable **Starting passwords** PDF.
* After deploying, redeploy the Edge Functions (the Deploy backend workflow does it) so they mark new passwords.

## Calendar (.ics) timetable import

Import a calendar file such as a Google Calendar export in the timetable assistant. Each event is a class, written as
`CODE - Course name (Lecturer) | Venue`: the day comes from the weekly repeat rule (BYDAY) or the event's date, the times are the
event's, and UTC times move to the calendar's own zone. Events with no course code are skipped and counted.

## Assignment files

An assignment's attached brief (question paper, PDF, Word, PowerPoint, Excel, image, zip; up to 25 MB) is uploaded to the private
`assignments` bucket (`assignments/<uploader uid>/<file>`, migration `20261130000000_assignment_files_and_ai_keys.sql`) and saved on the
assignment (`deadlines.attachment_path/name/size`). Everyone who can see the assignment can open the file; the phone downloads it with the
other synced files, so it also opens offline. Replacing or removing the file, or deleting the assignment, queues the old file for cleanup.
Assignments posted before this update have no file: edit them and attach it again.

## AI (each person's own key)

* Document summaries and the timetable assistant use a **real AI only**. The old on-phone "analyser" that produced a made-up summary is gone:
  without a working key the document shows the reason and a Retry button.
* Menu > **My AI key**: choose Gemini (free tier), Groq (free tier), OpenAI, Claude or OpenRouter, paste a key, and it is tested with the
  provider before it is saved. It is stored **encrypted** in `user_ai_keys` (key derived from the project's service-role key), is never sent
  back to any app, and is read only by the `ai-analyze` / `ai-timetable` functions. A person's own key is not metered.
* The app manager's shared key (AI settings, or the `AI_API_KEY` secret) still works as a fallback, with its daily limit.
* Deploy the new `ai-key` function (the Deploy backend workflow does).
