# CLEAN-01A: Cancelled Drive download ownership

Status: accepted only for bounded development21 debug emulator/fake Drive scope. Owning native0/2 in5.422s becomes2/2 in2.723s, with complete selected backup90/90 in429.242s. Broader CLEAN-01 remains open.

The shared DriveFiles download is used by cloud restore and post-upload hash verification. Its temporary file is created and caught inside withContext(IO). Cancellation as that context returns can throw after the inner catch has finished, before the caller receives the file and enters its deletion finally. The encrypted cache file is then abandoned. The blocking read loop also lacks a cancellation check between chunks.

This small ticket reaches only that shared download and native tests. Preserve limits, account/privacy guards, secret wiping, confirmed upload checkpoints and successful restore/hash behavior. Do not delete other cache files, remote objects, unknown formats, pending payloads, secrets or committed original audio.

Acceptance:

1. Reproduce cancellation during the first read and immediately after transport completion, using the existing real native restore/codec fixture and an isolated cache directory.
2. Both cases must keep the original ledger fingerprint/account binding and unrelated cache sentinel, wipe the supplied secret and leave no owned Drive temporary file. Stop consuming further chunks after cancellation.
3. Move temporary ownership cleanup outside the dispatcher boundary, retain successful return ownership and test both callers through focused and existing backup regressions. Build/lint/JVM/R8, exact artifact identities and size checks remain required for this product change.

Evidence: [clean01-download](evidence/clean01-download). This ticket does not complete CLEAN-01's separate process-death/startup staging and committed-audio recovery requirements, JOB-01, live Google or signed-release acceptance. No model, dependency, schema, signer or published build identity changes.

The first corrected full build fails in release Kotlin compilation on existing top-level extension references, while debug compilation succeeds. Retry02 is rejected before compilation because PowerShell splits an unquoted dotted Gradle property into a task. Both logs are retained. Retry03 quotes the property and disables incremental Kotlin compilation with otherwise identical source/tasks/toolchain/worker limit; its completed result is recorded below. No source workaround or cache removal is applied.

Retry03 completes successfully in2m34s:28 app JVM tests execute with no failures/errors/skips,142 unchanged core reports are reused, lint has0errors/24warnings and debug/test/R8 compile. This supports the exact nonincremental build command; the internal incremental-compiler cause remains unproved. Source review finds no P1/P2, both source pins and installed APK hashes match. The same two owning tests require secret wiping, unchanged ledger/account binding, an unchanged unrelated sentinel and no leaked owned file. During-read cancellation requires exactly one read, proving further chunks are not consumed.

The complete90-method backup selection includes all19 PortableFeaturesTest methods and both shared-download callers. Native Maestro preparation and English/Arabic Connect guidance pass1/1 in120s. All30 current native images are inspected in their named normal-font scopes. Large text, full149-case/financial regressions, spoken TalkBack and minified execution are not rerun for this narrow non-layout cleanup change; their earlier scopes and open findings remain separate.

Unsigned ARM/x86 outputs are137709741/138894140bytes, with11 ELF libraries per ABI and16KB ZIP packaging checks passing. Debug signature/packaging passes; this does not establish owner signing, current signed upgrade/recovery, ARM execution or publication. Current exact artifact hashes are in artifacts-green-03.json. No extra speech download or model/dependency change is introduced.

Cancellation is checked between reads; an already blocked native HTTP read can still wait for its existing60second read timeout. This change does not establish immediate network interruption or live Drive behavior.
