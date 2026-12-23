# Changelog

All notable user-facing changes to **Agent Mesh** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Added a flexible date, time, and recurrence picker for Planned Tasks supporting one-time runs, custom hourly/daily/weekly/monthly intervals (such as Monday & Wednesday every 2 weeks), optional end dates, live next-run previews, full searchable model selection matching the chat top bar, and editing or deleting existing tasks.
- Added a built-in **Planned Tasks** MCP tool so language models in chat can list, create, schedule, update, pause/resume, and delete background Planned Tasks on your behalf.

### Fixed
- Fixed custom MCP servers showing raw internal IDs instead of their display names in the Planned Tasks editor and task cards.
- Fixed the attachment bottom sheet (Photos, Camera, Document) opened from the composer `+` button not following the app's active theme (e.g., rendering in light mode when the app was set to dark mode).
- Fixed single-line text inputs expanding to two lines on focus by enforcing single-line placeholders and labels, tightening overly long hints, and moving secondary guidance to supporting helper text.

## [1.0.1] - 2026-12-21

### Changed
- Updated app launcher icon and localized Google Play Store screenshots and graphics.

### Fixed
- Fixed in-app browser tool behavior and session handling.

## [1.0] - 2026-12-18

### Added
- Initial release of Agent Mesh for Android with BYOK cloud providers, on-device LiteRT-LM models, MCP tools, in-app browser tool, scheduled tasks, and encrypted local storage.
