# Spor

A memory for physical work. Spor is an offline Android work journal that makes physical repairs, disassembly and maintenance easier to resume, understand, reverse and repeat.

**Status:** initial development; not a repair or safety instruction system.

- [Product specification](docs/product.md)
- [Data model and architecture](docs/architecture.md)
- [Portable archive format](docs/archive-v1.md)
- [Development roadmap](docs/roadmap.md)
- [Validation and known limitations](docs/validation.md)

The primary workflow is create a project, capture its original condition, record work, pause with a next action, resume and review the recorded steps in reverse. Use **Edit project** on the timeline to change its name or description.

Build with JDK 17, Android SDK 35 and Gradle 8.9: `gradle :app:assembleDebug :app:testDebugUnitTest`. CI builds a debug APK, runs unit tests and lint, and runs instrumentation on an API 35 emulator. Debug APKs are signed with the public debug-only key in `app/debug-keystore.b64` so CI builds install as updates; see [docs/validation.md](docs/validation.md).
