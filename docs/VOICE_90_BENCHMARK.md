# SaldoVault voice accuracy benchmark

This is the first-round benchmark. [Larger offline voice candidates](VOICE_LARGER_BENCHMARK.md) records the subsequent owner approval and current test results.

The current target is at least 90% word accuracy in each test group. Word accuracy is one minus word error rate. The scorer counts substitutions, deletions and insertions against reference words, with identical normalization for every model. A group passes only when its word error rate is at most 10% and all transcripts complete. Payment-field accuracy is a separate check.

## Frozen recordings

| Group | Dev.31 clips | Additional clips |
| --- | ---: | ---: |
| English | 7 | 0 |
| Read Arabic | 3 | 12 |
| Egyptian Arabic mixed with English | 6 | 24 |
| Saudi Arabic mixed with English | 0 | 24 |

The added clips were selected by a deterministic hash before any engine decoded them. Each clip was staged as mono 16 kHz PCM with the publisher and PCM SHA-256 hashes recorded. The added clips were independent of local model tuning. Upstream training overlap is unknown. The seven English recordings include six LibriSpeech speakers and the vendored Whisper JFK sample. Read Arabic uses FLEURS `ar_eg`. The mixed cohorts use Perle's code-switching benchmark. The GitHub runners downloaded public audio and model weights, then ran CPU inference with local files. Android replay used a disposable emulator with Wi-Fi and mobile data disabled. [LibriSpeech](https://www.openslr.org/12) · [FLEURS](https://huggingface.co/datasets/google/fleurs) · [Perle](https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch)

## Measured word accuracy

| Cohort | Dev.31 Android | Cohere Q5 | Whisper Medium INT8 | Verto INT8 | QwenCleo | Best whole transcript per clip |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| English original | 97.9% | 100.0% | 97.9% | 76.1% | 98.9% | 100.0% |
| Read Arabic original | 79.7% | 91.3% | 75.4% | 78.3% | 84.1% | 91.3% |
| Read Arabic added | 88.4% | 96.1% | 83.1% | 70.0% | 86.0% | 97.1% |
| Egyptian Arabic and English original | 39.8% | 84.7% | 85.7% | 75.5% | 71.4% | 94.9% |
| Egyptian Arabic and English added | 45.7% | 78.5% | 77.4% | 65.1% | 59.1% | 88.4% |
| Saudi Arabic and English added | 45.9% | 78.3% | 54.8% | 33.4% | 56.2% | 79.3% |

The right column uses the known reference to choose the lowest-error whole transcript per clip. It is an upper bound for switching among the five measured engines on this corpus. The added Egyptian and Saudi mixed cohorts remain below 90% even at this bound. All five engines processed 76 clips with zero incomplete results. Each tested engine fell short of 90% in at least one cohort.

The independent rerun verified that all 16 original publisher files, reference texts and decoded PCM hashes match the Dev.31 diagnostic. The expanded manifest SHA-256 is `37f2b4b2af33204da7b37e97bac0acb5f6e8dfbd5f590667623e87fc90b5360f`. [Audit and exact word counts](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46755317657) · [Saved metrics](evidence/voice-90/paired-metrics.json)

The Android replay used the selected language for English and read Arabic, and Automatic for both mixed groups. Cohere and Whisper Medium used English for English clips and Arabic for the other clips. Verto and QwenCleo took the audio without language hints. The original three read-Arabic clips had 14 edits in this replay and 13 in the previous diagnostic using the same PCM and reference text. Native language selection and silence checks passed. [Android run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46741726813)

The first QwenCleo run reached the runner time limit with 43 saved transcripts. The recovery reused those verified transcripts and decoded the other 33 in four partitions. The merge verified identical model and input checksums, and an exact set of 76 output filenames. All five scoring and retained-result tests passed in the final audit. [Interrupted run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46743081728) · [Recovered run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46752770439)

Cohere's 1,770,270,112-byte weights, Whisper Medium's 774,731,149-byte weights, and QwenCleo's 4,076,197,136-byte weights each exceed the 150 MB installer budget. Verto misses the mixed-language target. The accuracy gate remains open. Dev.31 is the current owner test build. [Cohere CPU run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46743892120) · [Whisper Medium job](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46741447148/job/142982224948) · [Verto run](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46741694384)

## Checks before an APK release

1. Assemble a separate consented corpus with unseen speakers, English accents, Egyptian Arabic, Modern Standard Arabic, Gulf, Levantine, Iraqi and Maghrebi Arabic, and within-sentence switching. Include quiet speech, ordinary background noise and notes through the two-minute limit.
2. Select or train an offline model using separate training and tuning data. Require no more than 10% word error in each declared validation group. Measure exact amounts, currencies, transaction direction and payment method independently. Preserve review before posting.
3. Verify the candidate inside the Android app. Exercise the language picker, playback, cancellation, silence and the two-minute cap. Compare latency, peak memory, battery and APK size against Dev.31. Keep the 150 MB installer budget and the existing app package and signing certificate.
4. After the emulator candidate qualifies, use a physical Samsung for live microphone quality, two-minute playback, real financial dictation and an in-place update that preserves the encrypted wallet.
