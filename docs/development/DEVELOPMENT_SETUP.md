# Development Setup

**Purpose:** Define the local toolchain, Gradle memory configuration, and build variants required to build WalletQ (`com.walletq`) reliably.  
**Scope:** Local Android/Kotlin development on Windows, macOS, and Linux.

---

## 1. Toolchain Requirements

| Component | Version / Requirement |
|---|---|
| **JDK** | Java 17 (Temurin / Eclipse Adoptium recommended) |
| **Android SDK** | Compile SDK `36`, Target SDK `36`, Min SDK `26`, Build Tools `36.0.0` |
| **Gradle** | Wrapper `8.13` (`./gradlew` / `.\gradlew.bat`) |
| **Kotlin / AGP** | Kotlin `2.0.21`, AGP `8.8.2`, KSP `2.0.21-1.0.28` |

---

## 2. Low-Memory Gradle Configuration

`gradle.properties` configures conservative single-worker settings for 8 GB RAM hosts:
- `org.gradle.parallel=false`
- `org.gradle.workers.max=1`
- `kotlin.compiler.execution.strategy=in-process`
- `org.gradle.jvmargs=-Xms128m -Xmx1536m -XX:+UseSerialGC -Dfile.encoding=UTF-8`

Always run Gradle tasks **sequentially** with `--no-daemon --max-workers=1`. On memory-constrained Windows hosts, pass `-Dorg.gradle.jvmargs=-Xms128m -Xmx768m -XX:+UseSerialGC -Dfile.encoding=UTF-8` for unit tests/lint/debug builds, and `-Xmx896m` for R8 release builds (`assembleRelease`, `bundleRelease`).

---

## 3. Build Variants & Demo Data

| Build Type | Application ID | Debuggable | R8 / Shrinking | Demo Data Tools |
|---|---|---|---|---|
| `debug` | `com.walletq.debug` | `true` | Disabled | Enabled (`DebugDemoDataManager`) |
| `release` | `com.walletq` | `false` | `isMinifyEnabled = true`, `isShrinkResources = true` | Excluded (`NoOpDemoDataManager`) |

Release builds (`assembleRelease`, `bundleRelease`) require valid signing credentials via environment variables or untracked `signing.properties` / `keystore.properties`. See [SIGNING.md](../release/SIGNING.md).

---

## 4. Common Build Commands (Windows PowerShell)

```powershell
.\gradlew.bat assembleDebug --no-daemon --max-workers=1
.\gradlew.bat testDebugUnitTest --no-daemon --max-workers=1
.\gradlew.bat lintDebug --no-daemon --max-workers=1
```

On macOS/Linux, use `./gradlew` instead of `.\gradlew.bat`.

---

## Related Documentation
- [TESTING.md](TESTING.md)
- [RELEASE_PROCESS.md](../release/RELEASE_PROCESS.md)
- [CONTRIBUTING.md](../../CONTRIBUTING.md)
