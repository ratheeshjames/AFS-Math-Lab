# Contributing to AFS Math Lab

Thank you for your interest in contributing to **AFS Math Lab**! Contributions of all kinds—bug reports, geometry kernel improvements, UI refinements, tests, and documentation—are warmly welcomed.

## Code of Conduct

This project adheres to the [Code of Conduct](CODE_OF_CONDUCT.md). By participating, you are expected to uphold this code.

## Getting Started

1. **Fork** the repository and clone your fork locally.
2. Ensure you have **JDK 21** and Android SDK packages `platforms;android-36.1` and `build-tools;36.1.0` installed.
3. Bootstrap the local debug signing keystore:
   ```bash
   base64 --decode debug.keystore.base64 > debug.keystore
   chmod +x gradlew
   ```
4. Verify your local environment builds and passes tests:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```

## Development Workflow

1. Create a descriptive branch from `main`:
   - `feat/<short-description>` for new features
   - `fix/<short-description>` for bug fixes
   - `docs/<short-description>` for documentation changes
   - `chore/<short-description>` for build/CI/tooling updates
2. Follow Kotlin official coding conventions (`kotlin.code.style=official`) and the formatting rules in `.editorconfig`.
3. Keep files modular and cohesive; avoid hardcoding colors or strings in Compose UI (use theme tokens and `strings.xml`).
4. Add or update unit/Robolectric tests under `app/src/test/java/` for any geometry kernel, command parser, serialization, or state logic changes.
5. Never commit private signing keystores (`*.jks`, `*.keystore`), `.env` secrets, or local build outputs.

## Commit Message Guidelines

We recommend [Conventional Commits](https://www.conventionalcommits.org/) so automated GitHub Release notes remain clear and scannable:

- `feat: add polar grid snapping support`
- `fix: handle vertical line intersection with x-axis`
- `docs: update GitHub Secrets signing instructions`
- `test: cover conic-axis intersection edge cases`
- `ci: cache Gradle dependencies in release workflow`

## Submitting a Pull Request

1. Rebase or merge the latest `main` into your branch.
2. Confirm `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug` succeed with zero errors.
3. Open a Pull Request using the repository PR template, describing the motivation, changes, and how you tested them (attach screenshots for UI changes).
4. Ensure all **Android CI** workflow checks pass.

## Reporting Bugs & Requesting Features

- Check existing issues first to avoid duplicates.
- Use the **Bug Report** or **Feature Request** issue forms and include device type, Android version, screen mode (Phone / Tablet / Workstation), and clear reproduction steps.
