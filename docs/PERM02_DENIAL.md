# PERM-02 refusal and Settings return

25 October2026. Bounded emulator acceptance, unchanged LINK03green01 development25/schema1. No production, model, dependency, signing or APK change. The two retained synthetic API36x86_64/4KB permission AVDs use host GPU rendering. The separate22-journal finance wallet was never started or changed for this ticket.

## Evidence

The exact artifact/source hashes and independently checked results are in [acceptance](evidence/perm02-denial/acceptance-01.json). Existing PermissionFlowPhase's denial/one-time method passes1/1 in10.621s after its documented revoke/clear-flags prerequisites on Skip/18570. It refuses SMS and notifications, accepts one-time microphone, refuses SMS again, opens actual Android Settings on the next attempt, and returns without a first-run loop. This does not qualify one-time expiry or interrupted capture under PERM-03. CompactDesignTest's originating-tab method passes1/1 in5.4s, including activity recreation for Records, Statistics, Accounts and More. Its existing synthetic fixture disables screenshot protection; that is not a production-default change.

Five complete Maestro journeys pass:

| Journey | AVD suffix | Seconds | Result |
|---|---|---:|---|
| First microphone refusal, retry, permanent refusal, Settings redirect | Allow/18572 |29|1/1 SUCCESS|
| Return without granting, originating Accounts, later Settings retry | Skip/18570 |13|1/1 SUCCESS|
| Grant microphone through native Settings, refresh Allowed, return Accounts | Skip/18570 |10|1/1 SUCCESS|
| Manual cash account/expense with SMS and notifications denied | Skip/18570 |59|1/1 SUCCESS|
| Arabic/light notification refusal, localized error/state, return Statistics | Allow/18572 |32|1/1 SUCCESS|

On Skip, the second microphone refusal sets native USER_SET/USER_FIXED. Returning from Android Settings without granting leaves the microphone row Not allowed; explicit later retry opens Settings again without a repeated system prompt. Selecting Allow only while using the app through the native permission screen updates the app's row to Allowed on resume. Native final flags independently confirm microphone granted and READ_SMS/RECEIVE_SMS/POST_NOTIFICATIONS denied. With airplane mode1 and Wi-Fi disabled, real UI creation of PERM02 Cash at2EGP and an expense of0.25EGP leaves the visible account and combined balance at1.75EGP. No fixture posting is replayed. This is a small usability check, not a fresh whole-wallet journal or cold-persistence qualification.

On Allow, only microphone is revoked/flags cleared as an explicit fresh-denial prerequisite, preserving its completed first-run plan and prior grants. The corrected full microphone journey passes end to end. Notification is then revoked/flags cleared as a separate prerequisite. The Arabic/light journey drives its actual system dialog, shows Arabic refusal guidance and Not allowed state, and returns to the originating Statistics tab. Android system language remains English; app Arabic is tested independently. Screenshot privacy is deliberately disabled through the synthetic fixture's UI for this visual check and restored afterward, with English/Black Gold, in a separate18s Maestro1/1 fixture-restoration pass. This does not establish Arabic Android system dialogs or the whole font/theme/accessibility matrix.

Fourteen original images from the five accepted journeys were inspected. Thirteen contain the expected native/app screen; Allow's first-refusal app capture is correctly black under retained screenshot protection and is not claimed as visual guidance evidence. The readable English guidance is independently visible in Skip's retained failed-run original and its actual controls proceed successfully. Actual trees bind denied row labels and selected originating tabs. No raw wallet, SMS provider, recording or account-token export is used.

## Retained failures

Three complete Maestro ERROR runs stay failed:34s used the first-refusal button ID for Android's second refusal;29s assumed a combined Microphone, Not allowed text node while the hierarchy contains separate label/value children;17s assumed am start had brought the app over a retained Android App info window. The corrected full denial passes29s on the other retained permission fixture, and continued return/regrant journeys pass without resetting the first fixture or duplicating its finance entries. The corrected Arabic journey uses Android App info's observed Open action before selecting its app tab. The failed permanent-denial continuation remains evidence-only, rather than an unqualified active flow.

Host boot-not-ready refusal, a Settings package-name guard refusal, and an immediate-after-launch null UI root are retained as unaccepted observations. The invalid initial XML contains a missing-file diagnostic and is explicitly not UI proof. Resource-ID prefixes are not treated as package ownership evidence. No denial was hidden by clearing app data, reinstalling or weakening product controls.

## Limits

No new build was necessary; existing consumer packaging remains ARM137758893B/x86138943292B, below150000000B, with the previous exact LINK03 packaging scope. The179771310B debug APK is a lab artifact. No speech inference, download, paid service or Google connection runs here. Whole-UI contrast/TalkBack/keyboard/font scales, lower API/phone/installer, one-time expiry/revocation during capture, signed/minified runtime/update/recovery and all independent final gates remain open. Owner TEST24 remains the only published update; this is not a final release.
