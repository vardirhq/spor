# Portable archive format (v1 proposal)

The format is a ZIP archive with UTF-8 manifest.json and immutable JPEG originals at photos/<uuid>.jpg. Proposed extension .spor. A standard ZIP reader can extract originals and JSON without Spor. The format version is independent of Room's schema version.

Manifest: format="spor", version=1, exportedAt (UTC epoch ms), project (id, name, description, timestamps, status, checkpoint), steps (id, projectId, ordinal, timestamp, title, notes, warnings, restorationReviewed), photos (id, stepId, relative path, MIME type, byte length, SHA-256), annotations (id, photoId, type and normalized geometry). Optional later fields may be ignored only when they are explicitly backward compatible. Unknown major versions must be rejected with a clear error. Use UUID strings. Geometry is defined against the upright decoded image.

Importer rules: reject absolute paths, traversal, duplicate entries/IDs, invalid relations, invalid numbers, missing files, unexpected files, invalid MIME/decoding, digest or size mismatch. Bound manifest size, photo count and total decompressed bytes; stream instead of buffering whole archives. Stage under private storage, validate all contents, generate fresh IDs and remap all references for independent restored copies. Commit metadata in one transaction only after files are ready. On failure clean staging, preserve existing projects, and never overwrite originals. A failed export may leave a partial SAF document; report failure and never label it successful.

Export via ACTION_CREATE_DOCUMENT and import via ACTION_OPEN_DOCUMENT, no broad storage access. Human-readable reports are separate future formats. Until codec and round-trip tests exist this document is a design contract, not an implemented compatibility promise.
