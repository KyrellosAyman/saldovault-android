# Development 35 candidate

- Automatic voice recognition first evaluates the multilingual decoder, preserving mixed Arabic/Latin output when present. Explicit language modes retain their dedicated recognition path. Actual code-switch accuracy needs the held-out audio benchmark and Samsung acceptance.
- Grocery vocabulary respects existing categories and Food child categories, with a Food creation suggestion when no suitable category exists. Drafts still require confirmation.
- The microphone saves encrypted windows and a separate worker previews completed windows while recording. Automatic saved-audio review reuses completed preview decoding. Forced-language review decodes original audio.
- Native C++ recognition remains in place. The dashboard caches valuation, and transaction rows cache account and category lookup while presenting category, account, date and amount in a calmer layout.
- Version code 35 retains the existing app package and V2 signing identity. A signed release requires successful build, test and certificate checks. No test or release result is asserted by this design note.

