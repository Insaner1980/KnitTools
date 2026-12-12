# KnitTools closed testing: app fix implementation plan

Prepared on 4 December 2026 for implementation in `C:\Dev\KnitTools`. Start with step 1 and work through the six steps in order. The initial review checked the source code, existing test cases and selected original Pixel 9 images. Implementation and runtime verification are still pending.

The [original screenshot review](<KnitTools Screenshot Review 2026-12-04 - Closed Testing Fix List.md>) supplies the numbered findings. The [Pixel gallery](screenshots/pixel-9-julkaisukuvat-2026-12-02/index.html) supplies the visual evidence. Use the decisions below where they differ from the review. Read the current project instructions and recheck each affected path before editing. The owner wants the app fixes first. Store screenshot retakes, capture-device demo data and marketing assets belong to a later task.

## 1. Show signed changes in session recovery and clarify historical counts

Review items 1.1 and 1.3. See images `15-session-history`, `54-insights-details`, `95-stop-session` and `96-recover-session`.

`SessionRecoveryDialog` in `CounterScreen.kt` renders the pending change only when `pendingRowsWorked > 0`. The repository supports negative changes. One existing test starts with five confirmed increments, applies a decrement and accepts the interval, producing a total of four. The user currently cannot see that decrement when deciding whether to include the interval.

- Show a signed change for every nonzero pending value. Omit the line for zero. Use wording such as “Counter change since confirmation” and make the discard action clear. Discard saves the previously confirmed time and progress, excludes the interval from the session and ends the session. The project counter keeps its current value.
- Clarify the stop summary, session history and Insights project totals with unit-neutral wording. For example, “Counter change +16” describes a difference and “Counter reading 79 → 86” describes two readings. Session records contain counts but no record of the unit in use at the time. A project can switch between rows, rounds, repeats and a custom label after a session.
- Verify the recovery UI with +1, −1 and 0. Check the existing discard and accept behavior against `CounterRepositoryActiveSessionTest`, and the display behavior against `WorkSessionComposeTest`. Use `InsightsCounterUnitsTest` to cover a project renamed from one unit to another after recording a session.

## 2. Use the saved photo caption and show the project name

Review items 1.1 and 1.9. Compare `18a-project-photos` with `40a-yarn-palette`, which captured the full-screen photo viewer. The grid shows “Choosing the yarn” while the viewer shows “Count 0”.

- Use the same caption rule in the project grid, Library grid and shared viewer. Prefer a nonblank photo name or note. Otherwise show a neutral reading for a nonzero saved count. For an unnamed photo at zero, show its existing date once. Photo records also lack a historical counter unit. Apply this rule to the project overview thumbnail’s accessible description where relevant.
- Pass the owning project’s name through `PhotoGalleryDestination` and reuse the Notes editor’s `ProjectNameLabel` in the project gallery. Match the name to the gallery’s project ID. The Library gallery already identifies projects through its filter and grid.
- Verify the same named photo from both gallery entry points, an unnamed photo with a count, and an unnamed photo at zero. Check the project subtitle after switching projects. Start with `PhotoComponents.kt`, `PhotoGalleryScreen.kt`, `AllPhotosScreen.kt` and `ProjectOverviewSections.kt`.

## 3. Fit the repeat controls and the Spanish remaining count

Review items 1.6 and 1.7. In `17-counter` the repeat controls wrap in German, Spanish, French, Italian, Norwegian Bokmål and Swedish. In Spanish `01-projects`, the value 36 wraps below “Por completar”. Italian and both Portuguese variants fit in the reviewed images.

- In `CounterWorkspaceSections.kt` and `CounterDimens.kt`, let the repeat label and controls use the available width. The current maximum is 256 dp. Keep the existing type size, button touch targets and a wrapping fallback when space genuinely runs out. Check `CounterHeroLayout.kt`, whose height estimate currently budgets one repeat row.
- Shorten the Spanish remaining-count text. `ProjectCardText.kt` supplies a bare number, while the counter supplies a number with a unit to the same resource. Check both forms with 1 and 36. If the chosen verb changes with quantity, use the correct singular and plural.
- Verify the six affected repeat labels at normal font scale. On the Pixel, check German in portrait with an active session and the repeat controls visible. The label and controls should fit on one line, with Stop and Undo visible before scrolling. Check the Spanish card and the full counter separately. The repository’s exclusions for repeat accessibility checks apply.

## 4. Distinguish project colors throughout Insights

Review item 1.11. In `52-insights-project-filter`, Moss Stitch Cowl and Sunrise Baby Blanket have identical dot colors in both themes. The light-theme pixels are RGB (151, 105, 73) for both projects. The dark-theme pixels are RGB (165, 123, 93) for both. `yarnColorForId` selects a slot by project ID modulo the eight-color palette, so distinct IDs can collide while several colors are free.

- Build a consistent assignment from the full Insights project list. For a collision, choose an unused palette slot while one is available. Use a deterministic order so sorting, date-range changes and selecting one project preserve its color. Reuse slots predictably once every color is in use.
- Apply the assignment to the filter dots, stacked chart, projects-by-day view and time breakdown. Scope the change to Insights callers of the shared color and filter components.
- Test two IDs eight apart, a reordered list, filtering and more projects than colors. Check that the same project has the same color across Insights and that the colliding pair is distinguishable in both themes. Use the existing theme palettes and their contrast tests.

## 5. Standardize yarn color summaries and group pattern actions

Review items 1.2 and 1.8. Compare `11c-link-project-yarn`, `11-yarn-usage` and `36-my-yarn`. The same color appears as “Forest Moss, #318” and “Forest Moss #318”.

- Share the formatting used by `YarnCardPickerSheet`, `CounterViewModel` and `MyYarnScreen`. Use “Forest Moss #318” and add the localized dye lot where that screen already displays it, for example “Forest Moss #318, Lot D24-07”. Test name only, number only, both, lot only, all fields and all blank.
- In `13-add-document`, the heading “Saved patterns” visually covers both existing patterns and the following actions. In `PatternPickerSheet.kt`, add a second `SectionLabel` before the actions when both groups are present. Reuse the existing rows. Check a populated and an empty library, plus the picker modes that offer different actions.

## 6. Polish English titles and assess the Pro price copy

Review items 1.4, 1.5 and 1.10.

- Review English headings, dialogs, menu actions and buttons for sentence case. Keep proper names and established spellings such as KnitTools Pro, My Yarn, Ravelry and PDF. Check references in help text to any renamed screen. Record the changed English keys and their old and new wording in the implementation handoff.
- Remove the final period from the three-days-left dialog title. All 12 current versions of `trial_three_days_left` end in a period. Preserve the translator comments.
- Assess the contextual Pro prompt with a loaded normal price and a loaded launch offer before deciding whether to combine the price and the one-time purchase sentence. Use the existing offer fixtures in `ProPriceDetailsTest`. The gallery shows the unavailable-price state. The Pro page uses `LaunchPriceTag` when an offer is available, while the prompt and expired-trial notice use `ProPriceDetails`. If combining the lines improves the loaded prompt, verify the launch terms, trial and retention wording, loading state and unavailable-price retry. A real Google Play price on the closed-testing track remains a separate verification.

## Verification and handoff

Update the affected localized resources across the supported locales. The English casing pass and Spanish layout wording are language-specific. For implementation, run the focused tests identified above and the debug unit suite with `.\gradlew.bat :app:testDebugUnitTest`. Use the connected Pixel for the targeted visual checks and preserve its installed data. Use an isolated test installation for any test that clears or seeds a database.

Report the completed steps, the tests actually run and any visual or billing state that remains unverified. Report screenshot retakes separately as future work. Follow the repository’s Git rules and preserve the original review document.
