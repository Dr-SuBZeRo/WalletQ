# WalletQ Architectural & Product Decisions

**Purpose:** Record durable architectural, financial, security, and release decisions in one authoritative log.  
**Scope:** Decisions across Room v7, financial precision, backup/restore, R8 optimization, signing, and release scheduling.

---

## Decision Log

| ID | Decision | Rationale & Consequences |
|---|---|---|
| **ADR-001** | **Integer Minor Units (`Long`) + `BigDecimal` FX Only** | Prohibits `Float` and `Double` for monetary storage/arithmetic. Prevents binary floating-point drift; uses checked `Math.addExact`/`subtractExact`/`negateExact` and `RoundingMode.HALF_EVEN`. |
| **ADR-002** | **Immutable Double-Entry Ledger (`LedgerEngine`)** | Transactions never mutate silently; corrections append linked reversals (`REVERSED` + compensating `POSTED`) and replacements (`originalTransactionId`). |
| **ADR-003** | **Independent Profiles Only (Room v7 `MIGRATION_6_7`)** | Removed legacy `households` and `household_members` tables non-destructively. All accounts, categories, transactions, and budgets are strictly scoped to `profileId` (plus read-only system categories). |
| **ADR-004** | **Scoped `INTERNET` Permission Only** | Declared solely for user-initiated manual GitHub Release update checks (`GitHubUpdateChecker`). Zero background polling, analytics, ads, or telemetry. |
| **ADR-005** | **Chunked `Cipher.update()` + `doFinal()` & Durable Restore Journal** | Avoids `CipherInputStream` so unauthenticated provisional plaintext is never parsed or opened in SQLite before `doFinal()`. Complete restore uses `RestoreJournal` + `WalletQApplication.onCreate()` pre-Hilt recovery for both `walletq.db` and DataStore. |
| **ADR-006** | **Authoritative Target Identity & Deterministic ID Remapping (`Merge` / `Override`)** | Phase 5B.6 (`ProfileImportPlanner`) remaps colliding cross-profile primary keys to fresh UUIDs and resolves categories by ID or name + `transactionType` + parent hierarchy rather than blocking on unrelated-profile ID collisions. |
| **ADR-007** | **R8 Full Mode + Resource Shrinking (`v1.0.3` Phase 5C)** | Enabled `isMinifyEnabled = true` and `isShrinkResources = true` for `release` builds with minimal `app/proguard-rules.pro` (`SourceFile,LineNumberTable`, `RoomDatabase` `<init>()`, serialization attributes), reducing `app-release.apk` from `13.50 MB` (`13,497,921` B) to `2.66 MiB` (`2,790,099` B, ~79.3% reduction). |
| **ADR-008** | **Developer-Controlled App-Signing Identity** | Uses a single permanent RSA 4096-bit release certificate (`a380724be60d9d2cfb2ae92ad316df460c070775dc016bb837afe30296c76fb4`) across GitHub Releases, Obtainium, IzzyOnDroid, and Google Play App Signing for cross-channel update compatibility. |
| **ADR-009** | **Three-Month Public Release Postponement (Until 9 March 2027)** | Public release and store submissions are postponed for three months until **9 March 2027** to prioritize stability, issue resolution, code quality, and documentation. Release configuration, signing credentials, and `v1.0.3` (`versionCode = 4`) remain intact. |

---

## Related Documentation
- [ROADMAP.md](ROADMAP.md)
- [ARCHITECTURE.md](../architecture/ARCHITECTURE.md)
- [SIGNING.md](../release/SIGNING.md)
