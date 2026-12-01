# Development 30 phone feedback

The owner reported that the Google sign-in action was missing, backup files could not be transferred and recording quality was poor on a Samsung. Development 29's Drive checks used an emulator and mocked Drive endpoints.

## Implementation

- Settings links to **Google Drive sign-in & backups**. The backup screen presents **Sign in to Google Drive**, encrypted file export and restore even when amount privacy is active. The plaintext CSV tools still require amounts to be shown.
- A first file export guides the owner through saving and confirming a recovery key, then opens Android's document picker. A successful copy reports that the file was saved. A previously created archive still requires its original secret. Picker actions survive Activity recreation in memory, and restore still checks the pre-picker wallet fingerprint before replacing anything.
- Account linking checks the selected Drive folder before changing the locally linked account. Cloud authorization uses the minimal `drive.file` scope. The signed device still needs the approved account's live Google consent.
- Voice notes show a live waveform, elapsed time and stop button. The microphone stops at 120 seconds or 1,920,000 samples, whichever is reached first. Encrypted audio can be played or discarded before transcription. On-device transcription starts only after confirmation.
- Recording uses Android's voice-recognition microphone path where available. Capture finishes before the speech models run. Playback follows the stored audio overlap. The multilingual model can process an Arabic window if the Arabic model does not return a usable result.

## Verified on the development 30 candidate

- [Final source and Android regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46605017838) passed 317 core and 73 app JVM tests, Android lint, minified packaging and 131 emulator cases, including portable recovery and an in-place upgrade from the v24 baseline with the CI signer. The emulator enforced the two-minute note limit, kept the original frames encrypted, created no transaction and deleted the preview successfully. Settings exposed Google sign-in and encrypted file controls with amount privacy enabled. The [first regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46599002804) exposed a test cleanup timestamp mismatch. The amended fixture restores the exact original setting row.
- [Fake Drive regression](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46599574185) passed 76 cases, including account/folder binding, schedules, resumable uploads, failures, recovery and restart. An offline speech-permission case also passed. Its first expanded run flagged stale audio and accessibility fixtures and failed to find the system picker's Save control. The [fixture and file-picker retest](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46603562469) passed all seven cases. The actual Android system picker saved and reopened the same encrypted archive byte-for-byte. The bundled English model transcribed the pinned public WAV offline. The enlarged-text and landscape accessibility cases also passed.
- [Packaging](https://github.com/KyrellosAyman/saldovault-android/actions/runs/46598977077) used the same production app sources and build configuration as the emulator regression. Both consumer APKs preserve `com.saldovault.app`, version code 30 and the owner's existing signing certificate. Verification covered model assets, APK size and 16 KB ZIP/ELF alignment. The ARM64 APK and its private Drive ZIP were independently read back and matched the local checksums.
- Google Auth Platform lists the one approved account in Testing. Drive API is enabled, the Android client package and SHA-1 match the owner certificate, and `drive.file` is the sole declared scope. See [Google Drive OAuth setup](OAUTH_SETUP.md).

| Owner candidate | Bytes | SHA-256 |
| --- | ---: | --- |
| ARM64 APK | 138,266,732 | `7d2c2cf9d49bd20d606c2c5cacee1f16fd8bc15dcfa94dc29780b03bdd007ca7` |
| x86_64 APK | 139,450,443 | `f954dd71e5890883577bc98b44981cc5a0fe823248ad49cadaf33b4f86cea2b1` |
| Private Drive ARM64 ZIP | 104,119,684 | `5378aaa512d6d0b1b0bf7400b5c7af00b19ada1e688c8acb65e799c00f42d543` |

## Physical acceptance

- Upgrade the installed owner-signed app on the Samsung without clearing its data. Confirm the wallet still opens. Verify encrypted export and independent recovery with a synthetic wallet before testing restore on a wallet that matters.
- Link the approved Google account, create a backup, check that the uploaded copy can be found and restore it on a clean installation with its recovery key. Test account cancellation and resumed or expired authorization before accepting automatic backups.
- Record and play natural Egyptian Arabic, English and mixed speech in quiet and typical background noise. Check microphone denial, interruption, playback, transcription, draft review and the two-minute stop on the actual phone.

## Before production distribution

1. Complete the signed Samsung upgrade, encrypted file and live Google checks above. Verify an automatic backup after reconnect and after the originally granted test authorization expires.
2. Exercise the current Android and ABI matrix, including physical ARM64 microphone and playback performance, 16 KB runtime compatibility, SMS installer permissions and wallet recovery after interruption.
3. Close the remaining UX and accessibility acceptance and the independent functional and release gates. Keep the observed results tied to the build that ran them. See [release gates](RELEASE_GATES.md) and [feature tracking](FEATURE_PROGRESS.md).
4. Review production Google consent branding, privacy and distribution requirements against the selected distribution path after hardware acceptance. Keep the test account restricted until production acceptance is approved.
