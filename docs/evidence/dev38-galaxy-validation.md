# Dev.38 Galaxy S25 Ultra acceptance
Date: 2026-12-09

## Rejected candidate
Exact app source: c82848e62b9e1e7100fe6f6a676b7073695a358c
Emulator/CI run: 48334748824 (554 tests passed)
ARM64 QA build: 48383062105
Physical device: Galaxy S25 Ultra, Android API 36, ARM64
Test matrix: matrix-2h30vruuddy09
Result: 0 passed / 3 failed (Arabic, English, mixed saved speech).
The logs demonstrate Vulkan0 was selected on both decode attempts; the first returned unavailable, the retry exceeded the compact timeout, and the saved note became interrupted. Audio remained retained. Candidate was never published.

## Replacement candidate
Exact app source: 8108614ce43423c4c4eed3bd2de66840d281ef7c
Change: set the pinned Whisper runtime's Vulkan visible-device list to empty before native library load, using the CPU compatibility backend rather than retrying the failing Vulkan path. Model and signing identity unchanged.
Full CI: https://github.com/KyrellosAyman/saldovault-android/actions/runs/48387666896
ARM64 QA: https://github.com/KyrellosAyman/saldovault-android/actions/runs/48387703618
Status: pending. Do not publish until the replacement candidate passes the physical Arabic, English, and mixed-language saved-audio tests and full CI. QA fixtures are public synthetic-wallet inputs, never owner recordings or balances.
