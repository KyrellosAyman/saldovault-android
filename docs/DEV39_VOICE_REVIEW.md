# SaldoVault Dev.39 voice review

11 December 2026, Cairo. Development candidate based on the Dev.38 tag. The 95% word accuracy goal remains open.

## User-visible changes

- The voice diary shows a short preview, a draft count and a direct path to review. Opening a recording scopes review to its drafts and Back returns to the diary. Home opens the full review queue. Full text is available on request until review is complete. A separate section offers playback of retained recordings.
- Review shows one draft at a time in numeric order with its own excerpt. If several amounts share an ambiguous clause, review shows the matching amount span and a warning. An explicit transfer with a matched receipt keeps both sides. Financial entries still require a decision.
- Confirming, linking, confirming a transfer or ignoring the final draft clears the reviewed transcript and chunk text. The cleanup checks pending siblings in the same database transaction. Failed or provisional decisions cannot clear a recording. Audio follows its own retention setting. Encrypted evidence for posted transactions and edit history remain available for accounting and recovery.
- After successful transcription, a second check handles older notes with posted or linked evidence. A pre-upgrade note with no recorded decision cannot reliably be distinguished from a note that never generated a draft. Such notes are retained. Interrupted, partial and failed notes are retained.
- Voice capture defaults to automatic language selection and offers Arabic and English overrides. Pause handling retains the backup timeline. Recognition avoids replaying the last second after a pause and skips only residual audio of at most half a second following a pause when every sample is below the quiet threshold.
- Shared changes cover light and dark palettes, menu rows, selectors, navigation, cards and typography. Home puts pending reviews above the voice and manual entry actions. The review screen uses the available height for the current draft.

## Measured offline recognition

This Linux CPU comparison used the optional Sawt model with a known language hint, the application JNI bridge and the Kotlin windowing, joining and cleanup code. It excludes automatic language routing, the smaller bundled engines, microphone capture, physical phone performance and financial-field accuracy. No user recordings or wallet contents were used. The first 16 clips informed development. Twelve additional clips were scored after the changes were fixed. These small samples cannot certify general performance.

| Speech | Clips | Reference words | Dev.38 errors | Dev.39 errors | Dev.38 accuracy | Dev.39 accuracy |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| English | 7 | 188 | 3 | 0 | 98.40% | 100.00% |
| Read Arabic | 3 | 69 | 9 | 7 | 86.96% | 89.86% |
| Egyptian Arabic and English | 6 | 98 | 15 | 12 | 84.69% | 87.76% |
| Additional Egyptian Arabic and English | 12 | 178 | 31 | 29 | 82.58% | 83.71% |

All 28 recordings produced text on both passes. Across all 18 mixed recordings the error count fell from 46 to 41 in 276 reference words. The new score is 85.14%. Accuracy is one minus the edit count divided by reference words, using the existing normalization in scripts/score_speech_comparison.py. The [per-clip hashes and counts](evidence/dev39/sawt-replay.json) exclude audio and text.

The English sample uses the six LibriSpeech test-clean speakers and JFK input chosen by scripts/stage_voice_accuracy.py. Arabic uses the three pinned FLEURS ar_eg files. Mixed clips use the six existing Perle-ai ASR_Code_Switch examples and zero-based metadata rows 288–299 from revision 1cc5950241e02500c43e39e8f37cce93c2dca5fb. Model source and converted GGUF both passed the SHA-256 pins in SawtPack. The CPU runtime used transcribe.cpp af4ea6d44ebf23ab6b70b6d698b8bb50d2ec3982 with scripts/sawt/native.patch, four threads, context 256 and no timestamps. Audio was mono 16 kHz signed PCM16. No per-recording vocabulary substitutions were used.

## Android verification

The [Android run for 6fc9426](https://github.com/KyrellosAyman/saldovault-android/actions/runs/48777017251) passed 348 core and 73 app unit tests. Lint found zero errors, 57 warnings and two hints. Both architectures passed unsigned package checks. All 150 emulator feature tests passed, including Arabic one-recording navigation, pending sibling protection, last-decision cleanup, and the seven saved-speech cases. The first run failed to open the previous Dev.24 setup screen on the disposable emulator, before installing Dev.39. The rerun on the same revision passed all 572 automated checks. It created a synthetic account and expense in Dev.24, upgraded the installation, verified the key and ledger readback, and started the minified build. This used an emulator-only signing identity on Android 15 x86_64.

The [ARM64 test build](https://github.com/KyrellosAyman/saldovault-android/actions/runs/48777119311) used the same application revision. Seven saved-audio tests passed on each of two physical phones in Firebase Test Lab, Galaxy S25 Ultra (API 36) and Galaxy Z Fold8 (API 37). These checks used public recordings in a fresh debug app with the bundled speech engines. They verified processing, completed progress and transcript availability. They did not exercise the microphone, full-model installation or upgrade on a personal wallet.

### Bundled engine word errors

The emulator recorded edit counts. The physical test summary only established test completion. Sample sizes are small and these are general speech clips. One English and one Arabic clip used explicit language selection. The other clips used automatic selection.

| Speech | Clips | Reference words | Word edits | Word accuracy |
| --- | ---: | ---: | ---: | ---: |
| English | 1 | 22 | 0 | 100.00% |
| Read Arabic | 3 | 69 | 17 | 75.36% |
| Egyptian Arabic and English | 3 | 53 | 35 | 33.96% |

For the same three mixed clips, the optional Sawt run with the Arabic hint made five edits in 53 words (90.57%) on the host. Its 18-clip score was 85.14%. Bundled results should not be inferred from the host figures. Neither engine has demonstrated 95% on mixed speech.

### Transaction splitting

A separate local check used 15 synthetic written notes with 34 payments, including currency changes, spoken Egyptian prices, mixed-language phrases and repeated transitions. All 34 ordered amount and currency pairs matched. No excerpt duplicated a whole multi-payment note in this check. The input was text, so these results do not measure end-to-end accuracy.

## Private test package

The ARM64 Dev.39 test APK uses the pinned V2 certificate. It passed Android v3 signature, manifest and 16 KB alignment checks. The delivered file matched the signed SHA-256 checksum, and all 666 app payload files matched the unsigned build. No public release was made. The 95% recognition target remains open.

## GitHub archive

The exact signed owner-test file is stored as a [GitHub draft release asset](https://github.com/KyrellosAyman/saldovault-android/releases/tag/untagged-4269270872314ae34615). GitHub reported the matching SHA-256 digest `eeada69524ef1cf1da80a3aa470a293fc6860695a7341e1dd2369457f3652332` (141879552 bytes). The `archive/dev39-tested-source` branch pins the tested application commit `6fc9426474281b9f5c1b47aa367331e685647a77`. The latest source and documentation remain on `release/dev39-voice`. No signing secrets or user recordings were uploaded.
