# Message Text Selection — E2E Probe & Journey Scripts

Implements plan §10 (`docs/features/message-text-selection-plan.md`) using serial-pinned `adb` and `uiautomator dump` (respects `ANDROID_ADB_SERVER_PORT`).

## Prerequisites (run by the independent verifier)
1. Build the debug APK: `./tools/gradle-local.sh :app:assembleGplayDebug`
2. Boot/attach the dedicated sandbox emulator, install the matching ABI APK (`adb -s <serial> install -r --no-incremental`), and open the dedicated synthetic test room (preserving existing sessions).

## Scripts
- `probe.sh`: Critical capability probe **P1–P6** on M1:
  ```sh
  tools/e2e/message-text-selection/probe.sh --device <serial> [--evidence-dir <dir>] [--seed-m1]
  ```
- `journey.sh`: Full **E2E-1..E2E-9** journey (including mixed RTL/LTR, Back with active selection toolbar, and TalkBack / paired accessibility isolation). Automatically seeds missing M1–M6 fixtures via Matrix client-server API when `--homeserver <url> --token <token> --room-id <id>` (or `MATRIX_HOMESERVER`, `MATRIX_ACCESS_TOKEN`, `MATRIX_ROOM_ID`) are supplied, or fails loudly at startup listing missing fixtures/inputs:
  ```sh
  tools/e2e/message-text-selection/journey.sh --device <serial> [--evidence-dir <dir>] [--seed] [--homeserver <url> --token <token> --room-id <id>]
  ```
  - **TalkBack verifier checkpoint (`E2E-9`):** When `com.google.android.marvin.talkback` is installed, `journey.sh` enables TalkBack before opening the action sheet, captures `e2e9-tb-overlay.{xml,png}` and four focus-step captures (`e2e9-tb-stop{1..4}.{xml,png}` + `e2e9-tb-stop{1..4}-a11y.txt`), and restores original `enabled_accessibility_services` / `accessibility_enabled` via an `EXIT`/`ERR` trap. If TalkBack is unavailable on the emulator image, it logs `TALKBACK_STATUS: UNAVAILABLE` and verifies paired room-before (`e2e9-room-before.xml`), overlay-open (`e2e9-a11y-isolation.{xml,png}`), and room-after (`e2e9-room-after.xml`) AX dumps.
