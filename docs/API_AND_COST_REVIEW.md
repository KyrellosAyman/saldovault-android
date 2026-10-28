# Runtime dependency and cost review

## FX provider recheck, 28 October 2026

The [official Open Access documentation](https://www.exchangerate-api.com/docs/free)
still permits personal/commercial conversion and local caching, requires a linked
attribution on pages using its rates, updates daily and forbids feed
redistribution. It suggests daily requests, documents HTTP429 and a twenty-minute
rate-limit recovery, and supplies the next publication timestamp. The keyless
endpoint is distinct from its account-based free and paid plans; this app uses
only the keyless endpoint. No numerical unlimited quota or availability guarantee
is inferred.

The [fallback maintainer](https://github.com/fawazahmed0/exchange-api) describes
daily, keyless rates, no rate limits and a CC0 license. Its complete USD snapshot
is used independently when the primary fails validation or transport. Those are
the maintainer's current claims, not an app guarantee. No rate feed is exported
by the app. Tests use invented quotes; live acceptance records only provider and
timestamps, without publishing the raw response.

The FX-05 implementation and acceptance are recorded in
[F15_MULTI_CURRENCY.md](F15_MULTI_CURRENCY.md). Native account amounts and actual
bank settlement/fees remain separate from these reference valuations.

The live 28 October check found jsDelivr's `latest` alias dated27October at
12:21UTC, with a twelve-hour shared cache and a seven-day public cache header.
It exceeded the existing36-hour stale grace. The maintainer's documented free
Cloudflare mirror and the explicitly dated jsDelivr package both returned
28October. The app now uses the maintainer's `latest.currency-api.pages.dev`
mirror as its sole secondary source, preserving the two-request bound and
complete-snapshot policy. This is the same CC0 provider, without a new paid
failover, key, account or raw-feed export. Source:
[maintainer URL formats and mirror](https://github.com/fawazahmed0/exchange-api#additional-fallback-url-on-cloudflare).

Reviewed against primary documentation on 20 October 2026. This app does not use a paid speech, language-model, bank-linking or analytics API. Free availability does not mean unlimited quotas, permanent terms or guaranteed accuracy.

| Component | Current choice | Cost boundary and operational requirements |
| --- | --- | --- |
| Speech | Local whisper.cpp / Whisper weights | MIT source/model notices retained. Development14 bundles59,707,625-byte multilingual Base Q5_1 directly in the APK; no runtime model download or cloud fallback. CPU/GPU, working memory and battery are supplied by the device. Experimental Arabic/code-switch errors require draft review; no perfect accuracy or low-end speed guarantee. |
| Semantic extraction | Local bilingual rules, number words, category aliases and corrections | No service fee. General semantic understanding is incomplete; uncertain results require review. |
| Current reference FX | ExchangeRate-API Open Access, cached; Fawaz currency-api fallback | Open endpoint has no key, updates once daily, requires a provider link, is rate limited and prohibits redistributing its data as a service. Daily automatic reference valuation is implemented; bank execution rates can differ. |
| Drive | Google Drive v3, drive.file scope | Standard API use is currently available at no additional charge within applicable quotas. Google documents planned over-quota charging later in 2026. Stored copies consume the user's Drive storage. No paid plan is activated by this app. |
| Local database / encryption | SQLCipher Android Community, Room, Android Keystore, AES-GCM | Community/open-source dependencies; no commercial SQLCipher package, trial license or key service. |
| SMS | Android READ_SMS / RECEIVE_SMS | No send/write permissions or SMS service fee. Google Play lists SMS money management as an exception subject to review/approval; distribution approval is not established by successful local permission tests. |

Primary references:

- https://www.exchangerate-api.com/docs/free
- https://developers.google.com/workspace/drive/api/guides/limits
- https://developers.google.com/workspace/drive/api/guides/api-specific-auth
- https://support.google.com/googleplay/android-developer/answer/10208820
- https://github.com/ggml-org/whisper.cpp/tree/v1.9.5
- https://github.com/openai/whisper/blob/main/LICENSE
- https://github.com/fawazahmed0/exchange-api

Daily public FX is sufficient for automatic current-value totals at the provider's cadence. It is not an intraday price feed. Credentials and financial records are never sent to these FX/model download endpoints. Drive receives the encrypted backup only after account authorization.

## 21 October implementation review

Resumable Drive requests, Range/308 acknowledgement, complete nextPageToken listing and private appProperties follow the official Drive documentation:
- https://developers.google.com/workspace/drive/api/guides/manage-uploads
- https://developers.google.com/workspace/drive/api/reference/rest/v3/files/list
- https://developers.google.com/workspace/drive/api/guides/properties

Lucide provides an ISC-licensed icon source; 45 pinned 0.468.0 icons are bundled with notices. No icon service or paid icon API is called: https://lucide.dev/license

Speech evaluation now includes Sherpa-ONNX 1.13.8 / Qwen3-ASR 0.6B int8 as a candidate. The Sherpa maintainers document converted ONNX weights, Kotlin and Android support. The model is approximately 940 MB across frontend, encoder, decoder and tokenizer. This removes an earlier uncertainty about the existence of an Android route, but it does not establish code-switch accuracy or phone latency. Host and Android results must be measured separately before changing the production default:
- https://k2-fsa.github.io/sherpa/onnx/qwen3-asr/index.html
- https://k2-fsa.github.io/sherpa/onnx/qwen3-asr/pretrained.html
- https://github.com/QwenLM/Qwen3-ASR (Apache-2.0)

The completed host comparison recovered the previously omitted English transition using Qwen3-ASR 0.6B int8. The same three Arabic samples produced 14/51 normalized word edits versus Whisper Turbo's earlier 3/51, with a changed number. Qwen decoded the 11–13 second samples in roughly 2.8–3.5 host seconds; this is not phone latency. The mixed window also produced an incorrect English rendering of Arabic. This candidate is not promoted to the app default. Evidence: qwen-host-smoke.json and qwen-model-provenance.json. Neither tiny development set is a held-out financial acceptance set.

Android's own on-device SpeechRecognizer is a possible future low-latency route on newer phones. The platform exposes on-device availability, capability queries, segmented audio-source sessions and language-switch extras. Provider support must be checked: an unsupported external-audio extra can cause the provider to open its own microphone, so it must not be enabled blindly beside this app's recorder. It is not implemented or claimed supported in SaldoVault, and the network-capable generic SpeechRecognizer must not be used as an undeclared fallback. A real-device capability/quality test is required before selecting this route.
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developer.android.com/reference/android/speech/RecognizerIntent

### SMS distribution check — 21 October 2026

Android classifies READ_SMS as hard restricted: the installer must allowlist it before a runtime grant can succeed. A successful debug-ADB permission test does not prove a browser-installed APK will obtain it on a Samsung phone. Google's current Play policy explicitly lists SMS-based money management as an exception subject to declaration and review; this is not automatic approval. Play Protect also documents Internet-sideload blocking for SMS-sensitive APKs in select markets. Validate the owner's actual distribution path and phone without weakening its protections; manual text/voice/CSV flows remain usable without SMS. A paid Play developer registration is not silently activated or represented as free.

Sources: https://developer.android.com/reference/android/Manifest.permission#READ_SMS ; https://source.android.com/docs/core/permissions/runtime_perms ; https://support.google.com/googleplay/android-developer/answer/10208820 ; https://developers.google.com/android/play-protect/warning-dev-guidance .

### Current primary-source recheck — 21 October 2026

Google's current Drive limits apply the new quota model to projects created from1May2026. It lists a1TB daily project egress limit and a400million-unit daily billing threshold; below the threshold there is no extra charge. Future billing details still require at least90days' notice. This remains quota-bound free use, not an unlimited or permanent zero-cost guarantee. No billing account or paid storage plan has been activated. Source: https://developers.google.com/workspace/drive/api/guides/limits .

The FX provider still documents a keyless, rate-limited daily open endpoint with caching allowed and attribution required. The app retains its provider link and cached reference-rate design; it does not expose a redistribution service. Source: https://www.exchangerate-api.com/docs/free .


### Primary-source recheck —22 October2026

Rechecked the official Drive limits and ExchangeRate-API Open Access documentation. Drive standard API use remains available at no additional cost below the documented thresholds; this does not require purchasing a paid speech/API service or storage subscription. Native OAuth still needs an owner-controlled Cloud project, consent setup and the exact Android package/certificate registration. No billing account, paid quota increase or storage plan was activated. Every user authorizes their own Drive account; encrypted backup files consume that user’s available Drive storage. The app-marked folder and readable encrypted portable backup format are independent of billing. Current Drive quotas/threshold notices and daily cached FX attribution remain as stated above. Sources: https://developers.google.com/workspace/drive/api/guides/limits ; https://www.exchangerate-api.com/docs/free .

### FX cache policy check, 24 October 2026

The fallback maintainer describes daily updated rates with dated snapshots. The app parses that date as UTC midnight and now uses effective time plus 24 hours as its refresh deadline when no explicit provider deadline exists. This is a local cache policy, not a promise of exact publication time. An explicit primary-provider deadline takes precedence. Existing stale-warning grace remains separate. The primary Open Access endpoint permits caching, requires attribution and is rate limited. No key, billing activation or paid service was added. Sources: https://github.com/fawazahmed0/exchange-api ; https://www.exchangerate-api.com/docs/free .
