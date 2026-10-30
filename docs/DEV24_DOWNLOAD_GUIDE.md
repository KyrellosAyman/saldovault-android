# Development24 experimental TEST

This is the existing private TEST for SaldoVault 0.1.0-dev.24, build24. It is not a final release. Unpublished Development25 work is not included. Package: `com.saldovault.app`; wallet format: schema1; signing certificate: the same pinned owner certificate.

Choose the ARM64 download for a compatible ARM device, or x86_64 for an Android emulator. ARM64 is **BUILD-ONLY**: no phone testing has been performed. Both downloads are below150,000,000 bytes.

| Download | Exact size |
| --- | ---: |
| [ARM64 TEST APK](https://github.com/KyrellosAyman/saldovault-android/releases/download/v0.1.0-dev.24/SaldoVault-0.1.0-dev.24-ARM64-TEST.apk) | 137,791,484 bytes |
| [x86_64 EMULATOR TEST APK](https://github.com/KyrellosAyman/saldovault-android/releases/download/v0.1.0-dev.24/SaldoVault-0.1.0-dev.24-x86_64-EMULATOR-TEST.apk) | 138,975,195 bytes |

ARM64 SHA256:

```text
a5c242957e1d4329d8827cb49fbb2799279035a41a04efbb393f56a9beaf6c20
```

x86_64 SHA256:

```text
6fee2627d221d4c1f542b2893fd90dad6bad51c4c5e32bde09772d3d162f33b7
```

[Checksums](https://github.com/KyrellosAyman/saldovault-android/releases/download/v0.1.0-dev.24/SHA256SUMS.txt) and [build identity](https://github.com/KyrellosAyman/saldovault-android/releases/download/v0.1.0-dev.24/build-identity.json) describe these exact artifacts. On Windows, run `Get-FileHash -Algorithm SHA256 "<downloaded APK path>"` and compare the complete hash before installing. Stop if it differs.

## Update an existing installation

1. Open **More → Backup & restore**. Enter a recovery secret of at least12 characters, retain that exact secret safely, then choose **Export encrypted local backup** and save the file somewhere you can access independently of this installation. You need both the encrypted file and its secret for recovery.
2. Install the matching APK over your existing app, retaining its data. Do not uninstall or clear app storage to resolve an installation error. If you already have a newer build, keep it; this page does not provide a downgrade procedure.
3. Reopen SaldoVault and check your accounts and records. If Android refuses the update or the expected data is missing, stop and keep the original installation, backup file and recovery secret intact.

## Recover from a local backup

Restoring replaces the destination's records. Export its current wallet first if you need to retain it, and have the saved file's exact secret ready.

Open **More → Backup & restore**, enter that secret and choose **Restore local copy · replaces records**. The **Replace local records?** confirmation appears first. Choose **Cancel** to keep the current wallet, or **Choose backup** to open Android's picker. Selecting the backup then starts the restore; there is no second confirmation after file selection. You can back out of the picker before selecting a file. A wrong secret or damaged file must not be treated as a successful restore; retain the original file and retry with the correct copy and secret. There is no secret-recovery or destructive-reset shortcut in these instructions.

## Known limits

This TEST fixes the saved English/Arabic guidance shown after an interrupted backup import. Recognition stays experimental: review every speech draft. The recorded runtime checks use a synthetic API36 x86 emulator. Phone/ARM execution, 16KB-kernel runtime, audio playback, full accessibility/security coverage, long bilingual speech accuracy and live Google Drive verification remain open. This page adds clearer delivery guidance and artifact checks; it does not qualify a new APK or close final-release gates.

<details>
<summary>Original Development24 qualification, retained unchanged</summary>

Experimental TEST, not a final release. Package com.saldovault.app, version 0.1.0-dev.24/code24/schema1, same pinned owner signer. Both consumer APKs are below150MB.

Interrupted backup imports now retain guidance across recreation and use the selected English or Arabic language. No model, download, dependency or speech behavior changes.

Scoped validation: six native callback regressions pass in72.168s, with16 original dialog images inspected and full debug-wallet preservation per case.173 JVM reports (144 unchanged core reused,29 app executed), lint0errors/24warnings, debug/test/R8 compile. Signed23-to24 emulator update preserves installation identity; native safety36s, Arabic picker38s/return9s and marker recovery/audio export83s each pass1/1. Authenticated recovery preserves64000 original PCM bytes; cold restart retains declared wallet values. Eight visible current signed images reviewed; one protected provider-dialog frame excluded. Original failed tests remain in source evidence.

ARM64 is BUILD-ONLY. Runtime scope is synthetic API36 x86/4KB emulator; no fresh-device24 recovery, signed full-wallet fingerprint, audio playback, full accessibility/font/keyboard/security matrix, ARM/16KB-kernel or long bilingual speech acceptance. Speech remains experimental with mandatory draft review. Live Google verification is deferred. Final-release gates remain open.

Code source:5666a99e935b3d36cbd60b14a67d7724e145287a. Qualification/tag:49ed2b8604c7860d50017bbc451d5c928fececbe. See docs/DEV24_VALIDATION.md and docs/CLEAN01I_IMPORT_LANGUAGE.md at this tag. Use the ARM64 file for compatible ARM devices and x86_64 file for the emulator. No phone testing was performed.

</details>
