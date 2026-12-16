# Changelog

All notable changes to this project are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/).

## [1.2.0] - 2026-12-16

### Added
- **2 new work modes (10 total)**: **Fluid Fill/Drain** (`FLUID_FILL`) and **Two-Point Ramp** (`RAMP_PATH`)
- **Left-docked config sidebar**: Non-blurring docked sidebar UI with right-expanding 2-column flyouts and inline mode/geometry controls
- **Surface Convert Slope Filter (Slope Paint)**: `ALL` / `FLAT_ONLY` / `STEEP_ONLY` with configurable 10°–80° angle threshold
- **Brush vertical anchor**: `CENTER` / `BOTTOM` / `TOP` vertical alignment relative to the aimed block
- **Client workflow & visual aids**: Persistent bottom-left Status HUD (`hudEnabled`), `Ctrl/Alt + Scroll` quick adjustments (`QuickScrollAdjuster`), continuous right-click drag stroke undo merging (`StrokeSessionController`), 3D elevation reference grid (`showElevationPlane`), and cyan target block highlight
- **Server admin controls**: `config/pushdozer_server.json` (max brush radius, min OP level, creative mode requirement, per-player cooldown, player whitelist, disabled work modes) and `/pushdozer reload` command (OP ≥ 2)

### Changed
- Target Minecraft **1.21.10**, Fabric Loader **≥ 0.19.5**, Fabric API **0.138.4+1.21.10**, optional ModMenu **≥ 16.0.1**
- Version bumped to **1.2.0**

## [1.1.2] - 2026-10-10

### Changed
- Smooth raise/lower slider labels now vary by variant (Raise Depth / Lower Depth)
- Chinese surface convert toggle label: "Allow converting artificial blocks"
- Version 1.1.2; `fabric.mod.json` version injected from Gradle

## [1.1.1] - 2026-07-14

### Added
- **Surface** display mode: semi-transparent white exterior faces for brush preview
- `HandlerRegistry` for centralized terrain tool handler management
- `TerrainToolHandler` interface with default method stubs
- Unit tests for handler registry and undo/redo concurrency

### Changed
- Refactored handler registration from static fields to `HandlerRegistry`
- Surface preview uses greedy mesh merging (adapted from Director)
- Updated preview display mode cycle: Wireframe → Point Cloud → Surface → None

### Fixed
- Invalid Unicode quotation marks in `UndoRedoManager` causing compile errors
- Missing `TerrainToolHandler` interface referenced by registry

## [1.1.0] - 2026

### Added
- Minecraft 1.21.11 support
- Nested config structure (`brush`, `surface`, `planting`, `shoreline`, `preview`)
- Legacy config migration from flat JSON structure (same `pushdozer_config.json` file)
- GameTest coverage for undo sync behavior
- Batch block operations with cross-tick scheduling for large edits

### Changed
- Java 21 required
- Fabric Loader ≥ 0.18.2

[1.2.0]: https://github.com/Theopote/Pushdozer_Mod/compare/v1.1.2...v1.2.0
[1.1.2]: https://github.com/Theopote/Pushdozer_Mod/compare/v1.1.1...v1.1.2
[1.1.1]: https://github.com/Theopote/Pushdozer_Mod/compare/v1.1.0...v1.1.1
[1.1.0]: https://github.com/Theopote/Pushdozer_Mod/releases/tag/v1.1.0
