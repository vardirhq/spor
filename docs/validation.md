# Validation and known limitations

## Real-work scenario
Use a noncritical, safely prepared computer or household object. Record original condition, three photographed work steps and one note-only step. Mark a connector on an image, finish placing markers, and add a note to its number. Check the note during reverse review. Add an optional parts note through Edit step and check that it appears in reverse review. Pause with next action and a precaution. Force-stop the app, reopen, check checkpoint and original photos, resume, review newest to oldest and mark one reviewed. On a disposable debug project, remove one private JPEG and reopen the timeline. Its notes and step should stay visible with a missing-photo message. Export and restore as an independent copy once available, then compare original hashes. Never rely on the app as safety advice.

## Measurements
Time from project open to saved photo; taps required; failed captures; readability in bright light; whether a second person can understand the record after a delay. Record device/API, build SHA, observed result and any failures.

## Automated coverage
Unit tests cover lifecycle transitions and marker coordinates. Android instrumentation covers Room ordering, checkpoint persistence across database reopen, markers and review. Capture storage tests exercise a successful save, byte preservation, interruption before and after the Room commit, repeated recovery, paused projects, invalid JPEGs and retention of unlinked files. CI builds and lints the debug app, runs unit tests and runs instrumentation on an API 35 emulator. Instrumentation also checks that editing a paused project preserves its checkpoint and timeline, and that retrying a committed draft creates no duplicate project or step. A UI walkthrough covers creating a project, adding a note, pausing, finding the checkpoint from the project list, resuming, and checking off a step in reverse review. Tests also cover upgrading marker data from schema 1, saving and clearing notes, and placing markers before adding a note in the UI. Tests also cover updating a schema 2 database and showing optional parts notes in the timeline and reverse review. CI captures the project list, timeline and review from that walkthrough. The real-work scenario still requires a physical device.

## Current limitations
- Initial vertical slice: project list, create, notes, single-photo steps, numbered markers, pause/resume, reverse review and project status transitions are implemented. The physical workflow remains unverified.
- Archive import/export, multiple photos per step, insertion/reordering, photo zoom, richer annotations and component tracking are not implemented. The proposed archive format is not a compatibility promise.
- Captures save immediately. Project details, notes, and checkpoints use explicit Save. A failed write keeps the draft open with its error so the user can retry. Unsaved drafts are transient. Missing and unreadable originals are reported on their timeline steps.
- Spor automatically recovers finalized JPEGs with a pending record and an active project. Interrupted staging files and older originals without a project link are reported and retained. There is no app UI to inspect or manually reattach those files. Storage pressure UI and marker editing/removal remain open.
- No destructive database migrations; schema export and migration tests are required before schema changes. Android private data is removed on uninstall. Do not use this build for irreplaceable work until archive export/restore is implemented and verified.

## Debug builds for device testing

Use the APK signed with the dedicated Spor Debug certificate for installs that should receive in-place updates. The application ID is `no.vardir.spor`. Keep the same signer for later builds and increase `versionCode` when publishing a new test version. The certificate SHA-256 fingerprint is `a8ad7d41d59807ab9619df0c6951ac13b6d6cec54f26d1e13c9a1a3903eb7118`.

The standard CI artifact uses the runner's debug key. Re-sign the verified APK for device distribution with the private `spor-debug-signing.p12` keystore and the `spor-debug` alias, then use `apksigner verify --print-certs` to check the fingerprint above. Keep the keystore outside the repository. CI does not sign with the dedicated key.

Android rejects in-place updates from differently signed builds. If an earlier CI build contains work, keep that installation until its data can be exported or an update is available with its original signer. Uninstalling erases the app's private records.
