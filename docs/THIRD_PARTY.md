# Third-party source and runtime choices

- whisper.cpp v1.9.5, source vendored from the official ggml-org release tag. MIT, including bundled ggml notices under third_party/whisper.cpp.
- Whisper multilingual base GGML model: 147,951,465 bytes; SHA-256 `60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe`. Optional local download validated before activation. Official ggerganov/whisper.cpp model manifest; Whisper MIT license.
- SQLCipher Android Community 4.19.1, exact Maven dependency. BSD-style terms; no commercial or trial binaries.
- Kotlin 2.2.20, Android Gradle Plugin 8.13.0, Compose BOM 2025.10.01 and Room 2.8.3 are pinned rather than dynamically upgraded.
- Google Identity Services authorization uses drive.file only. OAuth app/client registration and signing-certificate association must be completed before a live Drive test.
- Public reference FX uses ExchangeRate-API Open Access with attribution and caching; fallback uses Fawaz exchange-api. Reference rates are not actual bank settlement prices.
- Manrope and Noto Sans Arabic use the bundled SIL Open Font License notices.

Before release, generate the resolved dependency/license inventory and confirm native 16 KB compatibility and all model redistribution notices. A dependency being free does not establish device accuracy or performance.
