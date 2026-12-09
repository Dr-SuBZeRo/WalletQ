# WalletQ Documentation

Central index for WalletQ (`com.walletq`) technical specifications, development guides, security policies, and release engineering documentation.

- **Current Version:** `1.0.3` (`versionCode = 4`)
- **Public Release Status:** Engineering & distribution readiness complete; next public release postponed until **9 March 2027** (see [ROADMAP.md](project/ROADMAP.md)).

## Documentation Index

| Area | Document | Purpose |
|---|---|---|
| **Architecture** | [ARCHITECTURE.md](architecture/ARCHITECTURE.md) | Clean Architecture layers, MVVM/UDF, design system, navigation, and debug/release split |
| | [DATABASE_SCHEMA.md](architecture/DATABASE_SCHEMA.md) | Room v7 SQLite schema (`walletq.db`), foreign keys, indices, and `MIGRATION_1_2`–`MIGRATION_6_7` |
| **Finance** | [FINANCIAL_RULES.md](finance/FINANCIAL_RULES.md) | Integer minor-unit arithmetic, `LedgerEngine`, transfers, reversals, FX conversion, and reconciliation |
| **Security & Privacy** | [PRIVACY.md](security-privacy/PRIVACY.md) | Offline-first guarantees, scoped `INTERNET` usage, and data ownership policy |
| | [BACKUP_AND_RESTORE.md](security-privacy/BACKUP_AND_RESTORE.md) | AES-256-GCM encryption, `WQPKG` framing, WAL snapshots, restore journal, and Merge/Override/Rename |
| | [SECURITY.md](../SECURITY.md) | Vulnerability reporting policy and in-scope security boundaries |
| **Development** | [DEVELOPMENT_SETUP.md](development/DEVELOPMENT_SETUP.md) | Toolchain requirements, low-memory Gradle setup, and build variants |
| | [TESTING.md](development/TESTING.md) | Automated unit/migration/lint verification and manual physical-device testing |
| | [IMPLEMENTATION_CHECKLIST.md](development/IMPLEMENTATION_CHECKLIST.md) | Phase-by-phase engineering checklist |
| **Release** | [RELEASE_PROCESS.md](release/RELEASE_PROCESS.md) | Versioning, sequential verification commands, artifact checks, and CI overview |
| | [SIGNING.md](release/SIGNING.md) | Signing architecture, keystore backup/recovery, and certificate fingerprints |
| | [DISTRIBUTION.md](release/DISTRIBUTION.md) | Google Play, F-Droid, GitHub Releases, Obtainium, and IzzyOnDroid readiness |
| **Project** | [ROADMAP.md](project/ROADMAP.md) | Completed milestones, release postponement (9 March 2027), and pending work |
| | [DECISIONS.md](project/DECISIONS.md) | Key architectural, financial, and distribution decisions |
| **Archive** | [archive/deprecated/](archive/deprecated/) | Historical point-in-time audits retained for reference |
