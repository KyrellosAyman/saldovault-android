# Dev.45 grouped gold and bilingual speech

Home, Accounts and Holdings group active gold by exact normalized grams and effective karat. Each expandable row shows the piece count, weight and sum of existing piece values in the main currency. Missing FX is marked partial. Unknown weights stay accessible. Sold pieces retain their history in Holdings. Sales, reversals and deletions still address an individual original ID. No database, key or backup format changes.

The default Egyptian Arabic + English mode uses the bilingual Arabic token of Ibrahim Amin's code-switched Whisper Small on supported memory budgets without Sawt. Explicit English keeps the base route. Installed Sawt remains available on devices with sufficient memory. Low memory and failed decode recovery keep the compact model. One failed window no longer forces every subsequent window into recovery. Verified downloads occur at build time. No audio is uploaded. Review transcripts before accepting drafts.

## Reproduction

Build with Python 3.11 or newer, NumPy 2.3.5, curl, and the usual Android toolchain. scripts/egyptian_model.py checks the source weights and base tokenizer, converts tensors and produces Q5_1. Gradle and scripts/check_apk.py independently verify the output digest. Source and license notices are included in the APK.

The vocabulary scorer uses word counts from rows 30 through 299 of Perle AI ASR_Code_Switch Egyptian Arabic–English metadata at revision 1cc5950241e02500c43e39e8f37cce93c2dca5fb. Run python3 scripts/train_egyptian_vocab.py metadata.jsonl to regenerate. The first 30 recordings were reserved for comparisons. No acoustic fine-tuning or claim about inclusion in third-party training. Scoring chooses whole hypotheses. The original recording is subject to the user's existing retention choice.

## Verification scope

451 JVM tests passed during development. Android instrumentation, package verification and phone microphone accuracy are tracked separately. This is an owner-test prerelease.
