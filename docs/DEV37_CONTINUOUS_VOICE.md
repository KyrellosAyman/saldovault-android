# Development 37 — continuous voice transcription

7 December 2026 (Cairo). Owner feedback on Dev.36: slow final decoding, background interruption, no percentage, manual transcription after stop, and insufficient live transcription.

## Root cause and implementation
- The old capture loop intentionally canceled its compact preview upon stopping and marked all windows queued for a separate manual final pass. Dev.37 uses a single ordered consumer of durably encrypted windows. Capture and the final decoder overlap, and a committed window is never intentionally decoded again.
- Normal stop and the two-minute timeout commit the tail, persist the stable duration and transition the existing foreground service to media processing. No review/transcribe tap is required. Original audio and mandatory financial draft confirmation remain.
- Percent uses unique committed samples rather than overlap or wall time. UI and private foreground notification report the same progress; 100% is reserved for final commit.
- Decoder failure does not stop capture. A one-time retry after stop resumes only queued windows. A pause/OS termination retains encrypted original audio and committed transcript; hard force-stop requires reopening and resuming.
- Worker binding no longer suppresses foreground importance. The service explicitly remains independent of task removal; notifications use distinct Stop and Pause actions. No cloud ASR or runtime charges.
- No change to the installed high-accuracy/compact model selection, encrypted wallet schema or V2 signing identity.

## Gate
Source changes are a Dev.37 candidate, not a verified APK. Unit tests cover unique sample progress and the on-device capture test now specifies live completion, background activity and automatic finalization. Build/lint, on-device runtime, speed, mixed-language accuracy, upgrade and signing gates must be recorded separately with actual evidence.
