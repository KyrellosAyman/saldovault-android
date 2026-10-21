# Development 12 — compact native redesign and setup

The owner-approved test APK exposed oversized type/controls, horizontally misaligned navigation labels, stale generic errors and an unregistered native Google authorization flow. The owner requests a quieter Money Manager-style transaction interface, first-run access requests, and a SaldoVault Drive folder retaining the newest three backups. This is an incremental native update with the same package, schema and signer. The owner has explicitly authorized labelled test APK delivery and will test on the S25 Ultra; this does not authorize a final-release claim while mandatory gates remain open.

## Presentation architecture

A shared compact design system defines bundled language-aware typography (14sp body, 12sp supporting, 18sp toolbar, 22–24sp monetary emphasis), 8/12/16dp spacing, 12dp surfaces and 48dp minimum actions. System font scaling remains enabled. Navigation labels size to their text and center below their own icon; each item has test tags for measured alignment. At large text labels may wrap within their item, not spill into the next item. Accessible label/icon semantics remain together.

Pages use progressive disclosure: transaction records first, grouped compact settings, categorized More rows, succinct voice/backup descriptions and expandable advanced backup/CSV options. Charts and financial calculations retain their existing data sources. Black Gold and Porcelain retain distinct green/red/blue category roles and contrast checks. Language/appearance move into actual Settings rather than occupying every page as unexplained controls. Subpages have a back action. Alert dialogs inherit the current theme/language. Operation feedback uses a dismissible snackbar and is cleared when leaving the originating page, rather than pushing an unrelated page down.

## First-run access

A first-run setup sheet explains read-only bank SMS, microphone for voice entry and reminders. Allow & continue requests Android permission groups sequentially; each native decision is respected. Not now remains available. Completion is device-local rather than portable-wallet metadata so restoring a wallet does not imply permissions on a new phone. Requests/grants are rechecked when entering a feature. Denied SMS does not block manual entry. Android restricts SMS grants by installer; the app must not promise to grant itself access or request send/write SMS. Settings provides access status and a way to request missing permissions again. The instrumentation runner establishes the already-completed setup prerequisite for the normal regression; explicit setup tests clear it and exercise the real flow.

## Authorization and backup

Separate Connect Google Drive from encrypted backup actions. Connection does not require a recovery secret. Backup/restore validate the 12-character minimum inline before opening authorization or a file chooser. The same validation protects scheduled setup. Native authorization tracks one pending action, handles RESULT_CANCELED separately, checks pending intents/tokens and maps documented Google status codes to localized, non-secret actionable errors. Recreated/lost actions ask the user to retry. App theme changes must reach outer Activity dialogs immediately.

Use only drive.file. A Drive folder service finds an app-marked SaldoVault folder or creates one; uploads set that folder as parent. Listing excludes the folder itself. Retention queries folder children and only app-marked verified archives, sorts by server creation time with deterministic ID ties, preserves the newest three and protects the newly verified upload from deletion. Never prune after failed upload/hash verification; leave unknown or unverified files untouched. Older app backups outside the folder remain available to restore and are not silently moved/deleted. Folder existence and account are revalidated with the current access token rather than trusting a cached folder ID after switching accounts. Do not embed client secrets, enable billing or substitute a ChatGPT Drive connection for native authorization.

## Validation and delivery

JVM checks cover status/error classification, validation boundaries, setup sequencing and newest-three retention including invalid timestamps/duplicate IDs, unknown files and newly-created ordering. Android checks exercise alignment in four modes and large text, first-run skip/permission completion/relaunch, inline backup validation before OAuth, settings density, current-theme dialogs and fake transport folder/list/prune contracts. Then run finance/persistence/portable and existing UI regression on the preserved installation. Build lint/debug/test/minified outputs, verify the pinned owner signature and 16KB packaging, and smoke a same-signer owner update without uninstall/data clear. Capture and view actual native screenshots in English/Arabic and both themes. Package a monotonically versioned test APK with known live-OAuth and physical-device gaps stated. No all-features or 100% claim follows from selected checks.

## Primary references checked 21 October 2026

- https://play.google.com/store/apps/details?id=com.realbyteapps.moneymanagerfree — reference density/navigation; use original SaldoVault styling/assets.
- https://developer.android.com/training/permissions/requesting — contextual runtime requests and denial handling.
- https://developer.android.com/identity/authorization — Android OAuth registration for package/SHA-1 and AuthorizationClient flow.
- https://developers.google.com/workspace/drive/api/guides/folder — folder MIME and parent metadata.
- https://developers.google.com/android/reference/kotlin/com/google/android/gms/common/api/CommonStatusCodes — documented status classification.
