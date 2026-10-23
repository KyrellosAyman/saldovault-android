# Feature tracking

Open [features_progress.html](../features_progress.html) in the Codex browser panel. It contains the complete required product scope, small tickets, acceptance criteria, dependencies and evidence links. Search and filters are local viewing preferences; they do not change acceptance status.

The single source of dashboard data is the JSON block named `feature-data` inside that HTML file. After a ticket result or blocker changes, update its status, exact build scope, evidence references and `updatedAt` timestamp. Preserve canonical ticket IDs and failed evidence. A scoped historical pass does not establish acceptance on the working build. Keep implementation, verification and external blockers distinct; never mark a ticket verified without evidence satisfying its stated acceptance.

Run `python scripts/check_feature_progress.py` after editing. Browser verification should cover search, filters, expansion, theme, narrow layout and saved-update refresh. The local HTTP preview checks the saved register every 15 seconds while visible; opening the file directly remains usable offline but requires a reload for updates. The preview does not write acceptance changes or upload data.

The dashboard is a tracking companion. Detailed QA tickets, validation notes and release gates remain the canonical test evidence and release requirements. A final release is withheld until all mandatory gates pass.

## Initial validation, 23 October 2026

The register contains 27 features and 107 tickets. The standard-library check validates unique identities, statuses, acceptance text, dependency references, verified-ticket scope/evidence and 50 existing local source/evidence files. The Chromium browser check passes 26 checks covering rendering, exact totals, search, filters, expansion, saved theme/filter preferences, empty state, sidebar navigation, local evidence links, saved-data refresh and filter preservation. No JavaScript errors or remote asset/API requests occurred. Layout checks cover 390/760/1024/1440px widths and 200% text, with dark, light and narrow screenshots inspected.

The first browser attempt found 200% text overflow in the filter row and long links. That failure is retained; wrapping controls and breakable long text fix it without shrinking text. The second attempt passes. These are dashboard checks, not Android feature acceptance. The dashboard was also opened and visually inspected in Codex's in-app browser and marked to remain open.

Evidence: [browser result](evidence/feature-dashboard/browser-result-02.json), [first failure](evidence/feature-dashboard/browser-result-01.json), [browser check](evidence/feature-dashboard/browser-check-02.cjs), [dark](evidence/feature-dashboard/desktop-dark-02.png), [light](evidence/feature-dashboard/desktop-light-02.png), [narrow](evidence/feature-dashboard/narrow-02.png).

Current refresh,23 October2026: QA-08 is verified only for its bounded development20 scope. The register has27features/107tickets,7scoped verified and100unfinished, with54existing local references. Browser check03 passes all26checks against the updated counts, links and saved-data refresh; no remote requests or JavaScript errors. Current images are desktop-dark-03.png,desktop-light-03.png andnarrow-03.png. Signed20 update/recovery and both native Maestro journeys are separately recorded in qa08-snackbar/owner-result-01.json. The preview is a local loopback-only server; it is not an externally hosted service.

Current refresh,23October2026: development20 TEST publication and bounded QA-09A checkpoint acceptance bring the register to9verified/98unfinished, still27features/107tickets. Browser05 passes27checks, including the actual published20 identity/link, search/filters/refresh, all layouts and local references; three current screenshots inspected. Browser04 failed because its new test used a nonexistent identity selector; that harness failure and source are retained. No dashboard product correction was needed. Current HTML hash and exact scope are in browser-result-05.json.
