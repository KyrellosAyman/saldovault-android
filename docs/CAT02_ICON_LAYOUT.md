# CAT-02A: Category emoji layout

Status: bounded ledger emoji fix accepted on green01; parent CAT-02 remains under review.

Food emoji appears cropped in native ledger screenshots. The ledger supplies a fixed24dp modifier to the shared CategoryIcon, whose fallback text uses24sp and the inherited body line height. The cause remains unverified.

Acceptance for this small ticket:

1. Render the real EntryCard and shared CategoryIcon on the dedicated debug emulator with synthetic in-memory account/category/entry data. Do not write ledger fixtures or change stored appearance settings. Check the app fingerprint before and after.
2. Compare the ledger emoji with the same unconstrained emoji in English/Arabic, dark/light, at100%,140% and200% text. Use explicit Compose density/font-scale fixtures, production fonts/palettes/RTL and actual native screenshots. Record all12 modes before asserting the aggregate, so a first failure does not hide other measurements.
3. Require one line, no height overflow and actual line bounds within the measured text. Retain paragraph overflow flags as diagnostics: the corrected baseline reports498px available paragraph width for a39px reference whose actual line fits, which is not glyph clipping. Inspect original pixels as well; text metrics alone do not establish glyph completeness. Keep vector icons compact and preserve normal Android font scaling.
4. If clipping is confirmed, fix the smallest shared/caller layout constraint, retain the failing baseline, rerun the same contracts and appropriate native ledger/navigation/Maestro checks. No font-size reduction, disabled scaling, model, download, service, schema or signer change.

This is component and selected-journey acceptance, not the full screen/TalkBack/font matrix or arbitrary custom-image/emoji acceptance. Parent CAT-02 remains open.


Earlier implementation checkpoint: corrected baseline red04 completes0/1 in51.830s. All12 ledger lines exceed the fixed32x32px box; all12 reference controls fit actual line bounds, and all28dp vector checks pass. Earlier JUnit setup refusal and overbroad paragraph-width oracle failures remain retained separately. Startup-ready capture is used. The candidate removes only the ledger caller constraint; no shared font size, line height, font family or scaling changes. At that checkpoint the build/native/selected-journey acceptance was pending; completed current results follow below.


## CAT-02A ledger emoji clipping,24 October2026

The one-line fix removes EntryCard's fixed24dp category icon constraint. Emoji keeps its existing font and Android scaling; vectors/images use the shared28dp size. Corrected baseline0/1 in51.830s identifies12 clipped ledger modes and12 fitting references. Current focused1/1 in51.213s passes all24 actual-line checks at100/140/200% in EN/AR dark/light and preserves the full application fingerprint. Selected realUI5/5 in233.172s passes category save, correction/tags, centered navigation, account rows and four-mode keyboard checks. Those passes do not explain or close historical intermittent failures. Original setup/readiness/paragraph-width verifier failures remain retained.

The new real ledger Maestro journey passes1/1 in120s. It explicitly selects English/dark before the first capture and ends in the same appearance, at verified normal systemfont/TalkBackoff. All16 current originals inspected:12 component fixtures and4 actualledger images. Component density fixtures are not a full Android system-font/screen matrix; actualnormaltheme bars are checked in Maestro images. Warm preflight/nullrootread refusal retained; no data reset.

Fullbuild2m27s executes28 app JVM/reuses142 unchangedcore reports; lint0errors24warnings, debug/test/R8compile. UnsignedARM137726125bytes SHA2560083ba214751e8084209143698672d7fd16614c3f26c4e120a554826e6e7c759; x86138910524bytes SHA256ebe9be8bc93a68f2b882fede92b9f583867dea3e91d21d55683a003c4b3b2f19. Freshpackage/11ELF-perABI/ZIP16KB/debugcertificate/installedhashes pass;37native/non-dexoptassets perABI unchanged. Internaldebug exceeds150MB. Independent source review no scopedP1/P2. See CAT02_ICON_LAYOUT.md and evidence/cat02-icons/acceptance-01.json. ParentCAT-02 remains review for customimage/import/recovery/fullmatrix; other original UX/performance, CLEAN/JOB/SEC, speech/hardware/liveGoogle/owner-signed21/minifiedARM/update/recovery gates remain open. No newpublishedidentity/finalrelease.
