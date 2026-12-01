# Development 30 phone feedback

The owner reported that the Google sign-in action was missing, backup files could not be transferred and recording quality was poor on a Samsung. Development 29's Drive checks used an emulator and mocked Drive endpoints.

## Implementation

- Settings links to **Google Drive sign-in & backups**. The backup screen presents **Sign in to Google Drive**, encrypted file export and restore even when amount privacy is active. The plaintext CSV tools still require amounts to be shown.
- A first file export guides the owner through saving and confirming a recovery key, then opens Android's document picker. A successful copy reports that the file was saved. A previously created archive still requires its original secret. Picker actions survive Activity recreation in memory, and restore still checks the pre-picker wallet fingerprint before replacing anything.
- Account linking checks the selected Drive folder before changing the locally linked account. Cloud authorization still uses the minimal `drive.file` scope. A signed device must complete Google's OAuth configuration and consent separately.
- Voice notes show a live waveform, elapsed time and stop button. The microphone stops at 120 seconds or 1,920,000 samples, whichever is reached first. Encrypted audio can be played or discarded before transcription. On-device transcription starts only after confirmation.
- Recording uses Android's voice-recognition microphone path where available. Capture finishes before the speech models run. Playback follows the stored audio overlap. The multilingual model can process an Arabic window if the Arabic model does not return a usable result.

## Required acceptance

- Standard regression, the privacy-mode Settings and file-backup journey, and a two-minute native recording to an encrypted preview.
- Verify same-signer upgrade and portable restore, then repeat the recording and playback on the Samsung with natural Egyptian Arabic, English and mixed speech.
- Confirm live Google consent and backup and restore using a synthetic wallet. See [Google Drive OAuth setup](OAUTH_SETUP.md).
