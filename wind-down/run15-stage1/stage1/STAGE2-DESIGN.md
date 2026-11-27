# Stage 2 scenario design and fixed oracles (LOCAL DRAFT, nothing built or run)
Status: design for independent review. No build, push, matrix, adoption or release authorized. Production defaults stay SpeechWindows(64000,15). Candidate B = (32000,22). Evidence class for any result: "bundled-fixture voice pipeline on the unminified sibling, synthetic TTS plus digital silence/synthetic noise", not real microphone, not user accuracy. STRICT_DIAG scorer unchanged.

## 0. Explicit design concern: crisp-ending 700 ms gap
22 quiet frames = 704 ms. A pause of exactly 0.7 s is 11200 samples = 21.875 frames, so the quiet run is at most 21 whole frames (floor(700*16/512)=21) unless VAD also marks a trailing/leading edge frame quiet. B therefore does NOT cut a clean 700 ms gap; the oracle test already shows this (21 < 22). ME1 only passed in run15 because its real inter-entry quiet run on the device VAD was long enough (flags, not nominal gap). Consequences to test, not assume:
 - Sweep nominal gaps 600/650/700/750/800/900 ms, both crisp-ending speech (hard offset, TTS) and softened tails, to find the nominal gap at which B starts cutting on the real VAD. Report the observed quiet-run length in frames per gap, from the VAD flag trace, next to the cut/no-cut result.
 - Expected: gaps up to ~700 ms stay in one window (the shipped-rule behaviour, i.e. two entries in one recognition window, the ME1 PROD failure mode). B is not a fix for gaps under ~0.75 s. Do not claim otherwise. Any threshold change (21) is out of scope and would need its own predeclared rule, because 21 also cuts mid-sentence hesitations.

## 1. Fixtures (all synthetic, generated before the run; sha256 logged)
Base entries from existing ME1/ME2/ME3 specs (unchanged MultiEntrySpec). New variants only change audio between entries:
 S1 gap sweep: ME1 and ME2 with inter-entry digital silence 600/700/800/1000 ms. (8 clips)
 S2 hesitation: ME1 entry 1 with a 400/600/900 ms silence INSIDE entry 1 between currency word and amount, ahead of the entry gap of 1000 ms. Question: does B split an entry and lose the currency or the amount.
 S3 noise: ME1 and ME2 plus pink noise at SNR 20/10/5 dB across the whole clip including the gap (fixed seed), gap 1000 ms. Includes a noise-only 3 s lead-in.
 S4 edges: all-quiet 5 s; noise-only 5 s; speech shorter than 32000 samples; speech of one entry only.
 S5 forced cut: continuous speech >128000 samples with NO quiet run of 22 frames (concatenate entries with <=400 ms gaps, ~10 s). Must show the 128000 hard cut actually fires in the real VAD flags (log window start/new samples), unlike ME3 in run15.
 S6 regression: the 20 single-entry fixtures and ME1/ME2/ME3 at original gaps, PROD vs B.
Settings per clip: PROD (64000,15) control and B (32000,22). C is dropped (failed ME2). One clean VAD-reset build (b53296c7 lineage plus Stage 1 logging), unchanged production code.

## 2. Fixed oracles (predeclared, per setting)
Primary (entry survival, currency, false duplication):
 O1 entry survival: each expected entry matched by ONE parser candidate with kind+minor+currency (strict matcher unchanged).
 O2 currency: no candidate with wrong currency for an expected amount; no invented currency.
 O3 extras: 0 extra candidates (false duplication) in every clip.
 O4 conservation: windows cover the input, each next start = prev end - 16000, hard cut exactly 128000 when forced (S5), asserted from logged start/new/ov.
Acceptance for B vs PROD (B must not be worse anywhere):
 A1 no clip where PROD matches an entry B loses (S2, S3, S6 included).
 A2 extras(B) = 0 and extras(B) <= extras(PROD).
 A3 S5: hard cut observed at 128000 with conserved slices and no lost entry.
 A4 S4: no recognition crash; all-quiet/noise-only produce zero windows or zero candidates, no invented entry.
 A5 low-mass windows (ar+en<0.10) under B <= PROD + 1 per clip set.
Reported but NOT gating: S1 gap at which B starts to help (expected >= 750 ms), S2 splits (a split that loses an entry is a B FAIL under A1; a split that keeps both parts is a PASS), S3 SNR at which either setting degrades (PROD degradation alone is not a B pass).
Any A-clause failure means B is not adopted; no threshold retune within the same run; no retry of a failed matrix.

## 3. Cost and gates (not requested yet)
Roughly 40 clips x 2 settings of recognition. Previous run15 segmentation took ~4 tests in one virtual matrix. Needs: main's explicit go, GitHub net-cost/Actions $0 guard before push, Firebase billing disabled and Spark virtual quota check (7 of 10 used today) before the matrix, throwaway lab key. Compile of the edited androidTest files is unverified until CI.

## 4. Local preparation I can do now without any remote step
 - JVM frame-flag generators for the S1/S2/S5 shapes with oracle cut positions (already have pieces in SpeechWindowsCandidateBTest).
 - Host x86 VAD (/tmp/wbuild, vad-host) on locally generated WAVs for S1/S3 to predict the quiet-run length per nominal gap and per SNR, so the oracle for S1 is checked against the real Silero before spending quota. Needs synthetic audio; TTS clips from run15 exist in ~/saldo/run15 (fixtures), noise and silence are generated by script.
