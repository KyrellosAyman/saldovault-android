# Native implementation architecture

The app is Kotlin/Compose for Android, with an Android-independent financial core. There is no hosted application backend, paid inference endpoint or web-view app wrapper. Package identity is com.saldovault.app; Android version codes increase while the package and owned distribution certificate must remain stable.

## Capture and accounting boundary

```mermaid
flowchart TD
    SMS["Enabled bank SMS"] --> Parser["Guarded bilingual parser"]
    Audio["Encrypted audio windows"] --> Whisper["Local Whisper"]
    Whisper --> Parser
    Parser --> Review["Review candidates"]
    Parser -->|"Approved exact template"| Ledger["Ledger transaction"]
    Review -->|"Confirm, link or separate"| Ledger
    Ledger --> DB["SQLCipher and Room"]
```

CaptureService keeps original source evidence and provisional candidates in the encrypted database. A voice draft cannot post until recording/processing completes and the user confirms it. Trusted-template SMS can post only when account, currency, direction, category and guards are resolved. Unknown card suffixes, contradictory payment methods, pending/declined items, unresolved card credits, multiple amounts/dates and possible duplicates prevent automatic posting.

Same-account, same-native-amount, nearby-date records are suggestions only. Capture links can associate a new source with an existing journal without posting money again. Distinct purchases require an explicit separate-payment decision. Stable event identities and Room transactions protect repeated actions; they do not prove two different bank references describe the same economic payment.

## Ledger and exchange rates

Money is Long minor units; decimal exchange arithmetic uses BigDecimal and rounds once when producing a report total. Each journal balances independently per currency. User accounts are assets or liabilities. Category expense accounts, income, opening equity and FX clearing accounts supply counterpart postings.

Original account amounts never change with the exchange rate. Latest complete reference snapshots value current wealth; each historical cashflow retains its original snapshot identity. A provider revision gets a new identity instead of rewriting historical rates. Missing historical conversions make reports incomplete. Own transfers and credit-card repayments create no income/expense, apart from explicit fees.

PlanningService materializes recurring occurrences idempotently. A confirmed installment is one journal: the funding account pays principal plus charges; principal either reduces linked debt or posts to its expense category; interest/fees remain expenses. Matching an already-posted bank expense reverses its old classification and creates the installment classification atomically, preserving the cash debit. Undoing that match reopens the installment and restores the original bank classification as an audited journal. Schedules never initiate bank payments.

## Local state and security

VaultRepository owns atomic posting, capture confirmation, account/category changes, immutable FX insertion and logical restore validation. Room schema 1 has accounts, journals, postings and typed documents. SQLCipher uses a random database key wrapped by Android Keystore and stored atomically. A missing device key does not trigger a destructive database replacement. Android platform backup is disabled; portable encrypted backups use an independent recovery secret.

Compose screens collect VaultModel state and execute storage work outside the main thread. Stable editor identities and saved input survive routine recomposition/rotation; failed validation leaves the editor open. Privacy screenshots/task previews and device credential/biometric locking are separate controls. Large ledgers, full long transcripts and all recovery/interruption UI paths still require the release-gate tests.

## Voice processing

DiaryService is a user-started microphone foreground service. It writes eight seconds of new 16 kHz PCM at a time, with a one-second overlap after the first window. Audio windows are individually encrypted and durable; processing commits window status, joined transcript and provisional extraction in one database transaction. Interrupted sessions can resume queued encrypted windows. The recording-start timestamp anchors relative dates.

ModelInstaller verifies pinned size/SHA-256 before activation. Accurate uses large-v3-turbo-q5_0; Balanced uses multilingual small. Whisper runs locally, with ARM64 Vulkan compiled and CPU fallback support. x86_64 is a development target. The pipeline is implemented, but broad natural code-switch accuracy, physical GPU execution, long-session resource use and low latency have not been established by host or emulator compilation.

## External adapters and background work

FxClient fetches public HTTPS reference rates and falls back to a second public provider. Workers refresh on startup/periodically and respect provider update times; native balances remain available offline. No financial records are sent to rate/model download endpoints.

DriveAccess requests drive.file authorization through Google Identity Services. DriveBackup encrypts logical records before upload and verifies downloaded bytes before marking a copy successful. Daily/N-day, weekly and monthly WorkManager chains retain cadence after delays, and generation identifiers prevent stale work from overwriting a newer schedule. Android may defer background execution. The current portable format includes records, categories, settings and transcripts, explicitly excluding original audio.

Source, runtime integration and empirical evidence are separate. RELEASE_GATES.md records unfinished features and unverified hardware/OAuth behavior; a passing build is never a release authorization.
