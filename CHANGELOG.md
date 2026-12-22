# Changelog

All notable user-facing changes to **Agent Mesh** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Fixed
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
