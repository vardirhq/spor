# Development roadmap

## 0. Foundation
Product contract, data relationships, storage invariants, archive format, acceptance and CI. Keep docs updated.

## 1. First vertical slice
Create/list projects, open timeline, capture and persist an original JPEG, add notes, pause with checkpoint, reopen after process death, resume, reverse review and mark reviewed. Implement real screens rather than placeholder navigation. Add a small non-destructive marker capability. Verify on a device with a computer disassembly.

## 2. MVP completion
Complete project lifecycle and management, multiple photos per step, basic annotations (marker/arrow/shape), step editing and ordering, robust recovery and missing-media UI, archive codec and round-trip/hostile input tests, import/export SAF UI, accessibility and workshop usability. Close all MVP gaps before release. Project name and description editing, resumable text saves, interrupted JPEG recovery and explicit missing-photo states are implemented. Archive export and import are implemented; device validation of a full export and restore remains open. Physical workshop validation remains open.

## 3. Workbench tools
Lightweight component tracking and storage labels, visual comparison and alignment, reusable procedures, HTML/PDF reports. A one-project PDF report is implemented; HTML reports remain open. Prioritize based on actual physical work, not feature count.

## 4. Validation and distribution
Signed builds with a stable application ID, repeatable installation/update, migration coverage, manual device checks and privacy audit. No cloud infrastructure required.

Release gate: every advertised feature reachable in app; demonstrate create/capture/pause/kill/reopen/review/export/delete test copy/import and inspect the originals. Document limitations and failures rather than claiming readiness prematurely.
