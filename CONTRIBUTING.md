# Contributing to WalletQ

Thank you for your interest in contributing to WalletQ. Contributions from Android developers, Kotlin developers, testers, designers and documentation writers are welcome.

WalletQ is a free and open-source Android personal finance application. Its priorities are financial correctness, independent profile isolation, privacy and offline-first operation.

## Before you start

1. Read the [README](README.md) to understand the product and current feature status.
2. Review [Architecture](docs/architecture/ARCHITECTURE.md), [Financial Rules](docs/finance/FINANCIAL_RULES.md), [Development Setup](docs/development/DEVELOPMENT_SETUP.md), and the [Roadmap](docs/project/ROADMAP.md).
3. Search existing [issues](https://github.com/Dr-SuBZeRo/WalletQ/issues) before opening a new one.
4. For substantial changes, open an issue first to discuss the proposed approach.

## Development environment

- JDK 17
- Android SDK 36
- Minimum supported Android version: API 26
- Gradle Wrapper supplied by the repository
- Kotlin and Android Gradle Plugin versions defined by the project

Clone the repository:

```bash
git clone https://github.com/Dr-SuBZeRo/WalletQ.git
cd WalletQ
```

Build and test (Windows PowerShell):

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
.\gradlew.bat assembleDebug --no-daemon
.\gradlew.bat lintDebug --no-daemon
```

On macOS or Linux, use `./gradlew` instead of `.gradlew.bat`.

Do not commit local signing properties, keystores, passwords, API keys or real financial data.

## Contribution standards

### Financial correctness
- Represent money using integer minor units; do not use `Float` or `Double` for monetary values.
- Use the established `Money`, currency precision and decimal conversion rules.
- Preserve transfer, reversal, ledger and reconciliation invariants.
- Do not silently rewrite historical transactions or applied exchange rates.
- Add deterministic tests for financial calculations and edge cases.

### Profile isolation
- Every profile is an independent workspace.
- Do not introduce cross-profile financial references or data leakage.
- Scope queries and mutations to the owning profile.
- Include multi-profile tests when changing repositories, ViewModels or persistence.

### Privacy and offline-first behaviour
- Do not add advertisements, analytics, telemetry or tracking SDKs.
- Do not add mandatory registration, cloud sync or bank connections.
- Do not add network permissions or network requests without prior discussion and a narrowly justified user-facing need.
- Keep financial data local. Network access must never transmit financial records.

### Database and migrations
- Preserve existing user data.
- Every Room schema change requires a migration and migration tests.
- Do not edit or delete historical migrations to simplify a new change.
- Keep schema exports and migration verification in sync.

### Dependencies
- Prefer AndroidX, Kotlin and established open-source libraries already used by the project.
- Explain why a new dependency is necessary.
- Avoid dependencies that introduce tracking, unnecessary permissions, large transitive graphs or proprietary services.

### Pull requests
- Keep each pull request focused.
- Explain the problem, solution, user-visible effect and any trade-offs.
- Include screenshots for meaningful UI changes.
- Include tests for behaviour changes.
- Update user-facing documentation only when behaviour or setup changes.
- State which verification commands were run and whether any were not run.

## Reporting issues

Use the repository's bug report and feature request templates. Include:
- WalletQ version and Android version.
- Reproduction steps.
- Expected and actual behaviour.
- Relevant redacted logs or screenshots.

Never attach passwords, keystores, backup passwords, personal identifiers or real financial records.

## License

By submitting a contribution, you agree that it will be distributed under the repository's [Apache License 2.0](LICENSE).
