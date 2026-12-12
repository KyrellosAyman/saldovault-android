# SaldoVault owner-test publishing

A push by the owner to `release/dev46-interface` or a later `release/dev<number>-<slug>` runs Android release checks. Keep the Android source on the latest versioned branch. The default branch contains the trusted release workflow. Do not build the app from the older default-branch Android source.

The publishing workflow runs on main after Android verification succeeds. Only the final step reads `SALDOVAULT_RELEASE_SIGNER_V2` from the `saldovault-signing` environment. Limit that environment to the **branch** main. Keep signing material out of repository secrets, logs and artifacts. The publisher loads the V2 tooling from a reviewed immutable commit. It never checks out the untrusted candidate in the signing job.

1. Require a completed owner push, current SHA, successful job and every required step. Reject a duplicate or older version.
2. Read the unsigned ARM64 artifact from that exact run and compare its digest and package report. Verify the package, version, native alignment and offline models independently.
3. Sign with the existing V2 certificate. Compare all payload entries before and after signing. Build and reconstruct three exact-base patches from previous signed releases.
4. Upload to a draft. Recheck branch, tag, file list, sizes and digests before publishing. Confirm the public tag and all public digests afterward.

A failed check leaves the last published version in place. For a transient failure use **Publish verified SaldoVault prerelease → Run workflow** on main with the successful Android checks run ID while its artifact is retained. Identical draft uploads can resume. A conflicting draft requires inspection. Do not overwrite it or move tags.

If the environment has no signer, the existing signing Codespace can run the same publisher. Use the exact reviewed tool revision from the workflow and copy the two main-branch publisher files into its scripts directory. Run the workflow's tests, then run `python3 -I scripts/auto_publish.py RUN_ID --build-tools PATH_TO_BUILD_TOOLS_36` in that isolated directory. The same publication checks apply.

A published owner-test build remains a prerelease. Check the APK on the intended phone before marking device, voice or Google authorization gates complete.
