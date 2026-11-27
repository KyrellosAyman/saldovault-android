# Stage 2 design v2 + construction proof (LOCAL ONLY, nothing built on device, no recognition run)
Replaces STAGE2-DESIGN.md. Production stays SpeechWindows(64000,15). B = (32000,22). PROD = control. C dropped.
Evidence class of everything below: HOST Silero flag traces + SpeechWindows cut rule on synthetic audio. It is NOT recognition, NOT noise robustness of the recognisers, NOT real microphone evidence. Recognition expectations are stated separately in section 6 and are untested.

## 1. Pinned lineage (PINNED-LINEAGE.txt has sha256s)
Repo acb447a0 (Stage 1 + D1 on b53296c7). VAD = whisper.cpp build in /tmp/wbuild from third_party at that repo, plus whisper_vad_reset_state after init (same as vadOpen in 5ad935e8), model ggml-silero-v6.2.0.bin. Flag = prob >= 0.5. Sanity: host ME1 fixture-shape = 130/175 speech flags, equal to device run15. Fixtures: bundled codeswitch WAVs, unmodified.
Caveat: host==device was shown bit-identical on run15 VAD-only ME1 except 1 flag (frame 6, outside any gap). Device flags on new constructions are NOT yet verified.

## 2. S1 gap sweep (reconciled count)
Two constructions, ME1=(ctrl-en-pure,ctrl-ar-pure), ME2=(us-en-1,ctrl-ar-pure):
- crisp: both clips trimmed to the VAD-flagged span (first flagged frame start .. last flagged frame end), then digital silence g. g in {600,650,700,750,800,1000}. 6 x 2 = 12 clips.
- fixture-shape (run15 shape, untrimmed clips): g in {700,1000}. 2 x 2 = 4 clips.
Total 16 clips (earlier draft said 8; the first prep script ran 9 gaps, superseded).
OBSERVED quiet run at the entry gap (frames) and B/PROD cuts (identical for ME1 and ME2 in crisp mode):
 crisp g=600: 19 frames, B no cut. g=650: 20, no cut. g=700: 22, B cuts at 49664. g=750: 23, g=800: 25, g=1000: 31, B cuts at 49664. PROD never cuts at any crisp gap (floor 64000 not reached before quiet ends; no cut at all, whole recording is one window).
 fixture g=700: ME1 34 frames / ME2 39 frames, B cuts 53248 / 54784; g=1000: 44 / 48, B cuts same, PROD cuts at 64000 (inside the second entry).
Meaning for the 700 ms concern: a crisp 700 ms gap gives exactly 22 quiet frames = the B threshold, zero margin (g=650 gives 20 and is not cut). The untrimmed fixtures reach 34-39 frames only because the TTS clips carry about 4000-5800 samples of tail silence plus VAD tail. Real speech endings are not known; B's behaviour at ~0.7 s is on the knife edge and there is no margin to claim. Gaps up to 650 ms crisp stay in one window under both settings.

## 3. S2 hesitation, pinned insertion points (envelope-based, not forced alignment)
Silence h is spliced into entry 1 at a pinned absolute sample of the unmodified fixture; entry gap 1000 ms follows. No noise in S2 (hesitation-under-noise is explicitly OUT of scope).
Early pin (min 32 ms-frame RMS in 30-70% of VAD speech span): ME1 ctrl-en-pure sample 19712 (rms 15 vs speech median 1002, a real gap); ME2 us-en-1 sample 28416 (rms 1475 vs 3201, NOT a word gap, a mid-word splice).
Late pin (60-90% of span, after the 32000 floor): ME1 sample 27904 (rms 70, near gap); ME2 sample 36608 (rms 243).
h in {400,600,700,800,900} early, {600,700,800,900} late. 2x(5+4)=18 clips.
OBSERVED, early pin: the 32000-sample floor protects an early hesitation. ME1 h=700 has 23 quiet frames but no split (floor not reached when the run ends); h=800/900 split entry 1 at 32256 (floor). ME2 h=800/900 split at 40448; h<=700 no split.
OBSERVED, late pin: quiet frames = about h/32 minus 2-3. ME1 h=800/900 splits entry 1 at 39936; h<=700 no split (700 -> 21 frames). ME2 h=700 splits at 48128 (22 frames), h=800/900 also; h=600 no split.
PROD: never splits entry 1 in any of the 18 clips. So B splits a 700-800 ms hesitation inside an entry and PROD does not; whether a split loses the currency or amount is a recognition question (section 6).

## 4. S3 noise (defined)
Pink noise (1/f amplitude spectrum), numpy default_rng seed 7, one draw over the whole clip. SNR = 20log10(speechRMS / noiseSTD) where speechRMS = RMS over the VAD-flagged 512-frames of the CLEAN composite (not whole-clip RMS, so gaps do not inflate SNR). Uniform noise extent: the same gain over the entire clip including a 3 s digital-silence lead-in, both entries and the 1000 ms gap. ME1: speechRMS 3890, ME2: 4386. SNR 20/10/5 dB; achieved SNR verified 20.00/10.00/5.00. 6 noisy clips plus 2 clean references. No hesitation in S3.
OBSERVED: speech flags ME1 133 clean, 131/122/119 at 20/10/5 dB; ME2 136, 131/126/124. Gap quiet run stays 44-53 frames (ME1 44,44,45; ME2 49,52,53). Both PROD and B cut once, in the gap, in every noisy and clean clip (PROD 96768-98816, B 100352-102912). Pink noise at 5 dB did not create false speech flags in the gap. Limitation: stationary synthetic noise, no babble or transients.

## 5. S5 forced hard cut, proven on host flags (D2)
Construction: 6 bundled clips, each trimmed to its VAD-flagged span, joined with ZERO gap: us-en-1, ctrl-en-pure, ctrl-ar-pure, eg-ar-en-1, us-en-2, ctrl-en-pure. 463 frames (237,056 samples), 457 speech flags.
PROOF from the host flag trace: the longest interior quiet run is 2 frames (the 15-frame PROD and 22-frame B thresholds are never approached). SpeechWindows replay: PROD cuts [(0,128000,hard)], B cuts [(0,128000,hard)], identical, with the remaining 109,056 samples uncut (finish() tail). 7-10 clip variants give consecutive hard cuts at 128000, 256000, 384000 for both settings.
The earlier draft (fixture clips plus 300 ms gaps) did NOT work: fixture quiet tails give 22-24 quiet frames at the joins and both settings cut on pauses (PROD at 102400, B at 54784). That construction is withdrawn.
Gate rule for the device run: the logged WINDOW lines must show window 0 start=0 new=128000 for both PROD and B, and the next window starting at 112000 including 16000 overlap. Absent that, S5 is invalid, not a pass.

## 6. Recognition expectations (UNTESTED, not part of this evidence)
- Entry survival at S1: any cut falls in the gap (crisp) so both entries should be recognisable separately; with no cut (g<=650) both entries share a window, the ME1 PROD failure mode (EN window eats the Arabic entry).
- S2: a B split inside entry 1 may separate currency word from amount; PROD does not split. This is the main way B can be worse than PROD, so A1 stays gating.
- S3: only VAD/cut evidence exists. Recogniser degradation at 10/5 dB is unknown.
- S5: transcription of 128000-sample windows containing mixed Arabic/English in one window is untested for entry survival.

## 7. Revised fixed oracles
O1-O4 and A1-A5 from v1 unchanged. Additions:
 A6 S5 validity: first window new=128000 for PROD and B from device WINDOW lines; else S5 void.
 A7 S1: report cut/no-cut per gap with logged device quiet-run frames; gating only if B loses an entry PROD keeps.
 A8 S2: a B split that loses an entry or currency PROD keeps is a B FAIL (via A1).
Out of scope: hesitation under noise, thresholds of 21 or other retunes, real microphone, other noise types.

## 8. Size and budget  [SUPERSEDED: the exploratory sizing below (about 70 clips, then 23, then about 35) is replaced by the fixed 21-clip subset in section 10; the grounded runtime estimate there is about 73 windows, about 3 minutes]
Clips: S1 16, S2 18, S3 6 (+2 clean), S4 6, S5 1, S6 regression 23 (20 single fixtures + ME1/2/3). About 70 clips x 2 settings of recognition per virtual matrix is far larger than run15 (4 tests). Proposal: gate-priority subset (S1 crisp g=650/700/750, S2 late h=600/700/800 both MEs, S3 20/5 dB, S4 all, S5, S6) about 35 clips, and ask for a go only after review. One attempt, no retry; needs main's go, GitHub guard, Firebase billing/quota check (7 of 10 virtual used).

## 9. CORRECTION to the 700 ms framing (supersedes the earlier whole-frame reasoning in section 0 of v1)
Whole-frame arithmetic (0.7 s = 21.875 frames, so 21 full quiet frames) did not bound partial-frame VAD flags: the edge phase of the last speech flag and the first quiet frame can add 0 to 2 frames. Observed on the host for the crisp construction: 650 ms gives 20 quiet frames (B does not cut), 700 ms gives exactly 22 (B cuts with zero margin), 750 ms gives 23. So the crisp 700 ms boundary is observed to sit exactly at B's 22-frame threshold. It is not a margin guarantee, it will move with tail voicing and room noise on real voice, and it is untested on device.

## 10. Implemented lab class (local only)
Stage2WindowDiagnosticTest + Stage2Spec + 16 generated WAVs (assets/voice/stage2, sha256 pinned). 21 clips x 2 settings = S1 4, S2 5, S3 3, S4 3, S5 1, S6 5 (ME1, ME2, ME3, ctrl-en-pure, eg-ar-en-1). c02 compares device flags/cuts with the host prediction and logs CONSTRUCTION_DEVIATION; S5 is void and fails the run unless window 0 is new=128000/ov 0 and window 1 starts at 112000 for both settings. c03 recognises every window and logs STAGE2_REC/CASE/MATCH, then STAGE2_GATE A1..A6.

## 11. Amendment D1-D3 (commit after cad06007, lab only)
D1 gates are enforcing: every failed clause A0..A6 is recorded as QUALITY_GATE_FAIL and c99 fails the harness, with infrastructure failures reported separately in the same message. A green run now means all predeclared gates passed. A0 (every clip measured under both settings) was added so a skipped clip cannot pass silently.
D2 A1 compares matched-entry multiplicities per label (S5 has two identical "fifty dollars" entries); a repeated entry lost by B is reported as PROD matched more than B. JVM check of the extracted function: PROD {a:2} vs B {a:1} gives lost {a:1}, which the old label-set test missed.
D3 A4 counts recognition failures (exception, timeout, budget) on S4 windows. A null transcript with no failure is permitted; a failure is not.
Fixtures and Stage2Spec are unchanged and pinned.
