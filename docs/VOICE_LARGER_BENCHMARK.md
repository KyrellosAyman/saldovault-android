# Larger offline voice candidates

The owner approved larger SaldoVault APKs to improve voice recognition. The acceptance gate is at least 90% word accuracy in each group and zero incomplete transcripts. The Android app requires local inference with no paid service.

## Paired diagnostic

The original 76 recordings have an unchanged manifest and scoring method. This is now a repeated diagnostic corpus. An additional audit uses recordings excluded from this round's calibration and the original 76. Model publisher training overlap is unknown.

| Engine or method | English | Read Arabic, added | Egyptian Arabic and English, added | Saudi Arabic and English, added |
| --- | ---: | ---: | ---: | ---: |
| Dev.31 Android | 97.9% | 88.4% | 45.7% | 45.9% |
| Cohere Q5 | 100.0% | 96.1% | 78.5% | 78.3% |
| Cohere Q8 | 100.0% | 95.7% | 78.8% | 80.2% |
| Independent model word vote | 100.0% | 96.1% | 77.4% | 78.1% |
| Sawt audio-conditioned word selection | 100.0% | 95.7% | 78.0% | 78.4% |
| Sawt BF16 with four beams | 100.0% | 95.7% | 89.2% | 85.5% |
| Sawt BF16 with eight beams | 100.0% | 95.7% | 88.7% | 85.5% |
| Sawt BF16 minimum expected word error | 100.0% | 95.7% | 87.1% | 85.2% |
| Sawt BF16 posterior word voting | 100.0% | 95.7% | 88.4% | 85.5% |
| Egyptian Whisper Turbo INT8 | 98.9% | 90.8% | 73.4% | 60.5% |
| Jais Q4 with Q6 audio encoder | 91.5% | 87.9% | 49.5% | 57.6% |

Cohere Q8 uses 2,410,655,136 bytes of verified weights. It improves both mixed-language scores over Q5. Sawt BF16 reduces Egyptian mixed errors from 80 to 40 and Saudi mixed errors from 126 to 84 against Cohere Q5. Every listed engine or method has zero incomplete results. [Cohere Q8 test](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46765161845/job/143063815449) · [Sawt beam and audio confidence test](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46766876618)

The diagnostic with access to reference words found a maximum of 96.8% for Egyptian and 90.5% for Saudi mixed speech from aligned token options across the older five engines. This is a ceiling for those aligned choices. The reference-free vote and audio-based selection were below the 90% minimum. [Word vote and diagnostic ceiling](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46765766114)

Four-beam Sawt remains the best measured configuration for both mixed groups. Increasing the search from four to eight added two Egyptian word errors and left Saudi errors at 84. The test used the same verified Sawt checkpoint and frozen corpus. [Eight-beam comparison](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46767974279) · [Whisper Turbo test](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46766043093/job/143066884575) · [Jais CPU test](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46766566521)

## Weight and inference optimization

The paired benchmark ran all 76 public recordings with the pinned Sawt checkpoint and the same supplied language hints across configurations. It checked all six groups and scored zero incomplete transcripts in each configuration. The table reports word accuracy and word edits per reference word count.

| Group | BF16, four beams | 8-bit encoder, four beams | 8-bit encoder, two beams |
| --- | ---: | ---: | ---: |
| English | 100.0% (0/188) | 100.0% (0/188) | 100.0% (0/188) |
| Read Arabic, original | 91.3% (6/69) | 89.9% (7/69) | 89.9% (7/69) |
| Read Arabic, added | 95.7% (9/207) | 95.7% (9/207) | 95.7% (9/207) |
| Egyptian Arabic and English, original | 89.8% (10/98) | 89.8% (10/98) | 88.8% (11/98) |
| Egyptian Arabic and English, added | 89.0% (41/372) | 89.2% (40/372) | 87.9% (45/372) |
| Saudi Arabic and English, added | 85.5% (84/580) | 85.0% (87/580) | 85.5% (84/580) |

Quantizing the weights of 433 encoder linear layers with per-output-channel scales reduced the stored model tensors from `4131541888` to `2478483328` bytes (40.0%). The decoder stayed in BF16. The measured time includes model inference and token decoding, with preprocessing and loading excluded.

| Configuration | Stored tensors | CPU median | CPU p95 | Median per-clip time ratio to BF16 |
| --- | ---: | ---: | ---: | ---: |
| BF16 encoder and decoder, four beams | 4.13 GB | 6.0 s | 84.1 s | 1.000× |
| 8-bit encoder, BF16 decoder, four beams | 2.48 GB | 6.9 s | 85.7 s | 1.133× |
| 8-bit encoder, BF16 decoder, two beams | 2.48 GB | 5.9 s | 75.7 s | 0.978× |

The prototype expands compressed weights back to the compute dtype during inference. These Linux CPU timings and stored tensor sizes leave native Android latency, peak RAM, and packaged APK size open. Four-beam compression saved one word edit in the added Egyptian set and added three in the Saudi set and one in the original read-Arabic set. Two-beam compression added four word edits in the added Egyptian set and one in each original read-Arabic and Egyptian group. The four-beam BF16 baseline remains the accuracy reference. Its added Egyptian score was 89.0% in this paired run and 89.2% in the earlier CPU run. The compressed configuration needs evaluation on fresh audio in a native build before release. A separate scoring replay verified the saved outputs, model revision, weight digests and input manifest. [Paired benchmark](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46778154149) · [Metrics JSON](evidence/voice-larger/encoder-optimization.json)

## Calibration and fresh validation

The public calibration split has 96 recordings and the fresh bilingual split has 56. A deterministic selection excluded repeated recording IDs, normalized transcripts, source hashes and decoded PCM hashes across the splits and the original corpus. The CPU fitting job logged 32 of 96 calibration clips before its 25-minute runner limit. The fresh 56-clip evaluation did not start in that run. The current accuracy results come from the repeated 76-clip diagnostic. [Frozen corpus](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46768259160)

## Native repeat and calibration

2 December 2026. The app's pinned native runtime ran all 56 fresh recordings with the installed-model format, two beams and the Arabic language hint on Linux CPU. Egyptian Arabic–English had 65 word edits in 454 reference words (85.68%) and Saudi Arabic–English had 124 in 684 (81.87%). All 56 transcripts completed. The result reproduced the previous native scores. [Frozen corpus](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46768259160) · [Independent audit data](evidence/voice-larger/native-sawt-fresh.json)

Sixteen recordings from the separate calibration split were selected across clip durations before decoding. All candidates used the same quantized weights and completed the same eight clips per group.

| Configuration | Egyptian Arabic–English | Saudi Arabic–English |
| --- | ---: | ---: |
| Two beams, Arabic hint | 82.03% (23/128) | 84.97% (29/193) |
| Four beams, Arabic hint | 82.03% (23/128) | 83.94% (31/193) |
| Two beams, English hint | 85.94% (18/128) | 83.94% (31/193) |

The wider search and a global hint change each lost accuracy in Saudi mixed speech. Neither qualified for fresh validation.

## Audar offline candidates

2 December 2026. The existing 16-recording calibration sample was replayed using the same word scorer. Each group used the same eight recordings across the three configurations. The reference texts and the 56-recording held-out split were kept separate from candidate selection.

| Configuration | Egyptian Arabic–English | Saudi Arabic–English |
| --- | ---: | ---: |
| Sawt Q8, two beams and Arabic hint | 82.03% (23/128) | 84.97% (29/193) |
| Audar Flash Q8, explicit bilingual system prompt | 35.16% (83/128) | 50.78% (95/193) |
| Audar Turbo Q4, Arabic system prompt | 54.69% (58/128) | 59.07% (79/193) |

All three scored configurations produced 16 transcripts. Audar Turbo Q8 exhausted the host's available memory and could not be scored. The Audar decoder and BF16 projector files were verified against their published SHA-256 values. Sawt remains the best tested candidate on the calibration sample. Its separate 56-recording audit remains at 85.68% Egyptian mixed and 81.87% Saudi mixed, below the 90% release minimum. [Flash weights](https://huggingface.co/audarai/Audar-ASR-V1-Flash/tree/54274d39245beba38f30048128e231d4176bd91d) · [Turbo weights](https://huggingface.co/audarai/Audar-ASR-V1-Turbo/tree/371428bea487c7aec82b27dc21f8d4324002e98e)

## Recording window replay

2 December 2026. The pinned native Sawt Q8 runtime used two beams and the Arabic language hint on the same independent calibration sample of eight Egyptian and eight Saudi mixed-language recordings. The host replay used the Android app's actual `SpeechWindows`, RMS threshold, short-input padding and `TranscriptJoiner`. It decoded 29 windows and assembled 16 transcripts. Microphone capture and automatic language detection were outside the replay scope.

| Input to Sawt | Egyptian Arabic–English | Saudi Arabic–English |
| --- | ---: | ---: |
| Original whole clips | 82.03% (23/128) | 84.97% (29/193) |
| Current Android recording windows, replayed on Linux | 69.53% (39/128) | 81.35% (36/193) |
| Existing eight-second hard limit and overlap, with early pause cuts disabled | 79.69% (26/128) | 80.31% (38/193) |
| Whole recordings up to nine seconds, current windows for longer notes | 79.69% (26/128) | 81.35% (36/193) |
| One split at the longest eligible acoustic pause, without overlap | 81.25% (24/128) | 84.46% (30/193) |
| Whole clips with pitch-preserving 0.90× playback | 82.81% (22/128) | 86.53% (26/193) |

Every variant produced 16 complete transcripts. The pause experiment used a minimum pause of 280 ms at −36 dB and a minimum of 1.4 seconds on either side. The nine-second experiment reuses the matching whole-clip hypotheses for eligible recordings. The loss from recording windows is a separate optimization target. All variants remained below the 90% per-group requirement and the app's shipped decoder and audio window behavior were retained. The independent whole-clip audit remains 85.68% Egyptian and 81.87% Saudi across 56 recordings.

## APK acceptance

The package checker accepts an explicit larger speech APK allowance for a consumer candidate and records when it applies. Publisher weights remain subject to provenance and digest verification. ABI, package identity, test and debug flags, native and ZIP alignment, and the pinned owner signer continue to apply through the same checker. Three synthetic tests cover the old exact byte boundary, the larger allowance and refusal of a wrong signer.

An updated APK requires a qualifying pronunciation and bilingual accuracy result, fresh Android runtime proof and the approved signed update path. Physical Samsung microphone, playback and payment-field verification remain open.

## Android candidate above 85%

2 December 2026. Sawt with two beams and an 8-bit encoder qualifies above 85% in all six language groups on the 76-recording Linux benchmark. Its Android model file is 2,552,059,904 bytes. The branch adds checksum-verified model import and native routing for both Android ABIs. The signed 0.1.0-dev.32 ARM64 owner test passed package identity, 16 KB alignment and original signer verification. The Android API 35 emulator passed all six fixture transcriptions and cancellation. The independent 56-recording check scored 85.7% Egyptian mixed and 81.9% Saudi mixed. Physical Samsung verification and the production accuracy gate remain open. [Native scores](evidence/voice-larger/native-sawt-85.json)

[Android build and emulator checks](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46794340754) · [Independent audit data](evidence/voice-larger/native-sawt-fresh.json)

The Drive delivery wraps the exact signed APK in a ZIP and stores the model in 25 numbered files. The included join script recreates the model and verifies its SHA-256. The full model file is 2,552,059,904 bytes. Android imports the assembled GGUF as a separate offline model.
