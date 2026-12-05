# Product specification

## Purpose
Spor is a local-first Android memory for physical work: version control as a metaphor for recorded physical states, not a promise of automatic rollback. It replaces disconnected gallery photos with an ordered, contextual work record.

## Users and situations
Repair technicians and home users disassembling computers, electronics, furniture or machinery; documenting cable routing, installations, troubleshooting, fasteners, maintenance and before/after states. Hands may be occupied; interruptions are normal.

## Product contract
- Project: name, description, optional cover, created/modified times, active/paused/completed/archived status, timeline, observations, components and outstanding work.
- Timeline: stable steps with timestamps, title, notes, an optional plain-text parts note, warnings, one or more original photos and associations to components. Eventually insert, reorder, duplicate and edit without unnecessary loss of history. Original condition is the first explicit step.
- Capture: project-bound camera, immediate durable save, minimal mandatory text, visible success/error, large targets and no unrelated gallery clutter.
- Annotation: separate normalized geometry for arrows, rectangles, circles, numbered markers, labels, highlights and freehand strokes; original image bytes unchanged. After placing numbered markers, add optional notes to individual numbers. Show these notes alongside their photos in reverse review.
- Pause/resume: record physical state, last completed action, next action, issues, component locations and precautions; show checkpoint when reopening.
- Reverse review: reverse ordered evidence, original photos, annotations, component locations and individual restoration completion. Never infer a safe reversal or generate repair instructions.
- Components (after MVP): name, quantity, original and temporary locations, status and photos; lightweight, step-associated tracking.
- Visual comparison (after MVP): side by side, before/after and manually aligned adjustable overlays.
- Procedures (after MVP): create reusable templates from completed projects; ordered reference steps, photos, annotations, requirements and checklists; new executions are independent.
- Portability: self-contained versioned archives, original-photo and structured metadata export, import/restore, a human-readable PDF record of one project (a record of what was observed, never instructions), later HTML.

## UX
Four principal areas: projects, timeline, capture/annotation and review. Use readable high-contrast screens, large touch targets, one-handed operation, automatic saving, explicit missing-media/error states, and no required connectivity. Do not demand a title for every shot.

## MVP release gate
Project management, direct capture, chronological timeline, notes, basic non-destructive annotation, pause/resume, reverse review, reliable storage and archive import/export must all be usable and validated. Advanced component tracking, comparison, templates and reports are deferred.

## Non-goals
Not a notes app, general gallery, full inventory, social network, AI assistant, enterprise field-service product or automatic technical/safety authority. No internet permission, accounts, subscription, advertising, analytics or AI dependency. Optional future sync must never become mandatory.

## Success
After weeks away, a user can reconstruct what happened, where parts belong and what comes next. Spor should be opened before taking equipment apart. Measure capture latency, interruption recovery, reverse review usefulness, completeness, export/restore and process-death survival.
