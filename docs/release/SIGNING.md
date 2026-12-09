# WalletQ Signing Architecture & Key Management

WalletQ uses a **developer-controlled permanent RSA 4096-bit release signing identity** (`CN=SuBZeRo, O=WalletQ, C=IN`, valid until `2054-04-18`) for production releases (`com.walletq`).

**Public Certificate Fingerprints:**
- **SHA-256:** `a380724be60d9d2cfb2ae92ad316df460c070775dc016bb837afe30296c76fb4`
- **SHA-1:** `db18d7412b0932a946b2b55d29b571a30cc987ef`

---

## 1. Signing Architecture Options & Channel Consequences

| Architecture | Google Play Updates | Direct APK / GitHub / Obtainium | IzzyOnDroid | F-Droid |
| :--- | :--- | :--- | :--- | :--- |
| **A. Play App Signing + Separate Upload Key** | Seamless (Play holds app-signing key; upload key can be reset) | **Incompatible** with Play installs (different signing cert if GitHub APK uses developer key) | Tracks GitHub APK (incompatible with Play install) | F-Droid signs with its own key (unless reproducible builds match Play's cert, which is impossible if Play generates the key) |
| **B. Developer App-Signing Key Imported to Play App Signing (Recommended)** | Seamless (upload same key or export encrypted key to Play App Signing, optionally with separate upload key) | **Cross-compatible** updates between Play, GitHub Releases, and Obtainium (same cert) | **Cross-compatible** (mirrors GitHub Release APK directly) | Separate F-Droid key unless F-Droid Reproducible Builds verify the developer's signed APK |
| **C. Separate Distribution Signing Identities** | Works per-channel | **Cannot** update across channels without uninstalling (data loss unless backed up) | Separate from Play | Standard F-Droid signing |

### Recommendation
Use **Option B (Developer-Controlled App-Signing Key)** for **GitHub Releases, Obtainium, IzzyOnDroid, and Google Play App Signing** (importing the existing RSA 4096-bit key into Play App Signing via PEPK, optionally rotating to a separate Play upload key later while keeping the app-signing key identical). For **F-Droid**, either accept F-Droid's repository signing key (separate install lineage) or configure F-Droid Reproducible Builds once `GitHubUpdateChecker` / build-reproducibility requirements are finalized.

---

## 2. Security Rules & Secret Handling

- **Never** hardcode passwords in `build.gradle.kts`, scripts, or documentation.
- **Never** commit `.jks`, `.keystore`, `.p12`, `.pk8`, `.pem`, `signing.properties`, or `keystore.properties` (enforced by `.gitignore`).
- **Never** print passwords or key material in CI or terminal logs.
- **Never** run signing or publishing jobs on pull requests.
- Release builds (`assembleRelease`, `bundleRelease`) in `app/build.gradle.kts` fail explicitly if valid credentials are absent—debug signing is never used as a fallback.

### Credential Sources (Precedence Order)
1. Environment variables: `WALLETQ_KEYSTORE_PATH`, `WALLETQ_KEYSTORE_PASSWORD`, `WALLETQ_KEY_ALIAS`, `WALLETQ_KEY_PASSWORD`.
2. Untracked local `signing.properties` or `keystore.properties` outside version control.

---

## 3. Keystore Backup & Recovery

1. Maintain **at least two encrypted offline backups** of the `.jks` keystore and its passphrases (e.g., encrypted USB drive + offline password manager).
2. Losing the release keystore permanently blocks updates for `com.walletq` on direct-APK channels (GitHub, Obtainium, IzzyOnDroid) and prevents Play updates unless Play App Signing was configured with a separate resettable upload key.
3. Retain `app/build/outputs/mapping/release/mapping.txt` per released `versionCode` for crash-trace retracing.

---

## 4. Public Fingerprint & Signature Verification Commands

```powershell
# Inspect public certificate from keystore (does not expose private key)
keytool -list -v -keystore "<path-to-keystore>" -alias walletq-release

# Verify signed release APK (v2/v3 schemes + cert digest)
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --verbose --print-certs app\build\outputs\apk\release\app-release.apk

# Verify signed release AAB
jarsigner -verify -verbose -certs app\build\outputs\bundle\release\app-release.aab
```
