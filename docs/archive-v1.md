# Portable archive format (v1 proposal)

The format is a ZIP archive with UTF-8 manifest.json and immutable JPEG originals at photos/<uuid>.jpg. Proposed extension .spor. A standard ZIP reader can extract originals and JSON without Spor. The format version is independent of Room's schema version.

Manifest: format="spor", version=1, exportedAt (UTC epoch ms), project (id, name, description, timestamps, status, checkpoint), steps (id, projectId, ordinal, timestamp, title, notes, optional partsNote, warnings, restorationReviewed), photos (id, stepId, relative path, MIME type, byte length, SHA-256), annotations (id, photoId, type and normalized geometry). Optional later fields may be ignored only when they are explicitly backward compatible. Unknown major versions must be rejected with a clear error. Use UUID strings. Geometry is defined against the upright decoded image.

Importer rules: reject absolute paths, traversal, duplicate entries/IDs, invalid relations, invalid numbers, missing files, unexpected files, invalid MIME/decoding, digest or size mismatch. Bound manifest size, photo count and total decompressed bytes; stream instead of buffering whole archives. Stage under private storage, validate all contents, generate fresh IDs and remap all references for independent restored copies. Commit metadata in one transaction only after files are ready. On failure clean staging, preserve existing projects, and never overwrite originals. A failed export may leave a partial SAF document; report failure and never label it successful.

Export via ACTION_CREATE_DOCUMENT and import via ACTION_OPEN_DOCUMENT, no broad storage access. Human-readable reports are separate future formats. Spor writes and reads version 1 as described below. Until a release declares the format stable, it is not a long-term compatibility promise.

## Implemented export

**Export archive** in a project's options menu writes one project to a document chosen in the system save dialog, named like `Laptop hinge 2026-12-05.spor`. The archive contains `manifest.json` first, followed by each original byte for byte at `photos/<photo id>.jpg`, stored without recompression. The manifest is UTF-8 JSON with these fields:

- `format` `"spor"`, `version` `1`, `exportedAt`.
- `project`: `id`, `name`, `description`, `createdAt`, `updatedAt`, `status` (`ACTIVE`, `PAUSED`, `COMPLETED` or `ARCHIVED`) and `checkpoint` with `physicalState`, `lastAction`, `nextAction`, `problems`, `storage` and `precautions`.
- `steps` in timeline order: `id`, `projectId`, `ordinal`, `timestamp`, `title`, `notes`, `partsNote` and `restorationReviewed`. Spor does not store step warnings yet, so the field is absent.
- `photos`: `id` (the original's file name without `.jpg`), `stepId`, `path`, `mimeType` `"image/jpeg"`, `byteLength` and lowercase hex `sha256`. Note-only steps have no photo.
- `annotations`, ordered by step and number: `id`, `photoId`, `type` `"numberedMarker"`, `number`, normalized `x` and `y`, and `note`.

The project and its steps are read in one database transaction. Each original is hashed before the manifest is written and hashed again while it is copied. A missing original, or one whose size or hash changes during export, stops the export. On any failure Spor deletes the partial document when the storage provider allows it, otherwise it says an incomplete file may remain. Success is reported only after the archive is closed.

## Implemented import

**Import archive** on the projects screen opens a file with the system file picker and restores it as a new, independent project. The original project, if it is still on the device, is never changed.

1. The ZIP is streamed into a fresh folder under app-private `import-staging/`. Only `manifest.json` and `photos/<lowercase uuid>.jpg` entries are accepted, plus an optional `photos/` folder entry, in any order. Any other name, including absolute or traversing paths, and any repeated entry is rejected. The manifest is limited to 4 MiB, an archive to 2,000 photos of at most 64 MiB each, and the total to 4 GiB. Each photo is hashed and synced as it is written.
2. The manifest must have `format` `"spor"` and `version` `1`. A higher version asks the user to update Spor. Every field listed above is required except `partsNote`, which defaults to empty. Unknown fields are rejected, because this version cannot preserve them. IDs must be lowercase UUIDs and unique, steps must belong to the project and have distinct ordinals, each step may have at most one photo, each annotation must refer to a listed photo with a distinct positive number and coordinates from 0 to 1, and each photo's path, size and SHA-256 must match its file. Every staged photo must be listed, and each must decode as a JPEG.
3. Spor assigns fresh IDs to the project, steps, photos and annotations, then moves the photos into the originals under their new names and inserts the project in one Room transaction. Restored projects keep their status, checkpoint, timestamps and review marks; `updatedAt` is the import time, so the copy appears first in the list.

Any failure deletes the staging folder and any photos already moved, and existing projects and originals are untouched. If the process stops between moving the photos and the transaction, the moved photos are reported as photos without a timeline entry and kept; the import can be repeated. Leftover staging folders are deleted when Spor starts.
