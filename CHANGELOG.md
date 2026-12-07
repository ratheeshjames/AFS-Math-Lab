# Changelog

All notable changes to **AFS Math Lab** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- GitHub Actions CI workflow (`Android CI`) for automated JVM/Robolectric unit testing and Debug APK builds on `ubuntu-latest` with JDK 21, Gradle 9.3.1, and Android SDK 36.1.
- GitHub Actions Release workflow (`Android Release`) for tag-triggered and manual signed Release + Debug APK builds, SHA-256 checksums, and automated GitHub Releases with fallback signing support.
- Comprehensive project documentation (`README.md`, `CONTRIBUTING.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, `LICENSE`) and GitHub Issue / Pull Request templates.

## [1.0.0] - 2026-12-06

### Added
- Offline-first 2D dynamic geometry, function graphing, algebra, and spreadsheet workspace (**AFS Math Lab**) built with Kotlin and Jetpack Compose.
- Complete 11-group classic desktop toolbar with custom vector icons, expandable submenus, inline tool help text, and right-corner undo/redo/help/settings controls.
- Reactive DAG geometry kernel supporting points, intersections (including object-axis intersections and axis snapping), lines, polygons, circles, conics, angles, measurements, geometric transformations, sliders, and LaTeX text objects.
- Authentic classic desktop Graphics Style Bar, Preferences gear menu, right-click/long-press Object Context Menu, split-pane Object Properties dialog with spectrum palette, and color-coded Algebra Pane with glossy visibility marbles.
- Atomic session autosave to seamlessly resume constructions, viewport state, and spreadsheets across launches.
- Custom adaptive launcher icon and edge-to-edge responsive layouts for phones, tablets, foldables, and desktop/mouse environments.
