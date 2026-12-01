# Development 31 voice recognition

The acceptance target is at most 5% word error rate in every language or accent group supported by the claim. Word error rate counts substitutions, deletions and insertions against reference words. Exact amount, currency, direction and payment method are scored separately. Voice-generated transactions require review.

## Candidate

- The voice note review screen offers Automatic, Arabic and English. Automatic is used for notes that mix languages. The choice is independent of the interface language and survives interrupted transcription. Older notes resume in Automatic mode.
- The explicit English path uses the bundled Whisper model with English selected. Arabic uses the bundled Arabic recognizer and a Whisper Arabic fallback. The prototype's dedicated multilingual-only option produced more mixed-speech errors and was removed after comparison.
- The recognizer pads sub-second input in memory and skips constant-signal windows. Original recordings remain intact. Blank output creates no financial draft. Arabic number words and currency forms now preserve vocalized, dual and inflected forms through financial parsing.
- Speech remains on the phone with the existing bundled weights and no account, service call or model download.

## Diagnostic corpus

| Group | Clips | Source |
| --- | ---: | --- |
| English | 7 | Six LibriSpeech test-clean speakers and the vendored Whisper JFK control |
| Read Arabic | 3 | Pinned FLEURS ar_eg test set |
| Egyptian Arabic and English | 6 | Pinned Perle Egyptian Arabic–English benchmark |
| Synthetic finance | 9 | Controlled English, Arabic, and spliced bilingual eSpeak NG audio with known amounts, currencies, direction and payment method |

The benchmark verifies published input digests and hashes the exact 16 kHz mono PCM used by Android. It runs the bundled recognizer on prerecorded clips with Wi-Fi and mobile data disabled. Public fixtures are diagnostic, and overlap with upstream training is unknown. Long notes and noisy phones require separate physical tests.

Sources and attributions are stored in the fixture manifests and staging script. FLEURS (Conneau et al., Google) and LibriSpeech (Panayotov et al., OpenSLR) are CC BY 4.0. The Perle benchmark publisher (Abdoli et al.) declares MIT. Synthetic audio contains no user data.

## Production accuracy gate

Use human-recorded, consented financial and general voice notes held out from model selection. Measure the target separately on Egyptian, Modern Standard Arabic, Gulf, Levantine, Iraqi and Maghrebi speech, on English accents, and on within-sentence switching. Include unseen speakers, quiet speech, normal room noise and the Samsung recording/playback path. Use the same normalization and keep raw failures. Measure exact payment fields and review safety as separate gates. More capable offline models require permitted weights and an APK size, memory, runtime and battery comparison before any change to the distributed model.

## Development 30 baseline

[Offline Android baseline](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46625773762) processed all 25 fixtures. On the human clips, English had 4 edits in 188 words (2.1% WER), read Arabic had 13 edits in 69 words (18.8% WER), and Egyptian Arabic and English had 59 edits in 98 words (60.2% WER). The clean English sample met the observed threshold. Broader English coverage and both Arabic acceptance gates remain open.

On the nine synthetic notes, the baseline recovered all four expected payment fields from audio in 1/9 cases. Its parser recovered all four in 7/9 cases when given the exact reference text.

## Paired development 31 experiment

[The paired offline run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46626644855) ran the Automatic and preselected paths on the same 25 PCM files. Clip IDs, PCM SHA-256 values, transcripts used as references, and expected financial fields matched the baseline exactly. The native settings test also selected Arabic while the interface was English and verified that a silent recording preserved its encrypted bytes and created no financial evidence, drafts or entries.

| Human recordings | Dev.30 Automatic | Dev.31 Automatic | Dev.31 preselected |
| --- | ---: | ---: | ---: |
| English | 4/188 (2.1% WER) | 4/188 (2.1%) | 4/188 (2.1%, English) |
| Read Arabic | 13/69 (18.8%) | 14/69 (20.3%) | 13/69 (18.8%, Arabic) |
| Egyptian Arabic and English | 59/98 (60.2%) | 59/98 (60.2%) | 83/98 (84.7%, rejected mixed option) |

Explicit Arabic and English matched their baseline word edits. In this run their highest sample latency was lower than the corresponding Automatic path, which runs language detection first. Physical latency and battery remain separate acceptance. The dedicated mixed option increased errors by 24 words on the six mixed clips. The owner candidate keeps Automatic for mixed speech and retains the experiment's result here.

The revised parser recovered the four payment fields from reference text in 9/9 synthetic cases, up from 7/9. Audio-to-fields remained 1/9 across the candidate paths. The 95% criterion remains open for Arabic and mixed speech, and the current synthetic payment result requires mandatory review to remain in place.

The [first feature regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46626257170) passed 392 JVM tests, lint and 130 emulator feature checks. Its separate upgrade test stopped at the old v24 first-run screen, before installing dev.31. The [isolated rerun](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46632998249) woke the disposable emulator, seeded the published v24 test wallet through its UI, and passed the in-place upgrade and wallet readback with the CI fixture signer.

## Retained owner test build

The [final retained regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46642211277) passed 319 core and 73 app JVM tests, Android lint with zero errors, package checks and 132 Android emulator checks. These included the language picker with the rejected mode absent, a two-minute microphone run, encrypted portable recovery, and the in-place upgrade and wallet readback. The preceding retained run compiled successfully and stopped before running native tests because the emulator script had lost execute permission. The final run restores that permission. Production app sources stayed identical to the [verified package build](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46635775110).

| Owner test artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| Signed ARM64 APK | 138,283,116 | `2d69ea280864f2bee56e3d9584f27eb138820ed52c74f6887afa03cc2450f42d` |
| Private Drive ZIP | 104,128,567 | `e47250553e63cecf5f20f816b9450c75dcd1a8e3a3c775ad8e127b5558d58c76` |

The APK keeps package `com.saldovault.app`, version code 31 and the existing owner certificate. Install it as an update so the wallet stays in place. Voice acceptance on the actual Samsung and the broader 95% accuracy criterion remain open.
