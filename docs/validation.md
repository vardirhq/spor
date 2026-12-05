# Validation and known limitations

## Real-work scenario
Use a noncritical, safely prepared computer or household object. Record original condition, three photographed work steps and one note-only step. Mark a connector on an image, finish placing markers, and add a note to its number. Check the note during reverse review. Add an optional parts note through Edit step and check that it appears in reverse review. Pause with next action and a precaution. Force-stop the app, reopen, check checkpoint and original photos, resume, review newest to oldest and mark one reviewed. On a disposable debug project, remove one private JPEG and reopen the timeline. Its notes and step should stay visible with a missing-photo message. Export the project with **Export archive**, open the file with a ZIP tool and compare the photo hashes with `manifest.json` and with the originals. Import the file with **Import archive**, check that the restored copy has the same steps, notes, markers and photos, and that the original project is unchanged. Edit the copy and confirm the original stays as it was. Never rely on the app as safety advice.

## Measurements
Time from project open to saved photo; taps required; failed captures; readability in bright light; whether a second person can understand the record after a delay. Record device/API, build SHA, observed result and any failures.

## Automated coverage
Unit tests cover lifecycle transitions and marker coordinates. Android instrumentation covers Room ordering, checkpoint persistence across database reopen, markers and review. Capture storage tests exercise a successful save, byte preservation, interruption before and after the Room commit, repeated recovery, paused projects, invalid JPEGs and retention of unlinked files. CI builds and lints the debug app, runs unit tests and runs instrumentation on an API 35 emulator. Instrumentation also checks that editing a paused project preserves its checkpoint and timeline, and that retrying a committed draft creates no duplicate project or step. A UI walkthrough covers creating a project, adding a note, pausing, finding the checkpoint from the project list, resuming, and checking off a step in reverse review. Tests also cover upgrading marker data from schema 1, saving and clearing notes, and placing markers before adding a note in the UI. Tests also cover updating a schema 2 database and showing optional parts notes in the timeline and reverse review. CI captures the project list, timeline and review from that walkthrough. The real-work scenario still requires a physical device.

## Current limitations
- Initial vertical slice: project list, create, notes, single-photo steps, numbered markers, pause/resume, reverse review and project status transitions are implemented. The physical workflow remains unverified.
- Multiple photos per step, insertion/reordering, photo zoom, richer annotations and component tracking are not implemented. The proposed archive format is not a compatibility promise.
- Captures save immediately. Project details, notes, and checkpoints use explicit Save. A failed write keeps the draft open with its error so the user can retry. Unsaved drafts are transient. Missing and unreadable originals are reported on their timeline steps.
- Spor automatically recovers finalized JPEGs with a pending record and an active project. Interrupted staging files and older originals without a project link are reported and retained. There is no app UI to inspect or manually reattach those files. Storage pressure UI and marker editing/removal remain open.
- No destructive database migrations; schema export and migration tests are required before schema changes. Android private data is removed on uninstall. **Export archive** saves a project and its originals to a file of your choice, and **Import archive** restores one as a separate project. Do not use this build for irreplaceable work until export and restore have been verified on a device.

## Debug builds for device testing

Install the `spor-debug` artifact from a successful **Android** workflow run on `main`. It uses the application ID `no.vardir.spor` and the workflow run number for the version code. Every CI build, pull requests included, is signed with the public debug-only key in `app/debug-keystore.b64`, so each `spor-debug` APK installs as an update of the last and keeps the app's data. Its SHA-256 fingerprint is `6d059d180a411259fbff42f372066dbc85ceb0eba39565442e805d7aae06200a`; on `main` the workflow checks it before publishing the APK. No repository secret is needed.

The key is public: anyone can sign an APK that installs over a `spor-debug` build. It is for test devices only and must never sign a release.

Builds signed with the earlier private Spor Debug certificate (`a8ad7d41…7118`) or with individual runner keys cannot be updated in place. Uninstall them once before installing a build signed with the public key; uninstalling erases the app's private records.
