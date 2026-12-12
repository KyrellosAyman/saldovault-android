# Dev.45 grouped gold and bilingual speech

Home, Accounts and Holdings group active gold by exact normalized grams and effective karat. Each expandable row shows the piece count, weight and sum of existing piece values in the main currency. Missing FX is marked partial. Unknown weights stay accessible. Sold pieces retain their history in Holdings. Sales, reversals and deletions still address an individual original ID. No database, key or backup format changes.

The default Egyptian Arabic + English mode uses the bilingual Arabic token of Ibrahim Amin's code-switched Whisper Small on supported memory budgets without Sawt. Explicit English keeps the base route. Installed Sawt remains available on devices with sufficient memory. Low memory and failed decode recovery keep the compact model. One failed window no longer forces every subsequent window into recovery. While capturing, the heavy decoder has a 25-second watchdog. Live recording on one or two cores and a backlog of at least 16 seconds can each trigger the compact path. Saved audio retains the 60-second bilingual timeout. Verified downloads occur at build time. No audio is uploaded. Review transcripts before accepting drafts.

## Reproduction

Build with Python 3.11 or newer, NumPy 2.3.5, curl, and the usual Android toolchain. scripts/egyptian_model.py checks the source weights and base tokenizer, converts tensors and produces Q5_1. Gradle and scripts/check_apk.py independently verify the output digest. Source and license notices are included in the APK.

The vocabulary scorer uses word counts from rows 30 through 299 of Perle AI ASR_Code_Switch Egyptian Arabic–English metadata at revision 1cc5950241e02500c43e39e8f37cce93c2dca5fb. Run python3 scripts/train_egyptian_vocab.py metadata.jsonl to regenerate. The first 30 recordings were reserved for comparisons. No acoustic fine-tuning or claim about inclusion in third-party training. Scoring chooses whole hypotheses. The original recording is subject to the user's existing retention choice.

## Verification scope

452 JVM tests passed. Android instrumentation, package verification and phone microphone accuracy are tracked separately. This is an owner-test prerelease.

### Public speech comparison

The first 30 Egyptian Arabic–English recordings from Perle AI supplied 485 reference words. Rows 30–299 were used solely to train the vocabulary weights. No owner recordings, screenshots or financial data were included in this benchmark. The third-party model's original training split was not independently verified.

| Desktop CPU decode | Word edits | Word error rate | Both scripts present |
| --- | ---: | ---: | ---: |
| Base Q5_1, whole clips | 421 | 86.80% | 2/30 |
| Generic Small Q5_1, whole clips | 372 | 76.70% | 4/30 |
| Egyptian Small Q5_1, whole clips | 175 | 36.08% | 29/30 |
| Base Q5_1, app windows and joining | 431 | 88.87% | 4/30 |
| Egyptian Small Q5_1, app windows and joining | 179 | 36.91% | 29/30 |

[Per-clip results and SHA-256 fingerprints](evidence/dev45/offline-speech.json) identify the source, weights and 16 kHz mono PCM16. The host comparison used the repository's whisper.cpp, CPU with flash attention, three threads, greedy decoding, no translation, no prior context, auto language for the baseline and Arabic task token for the Egyptian model. The second pass used SpeechWindows with 512-sample frames and RMS threshold 0.006, pause handling, VoiceText cleanup, mixed-mode vocabulary aliases for the candidate and TranscriptJoiner. Normalization and edit distance follow scripts/score_speech_comparison.py. This comparison excludes the separate Moonshine and Sawt paths, device memory routing and phone microphone capture. Both scripts appearing is a presence check only. Errors in names and amounts still require review.

For the three FLEURS Arabic probes the windowed score went from 28 to 19 edits in 69 words. The separate English sample gave zero edits in 22 words with Base and 12 with the Egyptian Arabic task token. Use English mode for English-only recordings. These small samples cannot predict individual accuracy.

### Long-note stress test

The same 30 public clips were also combined into two synthetic two-minute notes in metadata order, rows 0–14 and 15–29. Equal gaps of 31,525 and 32,622 zero samples respectively filled the 14 pauses of each note, with trailing zeros to 1,920,000 samples. The 17 and 16 decoder windows reproduced the source PCM byte for byte after overlap removal. The Base route had 221 and 213 edits in 244 and 241 reference words (89.48% combined WER). The bilingual route had 115 and 130 edits (50.52% combined WER). These desktop stress inputs change speaker and topic between clips. They reuse the short test set and do not establish phone accuracy.

### Release evidence

The [signed ARM64 owner-test prerelease](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.45) is pinned to 72d8de23a1d9eb91193a092f625c643e23f826a1. Its 332,392,981-byte APK has SHA-256 `0446f886154428e45122e9fcb1c2fee1e7522c4156c929a95e520f2b5a3eee8f`. The V2 certificate and unchanged APK payload were verified during signing. Patches from the published Dev.42, Dev.43 and Dev.44 ARM64 packages reconstructed the signed target before upload.

[Android release checks](https://github.com/KyrellosAyman/saldovault-android/actions/runs/48956787555) passed on 12 December 2026 after isolating the sale-editor assertion and fixing the live recording timeout. Core and app test counts were 373 and 79. CI lint reported 0 errors, 71 warnings and 2 hints. Both unsigned package variants passed verification. The API 35 x86_64 emulator passed grouping, single-piece selection, offline speech, manual stop, automatic two-minute stop, backup and recovery, a re-signed Dev.24 fixture upgrade and minified startup. The local release tooling suite passed 33 tests.

On Android, the three mixed-language smoke recordings produced 16 edits in 53 words, three Arabic recordings 19 in 69, and one English recording 0 in 22. All seven finished with networking disabled after the Activity closed. This small set overlaps the host benchmark. No real device, OAuth or owner microphone acceptance is implied. Review all amounts before confirming.
