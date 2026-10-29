# Savings goals and balance history design

29 October 2026: the goal-card presentation has scoped acceptance on the
compact debug emulator. Target, allocated existing savings and remaining
allocation now have explicit labels. Active backed goals distinguish Partial
from Completed. Funding loss, and supported imports without a linked account,
show Review funding. Archived goals retain their historical amounts. Budget
behavior, allocation validation and ledger writes are unchanged.

The original baseline passed at both font sizes. Its missing-label red check
and the later accountless-completion red check remain failed native results.
The corrected presentation passes 36 copied cases at each font size across
English/Arabic and dark/light: 192 exact labels, 712 complete text-paint checks
and 784 original screenshots. Independent review inspected all 87 unique pixel
hashes through mapped contact sheets and selected native originals. Four full
SQL wallet readbacks, all 299 source/artifact bindings and the original device
settings match. Eleven focused capacity/history JVM regressions also pass.

See [presentation acceptance04](evidence/compact-native/f18-goal-presentation-acceptance04.json)
and [independent runtime review](evidence/compact-native/f18-goal-cards-runtime-review01.json).
Build03 took 4m05s; lint reports zero errors and 21 warnings. Its debug APK is
180,549,317 bytes and does not qualify the consumer size gate.

UX-F18 remains active. Actual Save/edit/cancel/archive/restore, balance-history
controls and missing-rate gaps, true process-cold readback, copied extreme
history values and actual TalkBack/keyboard journeys still need their own
qualification. The prepared actual-journey producer has source reviews only.
The earlier [goal focus finding](UX01_GOAL_FOCUS.md) remains open. The real-user
study and independent release gates retain their existing status.
