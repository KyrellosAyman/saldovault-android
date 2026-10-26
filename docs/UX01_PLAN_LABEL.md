# UX-E14: compact goal allocation label

The goal allocation field now says “Allocated savings” / “مدخرات مخصصة”, retaining the currency. Only those two visible strings change. Bundled fonts, text size, font scaling, values, save callbacks, SavingsPlans and repository code are unchanged.

Baseline171 on product160/test170 measures two complete lines in all four200% language/theme modes:106px English and120px Arabic. Candidate173/test172 measures one complete line:53px English and67px Arabic. Normal-font labels also fit one complete line. The native probe method is unchanged between baseline and candidate.

Enlarged native174 passes1/1 in51.557s. Normal175 completes0/1 in48.128s with `uncancelled requests present` during the final Arabic/light keyboard transition, after four complete label measurements and three keyboard captures. This failure is retained. The exact unchanged normal repeat178 passes1/1 in49.136s;this does not resolve the intermittent cause. Continue its diagnosis in UX-01 before broad acceptance.

Actual-app Maestro176 normal and177200% each pass1/1 in87/88s, editing the exact12.34 allocation and cancelling in English/dark and Arabic/light. No valid goal Save is attempted. Native whole-wallet fingerprints and original appearance rows restore. Twenty selected current label/keyboard originals are inspected of28 retained;the other eight mode frames are not claimed as reviewed. Separate failed175 has seven inspected of11 retained;baseline171 has four label originals inspected of12.

Full173 builds in151s:46 app JVM cases executed,155 unchanged core reports reused,zero failures/errors/skips. Lint has zero errors and13 warnings;debug,test and R8 compile. Unsigned consumer ARM137775277B/x86138959676B,37 unchanged bundled/native inputs per ABI,11 ELF libraries per ABI with16KB alignment,and ZIP16KB checks pass. Postflight179 binds installed/source hashes,font1.0,all four optional permissions denied,offline state and scoped crash/exit observations. The old138-byte keystore2 buffer is unchanged;it does not negate native175's caught exception.

The measured label change is accepted in this bounded scope. Whole goals/UX-01,intermittent scrolling,historical capture causes,TalkBack/keyboard navigation,ARM/minified runtime,speech,live Google,signed update/recovery and final release remain open. No owner-signed development25,tag or release is created;published TEST24 is unchanged.

Evidence: [acceptance](evidence/ux01-editors/goal-label-acceptance180.json),[build identities](evidence/ux01-editors/goal-label-pins-build173.json),[visual review](evidence/ux01-editors/goal-label-visual180.json),[failed native175](evidence/ux01-editors/native-goal-label-normal175.json).
