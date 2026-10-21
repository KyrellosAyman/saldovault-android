# Development 12 — validation in progress

The native compact redesign, first-run access setup, inline recovery-secret validation, Google error classification and app-folder/newest-three backup policy are implemented. Stable package com.saldovault.app, versionCode12/versionName0.1.0-dev.12, schema1 and owner signer are preserved. Test APK distribution is explicitly owner-approved; final-release gates remain mandatory.

Completed build: offline cached Gradle build succeeded in3m19s,153tasks (45executed/108up-to-date). All162JVM cases pass (142core +20app,0failures/errors/skips). Lint0errors/21warnings: existing dependency/KAPT/style/SDK-integer policy warnings plus one notification-permission API-integer warning and three optional KTX style suggestions in setup code. Notification permission is requested only on API33+; its string constant is used in the API-parameterized permission plan. Debug, test and minified release APKs compile.

The first build's production code and JVM tests compiled, but a new test incorrectly chained performImeAction after performTextInput, which returns Unit. It was corrected by invoking the action on the field node separately. A subsequent online build session was interrupted by the execution environment's blocked Maven network request. Both logs are retained. The successful offline build uses cached pinned dependencies; this is not a dependency-update claim.

The pinned owner signer signed the minified internal candidate. Signature, all15native ELF alignments and ZIP16KB packaging checks pass. Candidate:38073476bytes, SHA256518bac763e963b9842fc8ba02385eb9ce2fdd133aeabb2d332ce373718b72590. Debug/test/owner identities are in dev12-build-identities.json. This is not real16KB runtime proof.

Android runtime, visual/large-text acceptance and same-signer owner upgrade are pending. Native Google Cloud package/certificate registration and live OAuth/Drive acceptance are not completed; fake transport contracts do not establish them. Physical Samsung speech/SMS/background/long-session and other RELEASE_GATES remain open. No development12 APK has been distributed yet.
