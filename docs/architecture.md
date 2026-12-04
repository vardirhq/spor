# Architecture and data model

## Boundaries
Single Android app module initially; Compose screens own presentation and transient state, a ViewModel/controller coordinates use cases, Room owns durable structured metadata, MediaStore (internal class, not Android's shared gallery) owns app-private originals, and an archive codec handles portable snapshots via Storage Access Framework. No service locator framework, remote API or sync engine. Use stable UUID strings and UTC epoch milliseconds; represent ordering independently of timestamps when insertion is implemented.

## Entities
- Project: id, name, description, createdAt, updatedAt, status, optional cover photo id, checkpoint fields (state, lastAction, nextAction, problems, storage, precautions).
- Step: id, projectId, ordinal, capturedAt, title, notes, warnings, restorationReviewed. A photo-less step is valid.
- Photo: id, stepId, relative file name, MIME type, capturedAt, orientation. Never store absolute paths or bitmap blobs. One-to-many photos is the target; the initial slice may represent a single photo per step.
- Annotation: id, photoId, kind, normalized geometry relative to displayed upright source, color, text/number and order. No destructive editing. Initial numbered markers are enough to validate geometry.
- Later: Component, ComponentEvent, Template, TemplateStep and revision history. Do not create unused tables yet.

Project 1:N Step 1:N Photo 1:N Annotation; component events eventually refer to project/step. Foreign keys and indexes for child links, deterministic order by ordinal/id, transactions for metadata changes and project timestamps.

## File durability
Write camera capture into an app-private staging file. After success, validate nonempty readable JPEG, rename in the same directory to a UUID filename, then commit metadata. Do not publish failed captures. If metadata commit fails, retain or remove only the newly created unreferenced file with a visible error; never silently delete referenced files. Process death between rename and commit can leave an orphan; report/reconcile staging and orphans conservatively. Missing referenced media must remain visible as missing rather than removing the step. Keep original bytes immutable and render bounded previews with orientation handled. Use no external storage permissions.

## Data safety
Room schema version begins at 1, with explicit migrations before upgrades. No destructive migration fallback. Disable platform automatic backup because the archive is the explicit portability mechanism; uninstall deletes private data. Handle low disk space, cancellation and errors, never report a write successful before persistence. Export/import validate IDs, relations, paths, counts and file sizes, and stage before committing. See archive specification.

## UI flow
Projects -> timeline -> capture -> save -> timeline. Pause from timeline stores a checkpoint and changes status; reopening shows checkpoint and Resume. Reverse review is explicit and tracks completion separately from forward work. Never present an observed action as a prescribed action.
