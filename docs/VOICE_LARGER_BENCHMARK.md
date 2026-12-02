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

The paired CPU experiment compares Sawt BF16 with an eight-bit encoder and keeps the decoder in BF16. It checks two and four beams on the same 76 clips, records resident weight bytes, and times inference. An eight-bit storage test with temporary dequantization can establish accuracy retention and weight savings. Android latency and APK size require a separate native build measurement. [Paired optimization run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46775036777)

## Calibration and fresh validation

The public calibration split has 96 recordings and the fresh bilingual split has 56. A deterministic selection excluded repeated recording IDs, normalized transcripts, source hashes and decoded PCM hashes across the splits and the original corpus. The CPU fitting job logged 32 of 96 calibration clips before its 25-minute runner limit. The fresh 56-clip evaluation did not start in that run. The current accuracy results come from the repeated 76-clip diagnostic. [Frozen corpus](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46768259160)

## APK acceptance

The package checker accepts an explicit larger speech APK allowance for a consumer candidate and records when it applies. Publisher weights remain subject to provenance and digest verification. ABI, package identity, test and debug flags, native and ZIP alignment, and the pinned owner signer continue to apply through the same checker. Three synthetic tests cover the old exact byte boundary, the larger allowance and refusal of a wrong signer.

An updated APK requires a qualifying pronunciation and bilingual accuracy result, fresh Android runtime proof and the approved signed update path. Physical Samsung microphone, playback and payment-field verification remain open.
