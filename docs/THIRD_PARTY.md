# Third-party source and runtime choices

- whisper.cpp v1.9.5, source vendored from the official ggml-org release tag. MIT, including bundled ggml notices under third_party/whisper.cpp.
- Development16 reuses the first encoder result from automatic language detection only at offset zero with the default audio context and without encoder/progress callbacks, token timestamps or DTW. Other paths retain their previous encoding behavior. Public-fixture exact-output, encoder-count, offset/context/explicit-language and abort comparisons are recorded under evidence/dev16; this is a local source patch, not a new upstream version.
- Development14 bundles multilingual Base Q5_1 (59,707,625 bytes, SHA-256 `422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898`) from official whisper.cpp model revision `5359861c739e955e79d9a303bcbc70fb988958b1`. Whisper's MIT model notice and exact provenance are retained in the APK. Every financial draft requires review. The earlier488/574 MB download profiles are historical and no longer selected.
- Test-only Whisper multilingual base GGML model: 147,951,465 bytes; SHA-256 `60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe`. Optional local download validated before activation. Official ggerganov/whisper.cpp model manifest; Whisper MIT license.
- SQLCipher Android Community 4.19.1, exact Maven dependency. BSD-style terms; no commercial or trial binaries.
- Kotlin 2.2.20, Android Gradle Plugin 8.13.0, Compose BOM 2025.10.01 and Room 2.8.3 are pinned rather than dynamically upgraded.
- Google Identity Services authorization uses drive.file only. OAuth app/client registration and signing-certificate association must be completed before a live Drive test.
- Public reference FX uses ExchangeRate-API Open Access with attribution and caching; fallback uses Fawaz exchange-api. Reference rates are not actual bank settlement prices.
- Manrope and Noto Sans Arabic use the bundled SIL Open Font License notices.

Before release, generate the resolved dependency/license inventory and confirm native 16 KB compatibility and all model redistribution notices. A dependency being free does not establish device accuracy or performance.

- Vulkan-Headers and SPIRV-Headers are vendored from the official vulkan-sdk-1.4.363.0 tag, with upstream licenses and SALDOVAULT_SOURCE.json archive provenance. Vulkan is compiled for ARM64; physical GPU execution remains unverified.
- Three Egyptian Arabic development smoke samples use Google FLEURS ar_eg dev, CC BY 4.0, https://huggingface.co/datasets/google/fleurs (Google FLEURS contributors). Normalized transcripts/word-error comparisons are retained for model evaluation, not used as a held-out financial acceptance set.

- Lucide 0.468.0: 45 bundled native vector category icons converted from the official SVGs. Upstream ISC/Feather license notices and archive provenance are retained under third_party/lucide. Original SVGs are retained so the conversion is reviewable.
- Sherpa-ONNX 1.13.8 / Qwen3-ASR 0.6B int8 is being evaluated outside the shipping app. Official Sherpa documentation now describes Kotlin/Android support. This is an evaluation candidate; it is not yet an accepted Android engine or an accuracy/performance claim. Qwen3-ASR upstream is Apache-2.0; a final integration needs a resolved runtime/model/license inventory.
- Bundled Silero VAD v6.2.0 GGML model (885,098 bytes, SHA-256 `2aa269b785eeb53a82983a20501ddf7c1d9c48e33ab63a41391ac6c9f7fb6987`) from ggml-org/whisper-vad, MIT. It is used only to select pauses between retained PCM windows; no quiet audio is deleted. Upstream license and provenance are under third_party/silero-vad.

The original variable font sources are retained under `third_party/fonts`. Reproducible static 400/500/600/700 instances are generated with `scripts/prepare_fonts.py` (fontTools) and explicitly mapped to Compose weights. The Manrope variable source defaults to 200, which previously produced extra-light English text even when declared as a normal Font resource. Both font license notices are included in the APK assets.

Resolved development7 release package inventory: 93 external Maven runtime components, each with its exact coordinate, binary SHA256, upstream POM SHA256 and declared/inherited license metadata in `evidence/dev7-resolved-dependency-inventory.json`. All93 binary hashes and license declarations are present. The inventory uses the actual AGP release package model, not all cached versions. Google Play services are covered by Android SDK terms; they are not represented as open-source dependencies. Native vendored/model/font notices remain separate. This is not a completed vulnerability assessment or legal certification.
