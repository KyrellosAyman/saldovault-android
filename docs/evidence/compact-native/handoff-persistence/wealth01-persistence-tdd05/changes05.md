# SPEC04 invalid-units correction

Status: PRIVATE, SOURCE ONLY, UNCOMPILED, UNEXECUTED. The API, payload and verification contracts retained in tdd04 remain unchanged.

The only test-source changes are four `.put("unitLabel","units")` additions in g15's invalid-unit mutations: units `0`, `1e2`,31-digit precision and scale21. Each now has a valid paired label, allowing the positivity, notation, precision or scale rule to determine refusal. The null basis/units/label baseline remains for required-null omission controls. Every other source byte, including all18 method IDs and the predecessor's candidate04 comment, is preserved intentionally.

The complete53-file tdd04 bundle is retained under `preimages/tdd04`. The sealed SPEC04 proof is retained separately under `preimages/spec04` and bound by the freeze receipt. `verify-candidate05.py` requires the new test bytes to equal the prior bytes after exactly the four literal substitutions, proves the inverse recovers04 exactly, compares all18 original method IDs and requires only g15's body to change. It rehashes every retained04/SPEC04 file and compares all17 retained current-source bindings with Root, including accepted BUILD20 reader pins. The generated patch and member hashes make the bounded change directly reviewable.

Skipped: all other source edits, owner implementation, suites/stubs, Root metadata, Gradle, SDK, Git and runtime claims. Risk: this is source-only evidence; compilation and native qualification remain pending.
