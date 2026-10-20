# Runtime dependency and cost review

Reviewed against primary documentation on 20 October 2026. This app does not use a paid speech, language-model, bank-linking or analytics API. Free availability does not mean unlimited quotas, permanent terms or guaranteed accuracy.

| Component | Current choice | Cost boundary and operational requirements |
| --- | --- | --- |
| Speech | Local whisper.cpp / Whisper weights | MIT source/model notices retained. Download, storage, CPU/GPU and battery are supplied by the device. Accurate profile is 574,041,195 bytes; Balanced is 487,601,967 bytes. No cloud inference fallback. |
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
