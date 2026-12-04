# Spor development guidance

Read docs/product.md, docs/architecture.md, docs/archive-v1.md and docs/roadmap.md before modifying functionality. Keep documentation and known limitations accurate. Use American English in code and documentation.

- Offline only: no INTERNET permission, accounts, analytics, ads or cloud dependency. Disable automatic Android cloud backup.
- Kotlin, Compose, Room, CameraX and app-private files. Keep originals immutable. Never put full photos in Room.
- Prioritize one-handed capture, immediate durable writes, clear failures and recovery. Do not silently delete work or use destructive database migrations.
- Reverse review is evidence, not an automatically safe procedure.
- Keep changes small and cohesive. Test data integrity and actual device workflows. Never claim an unrun test passed.
- Version persisted data and archives; validate imports before publishing any project. Avoid speculative abstractions.
