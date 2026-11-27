# Stage 2 addendum: run16 result, diagnosis and a local-only proposal

Status: local research note. Nothing here is implemented. Production defaults are unchanged (0 lines under app/src/main and core/src/main in 43417348). This run is NOT relabelled a pass. STAGE2-DESIGN-v4.md stays pinned and unedited.

Label for every number below: bundled-fixture voice pipeline on the unminified sibling, synthetic single-voice TTS plus digital silence and stationary noise, STRICT_DIAG. Not real-microphone evidence, not user accuracy.

## 1. Run record
- CI run #16 https://github.com/KyrellosAyman/saldovault-android/actions/runs/45528835126 (commit 43417348, green, 16m20s).
- Matrix matrix-368mtxj4a1fx9, Stage2WindowDiagnosticTest, MediumPhone.arm API 34, launched 04:18 EET. Console https://console.firebase.google.com/project/saldovault-testlab/testlab/histories/bh.65494209e67ac3f2/matrices/6480354351247809015 ; bucket gs://test-lab-yvafq8mm157bm-n0ih7n7f2mvvm/qa-stage2-run16-041737/
- Lineage: run16 libggml-base.so differs from run15 only by the embedded outer-repo commit string (elfdiff.py, elfdiff-output.txt, reviewer replay agrees). Compare future native differences with elfdiff.py; do not presume this cause.
- Infrastructure clean (0 failures, 0 timeouts, A0 pass). Construction clean (deviations=0 on all 21 clips; A3, A6 pass).
- Quality under the predeclared gates: A1, A2, A4 FAIL. A0, A3, A5, A6 PASS. Candidate B (32000/22) is NOT adopted.

## 2. A1, the genuine regression (s2_me1_late_h800)
- The 800 ms hesitation sits between "fifty" and "dollars" (sample 27904).
- PROD (64000 floor) spans it: window0 text "I spent $50 today." -> USD 5000 matched.
- B cuts inside it at 39936: window0 "I spent 50...", window1 "dollars today.", window2 the Arabic entry.
- TranscriptJoiner appends the window texts with a space (it only removes an exact overlap match), giving "I spent 50... dollars today. ..." and the strict single-candidate parse finds no USD amount (reviewer replayed this with the real FinancialParser: B gives [EXPENSE/null/null, EXPENSE/5000/EGP], PROD gives [USD 5000, EGP 5000]).
- This is the A8 mechanism the design predeclared. The gate did its job.
- Structural observation (reviewer, confirmed by the log): B's six gains are cuts at inter-entry gaps before 64000; its one loss is a cut inside an entry at a hesitation of 700 to 800 ms past the 32000 floor. Quiet length alone cannot separate them (crisp700 gap 700 ms is recovered, h800 hesitation 800 ms is lost). More parameter changes cannot fix that.

## 3. A2 and A4, an oracle defect (not a B regression)
- s4_short is the real speech clip ctrl-ar-pure, "دفعت خمسين جنيه النهاردة", a complete entry with an amount. PROD and B both recognize it identically (EGP 5000). The S4 clause "no candidate with an amount, zero extras" cannot hold for it.
- s4_allquiet5s and s4_noiseonly5s are clean in both settings, so the clause held where it was meaningful.
- Future correction (lab only, not now): scope A2-zero and A4 to s4_allquiet5s and s4_noiseonly5s, or pin s4_short's real entry. The run16 log stays as recorded.

## 4. Evidence for a mechanism-aware idea (from the 72 REC lines)
Non-final windows in the English branch (a window followed by another window), by window text ending:
- B: 19 windows. 16 end with a terminal "." (true inter-entry cuts or normal ends). 3 look like a cut in the middle of a phrase: "I spent 50..." (late_h800), "I spent 50" (early_h800), "I spent $40 on gases, shallow this-" (me2_late_h700). All 3 are true intra-entry hesitation cuts.
- PROD: 12 English non-final windows, all end with a terminal ".".
- Arabic windows are not usable for this cue (the Arabic output often has no terminal punctuation).
- Result: 3 of 3 continuation-shaped windows are real hesitation cuts, 0 of 15 true gap windows look continuation-shaped. That is 18 windows, 3 positives, synthetic single voice. It is a pattern, not a measured rate.

## 5. Proposal (research only): continuation re-join
Idea: keep B's earlier cut, but when the window text proves the cut landed inside a phrase, re-recognize the two windows as one audio span instead of joining their texts.

Mechanism:
1. Trigger (all must hold): the cut was a pause cut (not the 128000 hard cut); the window's branch is ENGLISH; its text ends with an ellipsis or a dash, or has no terminal punctuation at all; a next window exists.
2. Action: re-transcribe the audio span from the start of this window to the end of the next window as one slice (at most 128000 samples, and only when that fits). Replace the two window texts with the single merged text. One extra recognition, only when the trigger fires (3 of 18 windows here).
3. Safeguards, so strict currency and multiplicity do not weaken:
   - The parser, normalizer and matcher are not touched. The merged text goes through the same strict path.
   - The merged text replaces both windows' texts (no double counting). Overlap audio is not counted twice.
   - Monotone fallback: parse both the merged text and the separate join with the same strict parser; keep the merged text only if it has at least as many amount-with-currency candidates and none of the separate candidates disappears. Otherwise keep the separate join. So the step cannot lose an entry the separate path had.
   - If the merged span would exceed 128000 samples, or recognition fails or times out, keep the separate join.
   - No change to the language routing or the ambiguity logic: the merged slice uses the same route decision.
4. What it should do on the fixtures (prediction, not a result): late_h800 window0+window1 is 0..72192 samples (window1's audio is 23936 to 72192; 56192 was window2's start, corrected), compared with PROD's 64000 window0, which rendered "I spent $50 today."; so USD 5000 should return. early_h800 would trigger on "I spent 50" and the repeated-amount warning ("50 $50") should disappear. me2_late_h700 would trigger too, but PROD also loses the Arabic entry there, so no gain is expected.

Why this is not another parameter sweep: it adds a mechanism that separates the two silence types by content after recognition, not by the amount of quiet.

## 6. What the evidence does not support
- Whether the re-join actually recovers late_h800: untested. A host replay needs a host whisper build (ggml-base-q5_1.bin and the whisper.cpp sources exist locally; the sandbox has 1 CPU, a build would take a long time). Host output can differ from the arm64 device, so it would be indicative only.
- Trigger precision: 3 positives, 16 negatives, one synthetic voice. Real speech will have more mid-phrase cuts that are not hesitations (for example, ordinary mid-sentence endings), and Whisper may not emit "..." there.
- Arabic and code-switch hesitation: not covered. The cue works only for English windows.
- Cost on a phone: extra recognition time for the merged span (up to roughly 1.65 s per 128000-sample window on the device in run15, so a few seconds worst case). Not measured on the user's device.
- Real-microphone validation is UNRESOLVED and remains the release blocker: real voices, room noise, Egyptian Arabic mixed with English, mid-sentence English-to-Arabic switches.

## 7. Recommendation
Evidence is sufficient to state the mechanism and its safeguards, and insufficient to adopt or even to call it likely to work. The smallest next local step, if wanted: a host-side replay of the two late_h800 / early_h800 spans through whisper.cpp with the same model to see if the merged text restores "$50 today". No matrix, no retune, no production change.


## 8. Host replay, local, one transcription per span (indicative fixture evidence only)
Set-up: whisper.cpp from third_party at repo HEAD 43417348, Release x86_64 build (GGML_NATIVE off, no OpenMP, CPU, flash_attn on), model ggml-base-q5_1.bin sha256 422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898 (identical to the model inside the run16 APK). Harness rep.cpp mirrors the shipped English path (greedy, language "en", no_context, suppress_blank, 1 thread). Audio is the pinned stage2 fixture WAVs sliced at the device window extents, int16/32768. Parse is MultiEntrySpec.parse (real FinancialParser) on the shipped TranscriptJoiner output.
Check that host equals device on the separate windows: late_h800 PROD window0 [0..64000] host " I spent $50 today." (device same); B window0 [0..39936] " I spent 50..." (same); B window1 [23936..72192] " dollars today." (same). early_h800 B window0 [0..32256] " I spent 50", window1 [16256..66048] " $50 today." (same as device). So host reproduced all 5 device window texts.

Merged spans (one transcription each) and strict candidate multisets (kind/minor/currency):
- late_h800, span 0..72192: merged " I spent $50 today." -> [EXPENSE/5000/USD]. Separate join "I spent 50... dollars today." -> [EXPENSE/null/null raw=50]. Recovers USD 5000. Added: EXPENSE/5000/USD (this is the intended recovery, and it is also what a false entry would look like). Lost: the currency-less raw=50 candidate (not a resolved entry).
- early_h800, span 0..66048: merged " I spent $50 today." -> [EXPENSE/5000/USD]. Separate join "I spent 50 $50 today." -> [EXPENSE/5000/USD, EXPENSE/null/null raw=50]. Same resolved entry, the currency-less duplicate disappears. Added: none.
- me2_late_h700, span 0..109760: merged (forced "en") " I spent $40 on gas as shell this morning." -> [EXPENSE/4000/USD]. Separate join -> [EXPENSE/4000/USD]. No difference. The Arabic entry is absent in both (the whole clip is English-forced here; in the device log the next window was routed ENGLISH too). Neutral as predicted.

Consequence for the safeguard definition: the monotone guard must compare RESOLVED candidates only (amount and currency present), as a multiset keyed by kind/minor/currency. Applied to all candidates it would wrongly reject late_h800, because the currency-less raw=50 candidate disappears when the real entry appears. Rule: keep the merged text only if (a) no resolved separate candidate is lost (multiset) and (b) the merged text adds no resolved candidate beyond what the replaced audio can hold; (b) is unguarded in this replay, so any added candidate is reported as a false-entry risk, not as safe because the guard is monotone. In this replay the only added candidate is late_h800's USD 5000, which matches the pinned entry.

Limits: host x86 inference, not arm64 device; three spans, one synthetic voice; the route decision on the merged span was not replayed (merged spans were forced to "en"); the mixed-language next-window case (English hesitation window followed by an Arabic-entry window) is not covered by these fixtures: me2_late_h700's next window contains the Arabic entry but was routed ENGLISH, and the Arabic entry is absent in both texts, so it neither supports nor refutes the fallback. Trigger precision is not shown on real speech. Real-microphone validation remains unresolved and is still the release blocker. No production edit, no remote work, no retune, no adoption.
Files: ~/saldo/run16/hostbuild/ (rep.cpp, rejoin-parse.txt, sp_*.f32 spans).

## 9. Merged-span language probes and router decisions (host, research only)

Same pinned model (ggml-base-q5_1, sha256 422f1ae4...8898), use_gpu=false, flash_attn=true, 1 thread. Calls match detectLanguageAmong: whisper_pcm_to_mel then whisper_lang_auto_detect, probs for ar and en. Decision uses the LanguageRouter.decide rules from LanguageRouter.kt (margin = |ar-en|/(ar+en), ambiguous if margin<0.10 or ar+en<0.10), replicated by hand in Python, not the compiled Kotlin class. x86 host, fixture audio, not arm64 or microphone proof.

| span | ar | en | branch | ambiguous | reason | margin |
|---|---|---|---|---|---|---|
| late_h800 merged 0..72192 | 1.7214e-05 | 0.998491 | ENGLISH | False | clear | 1.0000 |
| early_h800 merged 0..66048 | 3.24901e-05 | 0.998165 | ENGLISH | False | clear | 0.9999 |
| me2_late_h700 merged 0..109760 | 0.0153569 | 0.79457 | ENGLISH | False | clear | 0.9621 |
| late_h800 B w0 (host cross-check) | 0.00498181 | 0.892886 | ENGLISH | False | clear | 0.9889 |

Cross-check: device REC for late_h800 B w0 was ar=0.0048592994, en=0.88914055, ENGLISH. Host gives ar=0.0049818, en=0.8928858, ENGLISH. Same decision, small numeric drift expected across x86 and arm64. The other separate windows were not re-probed (each probe takes about 43 s on this host); the earlier host text equality for all 5 separate windows stands.

Reading: all three merged spans route ENGLISH, clear (not ambiguous). Merging does not change the route in these fixtures, so the merged text above was produced on the same branch production would choose. me2_late_h700 has the lowest English margin but is still clear. Mixed-language next windows were not tested.

### Completion-only gain safeguard (research, NOT implemented, no protection exists in the app)
Proposal: accept a merged re-join only if its RESOLVED candidates (amount and currency both present) are a superset multiset, keyed by kind/minor/currency, of the separate-window resolved candidates, and the only gain is a completion of a candidate that was unresolved. Caveat: matching a heard unresolved amount (for example raw=50) does not by itself prove the currency attachment is correct. "$50" completing "50" is right here, but a merge could attach a currency from the next window to a number that belonged to a different phrase, or turn a spoken amount into a wrong-currency entry. Added candidates are a risk, not safe by monotonicity. The guard would reduce but not remove false-entry risk. Needs real-voice testing before any adoption.

### Remaining concrete validation need
1. Real microphone, real voices (Arabic, English, mixed) on the arm64 device build: trigger precision of the continuation re-join on real hesitations, and false merges across real inter-entry gaps.
2. A mixed-language next window (Arabic following an English fragment), which routes to a different engine than the fragment.
3. Device latency of the extra merged-span transcription.
Release blocker remains real-microphone validation. This replay line is stopped. No production edits, no remote work, no adoption.
