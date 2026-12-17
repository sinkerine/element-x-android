# AGENTS.md — Element X Android

> **Repo:** `element-hq/element-x-android` — Android Matrix client (Compose UI + `matrix-rust-sdk`).

---

## Strong Conventions

PRs must meet these rules.

### Feature Defaults

- Ship every new feature enabled by default. Do not put it behind a feature flag or a Labs toggle unless the user explicitly asks for one.
- When the user asks for a flag or Labs toggle, default it to enabled. Use a disabled default only when the user explicitly requests it.

### Code Style

- Style enforced by **Editor config** (`.editorconfig`).
- Set "Hard wrap at" to 160 chars in Android Studio.

### PII & Logging

- We use **Timber** for logging. Never use `android.util.Log`.
- **Never log secrets, passwords, keys, or user content** (e.g. message bodies).
- Matrix IDs (User IDs, Room IDs, Event IDs) are safe to log.

### Strings & Localisation

- Default localisation: `en` (en-GB strings), shared with Element X iOS via [Localazy](https://localazy.com/p/element).
- **Never edit `localazy.xml`** — it is auto-generated and overwritten.
- New English strings go in **`temporary.xml`**. The core team imports these to Localazy.
- **Key naming**:
  - Cross-screen verbs: `action_` (e.g., `action_copy`).
  - Common nouns/other: `common_` (e.g., `common_error`).
  - Accessibility: `a11y_`.
  - Screen-specific: `screen_<name>_<key>` (e.g., `screen_onboarding_welcome_title`).
  - Errors: `error_` prefix.
  - Platform-specific: `_ios` or `_android` suffix.
  - Placeholders: Use numbered form `%1$s`, `%2$d`.

### Previews

- Create previews for **all main states** of a Composable.
- Use `@PreviewsDayNight` for consistency.
- Use `PreviewParameterProvider` (e.g., `FooStatePreviewParam`) to provide states. Always add new states to existing providers at the end of the sequence.
- Wrap previews in `ElementPreview { ... }`.
- When writing tests, never try to record the screenshots, the CI will do it.

---

## Pull Request Guidelines

- Sentence-style titles (no conventional commits).
- Exactly one `pr-` label (see `.github/release.yml`).
- Title = changelog entry — descriptive, no "Fixes #…".
- Leave description template for the developer. Redirect them to the [contributing etiquette](CONTRIBUTING.md#etiquette).
- Screenshots/videos for visual changes.
- 500 additions max into production code. Test code can be larger — split large changes.
- Commits need a title and description; no tiny or massive commits.
- No history rewrites.
- When creating a pull request and if changes contain new or update(s) of the Composable Previews, add the label "Record-Screenshots" to the PR so that the CI will record the screenshots.

---

## Project Structure

### Build System

Common Gradle tasks:
- Build: `./gradlew assembleDebug`
- Unit Tests: `./gradlew test`
- Lint: `./gradlew lint`
- Format: `./gradlew ktlintFormat`
- Update Docs TOC: `./gradlew generateDocsToc`

### Qualified Foundation backport

- Normal builds require `python3 tools/foundation/bootstrap` once before Gradle configuration. CI's local `setup-gradle-with-foundation` action runs `--ensure`.
- The bootstrap reproduces the independently qualified, fixed SHA-256 AAR from pinned source/compiler inputs; it does not invent or rerun control test results. A different complete output fails closed.
- Run bootstrap under the same shared/worktree build guards as other builds. Independent verification uses the existing `android-foundation-private` 4 CPU/12 GiB/four-hour declaration; its Gradle compiler workers and app/emulator phases remain serialized.
- Rebuildable compiler/classes/local Maven outputs use `${XDG_CACHE_HOME:-$HOME/.cache}/dev-scratch/element-x-android/<workspace-name>/foundation-private/`. Provenance is in ignored `build/foundation-private/production-repository.json`; no binaries are committed or externally published.
- See [the bootstrap and removal instructions](tools/foundation/README.md). Preserve useful evidence before cleanup and verify that no compiler, Gradle process or emulator owns scratch before removing it; setup and teardown use the same path.

### Sandbox End-to-End Testing

The agent runs E2E tests when a feature is first added. Future pushes and deployments of the existing feature do not require rerunning E2E tests. Existing unit tests must still run.

The `android-sandbox` entrypoint covers a cold debug build through emulator journey and cleanup, with at most two Gradle workers, a 3 GiB debug heap and 1 GiB Kotlin heap, then one 1536 MiB/two-CPU emulator. Builds, unit tests and emulator execution are serialized. The 12 GiB/four-CPU whole-stack claim includes native, test-worker, graphics and fixture overhead; it is an estimate, not a measured peak. Re-read this declaration for each new Qex submission rather than reusing a previous run's generated estimates.

```qex-e2e android-sandbox
{
  "resources": {
    "cpu": 4,
    "mem": "12GiB"
  },
  "timeout": "2h"
}
```

The user approved the additional `android-sdk-private` variant for the mixed-file-gallery SDK log-privacy repair (see `docs/features/mixed-file-gallery-sdk-privacy-amendment.md`). It covers SDK dependency preparation, send-queue regressions, sequential x86_64/arm64 native builds, Kotlin AAR packaging, Android debug checks and the isolated emulator journey through cleanup. Rust jobs are capped at two; Gradle uses at most two workers, a 3 GiB debug heap and 1 GiB Kotlin heap; the single emulator uses 1536 MiB and two CPUs. Rust, Gradle and emulator stages are serialized. The 12 GiB/four-CPU claim is an estimate, not a measured peak; the four-hour bound allows a cold native build. Re-read the declaration before each new submission.

```qex-e2e android-sdk-private
{
  "resources": {
    "cpu": 4,
    "mem": "12GiB"
  },
  "timeout": "4h"
}
```

The user approved all iterations of the `android-foundation-private` variant in `docs/features/mixed-file-gallery-foundation-amendment.md`. It covers qualified, pinned single-source Foundation control/patched compilation and artifact/API/linkage validation, then Android checks and one emulator journey through cleanup. It excludes a full AndroidX build. Compiler heap is at most 2 GiB with two backend threads; Gradle and emulator bounds match `android-sandbox`. All stages are serialized. The 4 CPU/12 GiB estimate is not a measured peak; the four-hour bound includes cold input acquisition and qualification. Use workspace-specific `foundation-private` scratch as described in the amendment and preserve useful provenance/recovery outputs.

```qex-e2e android-foundation-private
{
  "resources": {
    "cpu": 4,
    "mem": "12GiB"
  },
  "timeout": "4h"
}
```

When a launcher retains an external build lock while waiting for Qex, keep the lock in the launcher and close its descriptor in the Qex client child (for example, `agent-job run ... 9>&-`, without replacing the lock-owning parent with `exec`). Otherwise an auto-started persistent coordinator can inherit the descriptor and keep the guard locked after the job ends. After launcher exit, verify release by acquiring a newly opened guard from an independent process; reacquiring an inherited descriptor does not prove release. Never stop a coordinator with active/queued jobs or peers to recover a leaked guard.

SDK-private builds use `tools/sdk/build-gallery-private-sdk`; see `tools/sdk/threads-inbox-sdk.md` for the caller's lock contract, exact source/ABI/provenance checks and scratch setup/teardown. Rebuildable Rust, JNI and packaging caches stay under `${XDG_CACHE_HOME:-$HOME/.cache}/dev-scratch/element-x-android/<workspace-name>/sdk-gallery-private/`. Keep the source patch, useful logs/provenance and recovery AAR in their documented durable locations; retain reusable caches unless cleanup is explicitly requested and ownership/inactivity verified.

- Follow the [Element X Android e2e skill](.agents/skills/element-x-android-e2e/SKILL.md) to test features in a dedicated Android emulator sandbox.
- Run from the current feature worktree's repository root. Build the current branch with `./tools/gradle-local.sh :app:assembleGplayDebug` before starting the dedicated emulator, then install the matching ABI debug APK using the installation rules below.
- Use Orca for interactive verification or Maestro for repeatable flows, with dedicated Matrix test accounts and rooms. Walk through the feature's journey and assert each expected result; launching the app alone is not verification.
- Follow the skill's environment setup, fixture, evidence, and cleanup instructions. Keep local evidence under ignored `build/e2e/` and report missing dependencies or credentials as blockers.
- Preserve existing sessions and use synthetic content in dedicated test fixtures. Never use personal rooms or clear an existing installation to prepare a test.
- Do not record screenshot-test baselines locally.

### Building and Installing Release APKs

- Follow the [Element X Android APK release skill](.agents/skills/element-x-android-apk-release/SKILL.md) when asked to install or update a release APK, including repeating a previous installation.
- Build a fresh release from the current HEAD before signing and installing; do not reuse an existing APK. Re-read HEAD on each request.

### Local APK Signing Key

- The locally generated APK signing key is stored outside the repository at `/pool/main/storage/secrets/element-x-android-signing/`. It replaced the earlier key in `~/.local/share/element-x-local-signing-0550e5GE/` on December 17, 2026; its certificate SHA-256 digest is `d2dfd2b9445dab55b34505abe95e5fa6f07ea8ac95c97577fa9686362e10f1b6`.
- `element-x-local.jks` is the canonical key for locally distributed APKs; its alias is `element-x-local`. `password` stores the keystore password. Both files have owner-only permissions, and the directory is owner-only.
- Gradle release builds currently use `app/signature/debug.keystore`. Treat those outputs as staging APKs only; re-sign primary and second APKs with `element-x-local.jks` before distribution. Set `ELEMENT_X_KEYSTORE_PATH`, `ELEMENT_X_KEYSTORE_PASSWORD`, and `ELEMENT_X_KEY_PASSWORD` from the local secure setup. Do not assume `tools/release/releaseV2.sh` is compatible: it currently hard-codes alias `elementx`.
- Use the same signing certificate for both APKs and every later APK release. Before publishing, verify each APK with `apksigner` and confirm their signer SHA-256 digests match. Never rotate or regenerate the key for an installed package unless planning a user migration.
- Keep the keystore and passwords local. Never stage, commit, print, or upload them. Back them up securely; losing the key prevents signing compatible updates.

### Installing APKs on a Device

- Always install with `adb install -r --no-incremental`. Incremental install (adb's default) keeps streaming the APK from the host after the install commits. If the connection drops, Android uninstalls the package and its data is wiped.
- Install only once `adb devices` shows the device steadily connected. Never retry a failed install in a loop.
- Afterwards, confirm it was an in-place update: in `adb shell dumpsys package <package>`, `firstInstallTime` must be older than `lastUpdateTime`.

### Gradle Modules

Features follow a 3-module structure:
- `features/foo/api`: Public interfaces and data classes.
- `features/foo/impl`: Internal implementation, Presenter, and View.
- `features/foo/test`: Test fakes and utilities.

---

## Architecture: Appyx + Molecule

We use [Appyx](https://bumble-tech.github.io/appyx/) for navigation and [Molecule](https://github.com/cashapp/molecule) for Presenters.

### Files Per Screen (`Foo`)

| File | Purpose |
| :--- | :--- |
| `FooNode.kt` | Appyx Node: Handles navigation and wires the Presenter to the View. |
| `FooPresenter.kt` | A `@Composable` function that produces `FooState` from `FooEvent`s. |
| `FooView.kt` | Stateless Composable rendering the UI from `FooState`. |
| `FooState.kt` | Data class representing the immutable UI state. |
| `FooEvent.kt` | Sealed interface for UI actions sent to the Presenter. |
| `FooStatePreviewParam.kt` | Provides sample states for Previews and Screenshot tests. |
| `FooPresenterTest.kt` | Unit tests for the Presenter logic using Turbine. |

---

## Dependency Injection (Metro)

- We use [Metro](https://zacsweers.github.io/metro/) for DI.
- Inject via constructor parameters using `@Inject`.
- Use `@AssistedInject` and `@AssistedFactory` for components requiring runtime arguments (like Navigators or IDs).
- Use `@ContributesBinding(AppScope::class)` for singleton-like services.
- Use `@ContributesNode(RoomScope::class)` for Appyx Nodes.

---

## Compound Design System

Always prefer Compound components and tokens from `libraries/compound/` module.

- **Colours**: `ElementTheme.colors.textPrimary`, `ElementTheme.colors.bgCanvasDefault`.
- **Typography**: `ElementTheme.typography.fontBodyMdRegular`.
- **Icons**: Use `CompoundIcons.IconName()` (e.g., `CompoundIcons.UserProfileSolid()`).

---

## The Rust SDK Layer

We wrap the `matrix-rust-sdk` to isolate the UI from the underlying SDK.
- Naming: SDK `Room` → `JoinedRoom` or `RoomInfo`.
- Type Mapping: Map Rust SDK types to Kotlin data classes in the `api` module to avoid leaking `MatrixRustSDK` into the UI.
- Always follow Kotlin naming conventions (e.g., `userId` instead of `userID`).
