# Native Google Drive setup and verification

6 December 2026: The owner authorized the new V2 signing identity and Dev.34 is published. Register the new public SHA-1 in `saldovault-testlab` before testing Dev.34 Google Drive authorization. The known V1 Android OAuth registration remains historical. The V2 registration has not yet been verified. The owner-controlled `saldovault-testlab` project was configured on 1 December 2026. Google Auth Platform shows External / Testing with one approved test account. The Google Drive API is enabled, the Android OAuth client matches the signed APK, and `drive.file` is the sole declared scope. These settings establish the test environment. Live consent, backup and restore on the owner's Samsung still require verification.

| Setting | Exact value |
| --- | --- |
| Android application ID | `com.saldovault.app` |
| Android OAuth SHA-1 (V1 historical) | `EA:F9:4F:14:8B:EB:2F:14:76:2E:CD:37:EF:32:5E:44:EE:F9:EA:18` |
| Android OAuth SHA-1 (V2, register for Dev.34+) | `61:08:5B:32:56:B8:3B:03:51:4E:AC:75:3B:3F:C6:22:3F:A5:B6:C1` |
| Certificate SHA-256 (V1 historical) | `B6:AF:78:57:C1:5A:A2:9A:99:60:1F:21:9F:CF:EA:C2:9B:91:FF:FA:DD:AE:81:2A:4D:0A:F3:5B:10:DE:B3:5E` |
| Certificate SHA-256 (V2) | `FE:4E:CF:09:D4:A9:6F:62:13:DD:12:B5:DB:63:9C:E1:A0:74:D1:18:BA:44:45:AB:B6:A4:23:09:BA:F7:B9:AF` |
| Requested scope | `https://www.googleapis.com/auth/drive.file` |
| Native SDK | Google Identity AuthorizationClient, play-services-auth22.0.0 |

In an owner-controlled Google Cloud project, enable Google Drive API, complete accurate branding/privacy/terms information, declare only the scope above, and create the Android OAuth client with this exact package and certificate. Google's setup guide also describes a web client for a backend; SaldoVault's current client-only flow does not request a server authorization code or embed a client secret. Follow current Console requirements and do not place credentials in Git or the APK. Test-user/production consent settings and authorization expiry must be validated for unattended backups; being in testing mode is not a production-readiness claim.

Install Dev.34 as the owner-authorized one-time clean installation after removing V1. Install future V2-signed APKs as normal updates. In SaldoVault, open **Settings → Google Drive sign-in & backups → Sign in to Google Drive** and select the approved test account. With a synthetic wallet, check cancellation and denial, upload and verified download, complete listing, scheduled backup, revoked access, offline/full-storage failures and restore into a fresh installation using the wallet recovery key. Use the encrypted file controls on the same page to check local export and restore separately.

Google Play app ownership verification is optional in Google's Android authorization setup; publishing, paid developer registration and billing activation are not performed by this implementation. `drive.file` is a recommended non-sensitive per-file scope and still requires correct basic app/consent configuration. Free API use does not remove the user's Drive storage quota or Google's policy requirements.

Official references (checked21October2026):

- https://developer.android.com/identity/authorization
- https://developers.google.com/workspace/drive/api/guides/api-specific-auth

Do not register the internal debug certificate as the production identity or replace this release key when preparing updates. A distinct debug OAuth client can be configured only for a dedicated test installation if needed.
