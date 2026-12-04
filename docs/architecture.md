# Architecture and data model

## Boundaries
Single Android app module initially; Compose screens own presentation and transient state, a ViewModel/controller coordinates use cases, Room owns durable structured metadata, MediaStore (internal class, not Android's shared gallery) owns app-private originals, and an archive codec handles portable snapshots via Storage Access Framework. No service locator framework, remote API or sync engine. Use stable UUID strings and UTC epoch milliseconds; represent ordering independently of timestamps when insertion is implemented.

## Entities
- Project: id, name, description, createdAt, updatedAt, status, optional cover photo id, checkpoint fields (state, lastAction, nextAction, problems, storage, precautions).
- Step: id, projectId, ordinal, capturedAt, title, notes, partsNote, warnings, restorationReviewed. A photo-less step is valid.
- Photo: id, stepId, relative file name, MIME type, capturedAt, orientation. Never store absolute paths or bitmap blobs. One-to-many photos is the target; the initial slice may represent a single photo per step.
- Annotation: id, photoId, kind, normalized geometry relative to displayed upright source, color, text/number and order. No destructive editing. Initial numbered markers are enough to validate geometry.
- Later: Component, ComponentEvent, Template, TemplateStep and revision history. Do not create unused tables yet.

Project 1:N Step 1:N Photo 1:N Annotation; component events eventually refer to project/step. Foreign keys and indexes for child links, deterministic order by ordinal/id, transactions for metadata changes and project timestamps.

## File durability
CameraX writes an app-private staging file. After success, Spor decodes a bounded preview to verify the JPEG, syncs the file, records a pending capture with the project and photo IDs, and renames the JPEG to its final UUID filename. Only then does it append the corresponding timeline step. The photo ID is also the step ID for newly captured photos in the current single-photo schema. The pending record is removed after the Room transaction commits.

On startup and when work resumes, Spor reconciles pending captures. It adds a valid finalized JPEG to its active project's timeline and recognizes commits that already completed, so a retry cannot add another step. Inactive projects retain their pending originals. Unfinished staging files and older unlinked originals are reported and retained because their integrity or project association cannot be established. A missing or unreadable referenced photo remains visible in timeline and review. The app renders bounded previews with orientation handled and keeps original bytes immutable.

## Data safety
Room schema version 2 adds an optional note to each numbered marker. Version 3 adds an optional parts note to each step with an empty default for older steps. The migration retains existing marker numbers, coordinates and relationships, with empty notes for existing markers. Commit exported schemas and verify migrations before upgrades. No destructive migration fallback. Disable platform automatic backup because the archive is the explicit portability mechanism; uninstall deletes private data. Handle low disk space, cancellation and errors, never report a write successful before persistence. Export/import validate IDs, relations, paths, counts and file sizes, and stage before committing. See archive specification.

## UI flow
Projects -> timeline -> capture -> save -> timeline. Pause from timeline stores a checkpoint and changes status; reopening shows checkpoint and Resume. Reverse review is explicit and tracks completion separately from forward work. Keep capture and notes reachable in the bottom action bar. Paused projects display the last checkpoint and a dedicated Resume work action. Reverse review is a separate screen with reviewed-step progress. Never present an observed action as a prescribed action.
