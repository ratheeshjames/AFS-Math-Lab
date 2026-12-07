# Security Policy

## Supported Versions

Security fixes are applied to the latest release on the `main` branch.

| Version | Supported |
| :--- | :--- |
| Latest release (`1.x`) | Yes |
| Older versions | Best-effort / upgrade recommended |

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub issues.**

Instead, please report them privately using one of the following methods:

1. **GitHub Private Vulnerability Reporting** (preferred): Open the **Security** tab of this repository and select **Report a vulnerability**.
2. **Direct Contact**: If private reporting is unavailable, contact the repository maintainer via GitHub profile contact details.

When reporting a vulnerability, please include:
- A clear description of the issue and its potential impact.
- Steps to reproduce or a minimal proof of concept.
- Affected app version and Android OS version.

You can expect an initial acknowledgment within **72 hours** and periodic status updates until a fix is released.

## Security Practices in This Repository

- **Offline-First Design**: AFS Math Lab performs all geometry, algebra, and autosave computations locally on-device with no remote telemetry or server dependency.
- **Release Integrity**: Official GitHub Releases include `SHA256SUMS.txt` checksums so users can verify APK integrity before installing.
- **Signing Hygiene**: Production release keystores are stored exclusively in GitHub Actions Secrets and never committed to source control.
