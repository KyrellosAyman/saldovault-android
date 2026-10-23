# QA-09C3b2c: Verify the returned Google account

Status: accepted for the bounded debug scope below. This stage does not establish live OAuth or complete account-bound restore.

Acceptance: before a non-Connect cloud action reaches folder lookup, verify that the authenticated token belongs to the device-selected account. Missing selection makes zero identity/folder requests. A token for another account or a selection change during the identity response makes one identity request and zero folder requests. Preserve the ledger and previous device binding in the synthetic fixture. A matching account must still proceed. Keep the existing localized Connect-required native flows.

The baseline extracts the existing post-authorization local privacy guard into `DriveFiles.verifyAccount`, with the same consumer call order. This creates a direct native test boundary for synthetic returned tokens without changing Google SDK authorization or introducing a fake account into an owner installation. The baseline still lacks authenticated identity verification; the owning test must demonstrate that failure before adding it.

The candidate will reuse the existing permission-ID hash, binding parser and privacy guard. Do not log tokens or account identifiers. Live Google configuration and owner sign-in remain last. Follow-on work must still carry the original context into folder/schedule callbacks and attach it to listed-copy confirmation and restore commit.

Evidence is in [qa09-returned-account](evidence/qa09-returned-account). All tests use the dedicated debug emulator and synthetic transports.

The extracted baseline compiles in1m54s and all three owning emulator cases complete0/3: a wrong returned account, a selection change during the identity check and missing selection each reach folder lookup. The candidate adds the authenticated identity checks and positive/already-stale controls. Corrected runtime acceptance is pending.

## Current acceptance,24 October2026

Accepted only for source-green-01 debug emulator scope. The baseline extracts the existing post-SDK local guard without authenticated identity verification; its three owning returned-account failures0/3 are preserved. The corrected source passes51/51 selected native cases in93.993s, including five identity contracts and all five cloud buttons in four language/theme modes. Wrong, missing, changed and already-stale account contexts stop before folder lookup; a matching authenticated account proceeds. Native Maestro Connect guidance passes1/1 in53s. All6 current relevant images are inspected. Build2m54s executes27 app JVM cases, lint0errors/24warnings; debug application/test compile and installed hashes match. R8/core/signing/large-text/TalkBack are not rerun at this substage. Carrying the original context through folder/schedule callbacks and attaching it to listed restore remains open, alongside CLEAN-01, JOB-01 and live Google. No model, dependency, schema, signer or published consumer identity changes.
