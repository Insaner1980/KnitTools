# KnitTools Charts Lab — design and knitting plan

19 December 2026 • Private Android Lab • Based on the local chart-designer worktree

## Product goal

A knitter should be able to design a band for a real sock, choose yarn from their own stash, resolve the join, check the reverse side, knit both socks and reuse the pattern without losing the original. Every view, instruction, count and export must agree on the same stitches. Keep creation approachable on a phone. Put specialist actions in the relevant menu or selection, preserve drawing space and keep the common controls visible.

The starting version supported a 300 × 400 colour grid, 16 stable yarn slots, selection, copy, move, mirror, tile, transparency, reusable custom motifs, autosave, undo during editing, gauge, fabric preview, tracking one working copy per project, yarn links, local backup, PNG and paged PDF. This plan extends that baseline. A checked item needs working UI and a successful verification record. A research link documents an advertised capability, not an independent product test.

## Benchmarks and corresponding work

| Reference | What to match or improve | Work |
| --- | --- | --- |
| [Purlgrid](https://play.google.com/store/apps/details?id=com.hugosoftware.purlgrid) | Back of fabric, float list, material previews, notes, palette comparison, motif and letter stamps, photo, social exports | A, C, D, F, G |
| [Colorwork App](https://colorwork.app/colorwork-float-checker) and [repeat calculator](https://colorwork.app/colorwork-gauge) | Join checks, gauge lengths, grayscale, cyclic shifts, shareable designs | A, B, G |
| [KnitGraph](https://knitgraph.com/) | Technique-specific checks, two-colour rows, written rows, qualified yarn estimates | A, D, G |
| [KnitPad](https://apps.apple.com/us/app/knitpad-knitting-charts/id6825244073) | Loupe, stylus separation, row insertion, named versions, written instructions, symbol charts | B, E, G, H |
| [Stitch Fiddle](https://www.stitchfiddle.com/en/premium/pricing) | Photo conversion, advanced selection, layers, sharing and publishing formats | B, E, F, G |
| [Chart Minder](https://www.chart-minder.com/) | Searchable patterns, photo conversion, gauge-correct preview, remix | C, F |
| [Knithub](https://play.google.com/store/apps/details?id=nl.knithub.app) and [YokeScope](https://yokescope.web.app/) | Placement on garments, circular projection and shaping | I |
| [Knit&Calc](https://play.google.com/store/apps/details?id=com.knitandcalc.app) | Stash, gauge, garment and project integration | D, E, I |
| [knitCompanion](https://www.knitcompanion.com/) | In-row tracking, highlights, reminders, linked charts | E |
| [Stitchmastery](https://stitchmastery.com/features/) and [Knitting Chart](https://www.knitting-chart.com/kc-ios/) | Symbol library, irregular charts, validation, written directions and publication | G, H |

## Implementation status

The table covers the private implementation. The acceptance lists below describe the whole target. A partly delivered item remains open. See [TRIAL.md](TRIAL.md) for the tested subset, package and limitations.

| Area | In the local Lab | Remaining work |
| --- | --- | --- |
| A | Exact repeat and filler placement, flat and round carries, optional wrap to the first round, effective lengths after matching catches, rear view, separate intarsia blocks and duplicate stitch positions, neighbour contrast, grayscale and three vision simulations | No automatic yarn continuity assumption between different project charts. Check real yarn under the intended lighting |
| B | Live symmetry, shapes, pen mode, magnifier, split preview, six layers, selection, resize, mirrored stitch operations, shift, rotation, insertion and deletion across layers, confirmation for project dimensions and direction, source overlay during photo correction | Persistent tracing of an arbitrary photo in the drawing editor, physical stylus verification and profiling above 300 × 400 |
| C | 204 original motifs in 13 families, two and three colours, exact fit filter, text stamps, alignment, search of saved charts, collections, favourites and notes | Independent artistic review and a wider range of seasonal and animal subjects |
| D | Six fabric finishes, palette changes, linked yarn cards, direct swatch measurements using the app calculator, per-colour weight range, comparison with project allocation, confirmed planned metres with revision protection | Carrying provenance across a separate Measurements screen and checking the estimates with weighed samples |
| E | Counter-driven changes between named sections and Undo, explicit handling of overlaps, matching stitch counters, reminders through the project, mirrored copies, comparison and restore-as-copy from retained revisions | A permanent label attached to a historical revision is not supported. Keep an independent named copy. A matching counter is needed for live in-row progress |
| F | Local picker, gauge and swatch measurements at import, crop and tilt, printed grid sampling, suggested grid spacing, adjustable corners, reversible alignment with curved guides, stitch sampling, uncertainty marks, optional repeat-based corrections with batch undo, local lighting correction, an optional enhanced greyscale view, and automatic suggestions plus manual placement of eyelet pairs and four-stitch cable crossings | Twenty-eight public knitting photos and a braided cord supplement the two local photos. Per-stitch ground truth for more fibres, light levels, crossing widths and mixed patterns remains open |
| G | Clipboard, TXT, CSV, editable chart and SVG, selection export, PNG, PDF with wrapped written appendix, fabric and comparison pictures, vertical MP4 with progressive rows | Additional print layouts, physical print checks, native spreadsheet and word processor files. Video groups stitches for larger designs |
| H | Sixteen built-in operations and eight custom symbols per chart with input, output, width and glossary. Whole-span guards, mirrored built-in pairs, row and repeat checks, working order and printed marks | Custom symbols retain their meaning when mirrored. Designer review of lace, brioche and wrong-side instructions is outstanding |
| I | Seven adjustable profiles, flat and rotating views, join and centre markers, mirrored placement, finished dimensions from gauge, intermediate widths, paired shaping and a separate editable chart with row instructions | See J for full sets. Confirm drape, shaping and fit with a worked piece |
| J | Twelve constructions including fitted sleeve caps, independent right and left armholes, separate front and back seam checks, five neckline options, measured back-neck turns, independent shoulder heights and sleeve measurements, one to five sizes, four heels and four thumb options. Numbered editable charts, assembly notes, text export for the full series, a printable A4 book per size, reusable measurements, interactive 3D fitting for seven tops, all-or-nothing save, project reader and full backup | Knit, block and fit graded samples. Compare neckline stretch, shoulder position and front and back sleeve pitch on an asymmetric garment after blocking |

The repeat tool compares hidden layers, symbols and catch positions before shortening a chart. Cutting through a multi-cell operation prevents the change. Selection edits apply to all layers together and are blocked by a locked layer. A selection with complete symbols can still be saved or exported. Grid geometry changes reposition the whole stack. Stamping a motif paints its visible colours onto the active, writable layer. The target retains its own stitch instructions. The placement tool creates a new chart and leaves the structural source intact. A custom width at a row replaces the automatic profile with an ordered series of user targets. Changes must be possible with the preceding count. No-stitch padding is excluded from written colour runs, carries and yarn calculations.

The preview uses the full-severity linear RGB matrices from Machado, Oliveira and Fernandes (2009) as tabulated in [Colorspacious](https://github.com/njsmith/colorspacious/blob/master/colorspacious/cvd.py). It changes the displayed comparison only. Test real yarn under the intended lighting.

The complete-pattern workflow uses one gauge per set. A size series interpolates each finished measurement independently between two supplied endpoints. Empty final measurements stay fixed. Stitches and rows round only after interpolation, then each size gets its own shaping. The project copy keeps its own instructions. A measured swatch and suitable finished dimensions are required for individual fit.

### Next evidence to collect

1. Knit the checked sock band twice with recorded yarn weight, gauge and actual carry lengths. Contrast at the join and the amount left in the project matter more than a simulated texture.
2. Compare the placement profiles with real flat and circular work. Ask a pattern designer to check structural instructions, mirrors and the printed appendix.
3. Label new photographs before running conversion. Record grid detection, colour errors before corrections, flags and manual edits separately. Keep the calibration image out of any general accuracy figure.
4. Verify stylus behaviour, printed output and hand-off of exported files on independent hardware. Keep the Lab isolated pending a product decision about release.

## Implementation sequence and acceptance

A check covers the entire bullet. An open box can contain completed substeps. The status table above separates these from remaining work.

### A. Make the chart safe to knit

- [x] Detect the shortest exact horizontal unit shared by all rows. Offer to use it without silently changing artwork or project mapping. Preserve palette identities, gauge and row direction. A 16-stitch sock chart with period four fits 60 stitches 15 times. At 62, show two left over and the nearby exact counts 60 and 64. Keep deliberate asymmetric details. Offer original, centred, grouped and distributed filler previews. Recheck floats after placement.
- [x] For stranded knitting flag carries strictly above a chosen limit. Show yarn, row, stitch range, gauge-based length and the highlighted span. Distinguish flat edges, adjacent repeats and the round join. Allow users to inspect the back and choose a catch point without repainting a visible stitch. Count colours per row. Do not give stranded advice for intarsia or duplicate stitch.
- [x] Compare the original and grayscale versions. Report low contrast for neighbouring yarns, preserve slot letters, offer colour-vision simulations and warn that screen colour cannot guarantee real yarn contrast.
- [ ] Test single-colour rows, inactive slots, nonconsecutive slot IDs, mirrored knitting directions, flat odd-height repeats, exactly-at-limit gaps and joins. For an unfinished width report the assumptions explicitly.

### B. Make drawing efficient

- [x] Add live horizontal and vertical mirrors, four-way and eight-way symmetry, six-way rotational stamping with a preview of pixel rounding, lines, rectangles, ellipses and diamonds. A pinch or cancelled pointer sequence must restore every affected cell. A stroke must undo once.
- [x] Add quarter turns, cyclic movement by one stitch, row and column insertion and deletion at a chosen location. Preview data loss. Respect the asymmetric grid limits and confirm operations that change the tracked section.
- [ ] Add a finger loupe, optional stylus-only ink, snap-to-grid placement and an optional split fabric view on wide screens. Support colour replacement, layer visibility, locking, reordering and a non-destructive reference layer. Reopen and export the same composite.
- [ ] Measure larger grid and palette options against draw, memory, undo, backup and print budgets. Raise limits only with evidence and a compatible codec.

### C. Give the knitter useful starting points

- [ ] Offer original editable borders, stars, geometric patterns, hearts, flowers, animals, seasonal motifs and Nordic-inspired designs. Aim for 200 genuinely distinct designs after review. Count neither recolours nor mirrored copies as additional patterns. Filter by width, colour count and fit. Support favourites, collections and local notes.
- [x] Add letter and number stamps with spacing, alignment, diacritics and a fit preview. Include Ä, Ö, Å, Æ, Ø, Ü, Ñ, Ç and accented vowels. Never silently change a name. Reuse the existing transparent placement path.
- [x] Check every motif for valid slot IDs and orientation. Save a user modification as a private copy. Use only original or appropriately licensed content.

### D. Use real yarn and measurements

- [ ] Let the knitter try three palettes side by side, swap background and contrast, use confirmed colours from My Yarn and compare lightness. Preview smooth, heather, marl, speckled, tweed and fuzzy yarns with stable texture at each zoom. Keep chart data identical in all previews.
- [ ] Reuse a confirmed gauge from Measurements with units and provenance. Offer per-colour consumption estimates from weighed swatches, optional float allowance and a visible range. Account for actual repeat placement, remaining project allocation and unknown quantities. Require confirmation before adding project usage. Never adjust stash automatically.
- [ ] Test deleted cards, two lots of the same shade, unmeasured density, insufficient yarn, zero versus unknown and projects made twice.

### E. Knit through interruptions

- [x] Extend the private chart schema and full backup together. Preserve the current working copy as the first section. Add multiple named ranges and pieces, parallel charts and replacement previews. Explicitly resolve overlapping ranges. Schedule the next chart from the committed counter and handle reverse transitions on Undo.
- [ ] Show horizontal repeat, stitch group, next action, reminders and saved catches. Connect the existing stitch counter when its total matches. Keep browsing independent of the live position. Restore a partial round and support a second sock or mirrored mitten. Respect keep-awake and haptic preferences.
- [ ] Add local version history, named checkpoints, compare, restore-as-copy and recovery after interruption. Store immutable revisions with retention limits. Restore must be non-destructive. Test process death, concurrency, downgrade rejection, removed yarn IDs, cascading deletion, backup rollback, old backups, migration and version pruning.

### F. Start from images

- [x] Find possible eyelets and cables locally. Review positions against the source, accept a paired decrease or a four-stitch crossing, and undo the complete edit. Include negative examples in the tests.

- [x] Measure a swatch or enter gauge during import. Calculate the height from the selected edges and density when rows are blank. Preserve an explicit row count.
- [x] Offer an optional local alignment pass for curved fabric and keep the previous alignment available for undo. Check an imperfect frame against the original labels and use a separate photograph for the next comparison.

- [ ] Separate ordinary photo, printed grid and finished fabric import. Use the system picker and local bounded decode. Correct orientation, crop and perspective. For photos preserve proportions at the chosen gauge, limit colours and allow palette mapping. For grids confirm lines and cell counts before sampling. For fabric align the stitch lattice, flag uncertain cells and let the owner correct them over the source.
- [x] Test the owner's sock example, uneven light, bent fabric, thin grid lines, transparent images, cancellation and invalid inputs. Report conversion accuracy separately for each source type. Keep photo content and metadata out of backups and diagnostics unless explicitly saved.

### G. Share and publish

- [ ] Generate written rows in actual working order including flat reversals, repeated groups and optional yarn names. Offer clipboard, text, colour blocks and a paginated appendix. Verify by reconstructing each row. Add title, notes, legend, custom row numbering, symbol-only and grayscale options with privacy previews.
- [ ] Export one editable design, a selected region, fabric image, side-by-side image and SVG. Evaluate spreadsheet and document formats, separate legend, print, and a vertical stitch-by-stitch video. Use local files and explicit Android sharing. Preserve the existing bounded PNG and PDF path, cancellation cleanup and remapped IDs. Reopen generated files independently.

### H. Structural stitch charts

- [ ] Introduce typed stitch spans separate from yarn slots. Include knit, purl, yarn over, slipped stitches, increases, decreases, no-stitch cells, cables, lace and brioche. Define consumed and produced counts, wrong-side rules, mirrored counterparts and multi-cell spans. Support custom symbols and glossary entries.
- [ ] Validate adjacent row counts, partial repeats and shaping. Warn before splitting a cable. Test asymmetric lace, paired decreases and flat reversals with hand-checked written instructions and printouts. Keep legacy colour charts round-trippable.

### I. Preview the actual garment

- [x] Translate finished dimensions to stitches and rows, support intermediate row targets, check adjacent counts and generate mirrored increases and decreases in an independent chart. Retain the option to omit shaping commands.

- [ ] Start with an unwrapped and rotatable sock or hat band at the actual stitch count. Mark the join, front centre and excess stitches. Extend to mirrored mittens, scarf, sleeve, body and circular yoke with explicit shaping and separate gauges.
- [ ] Show placement and dimensions before generating a project. Fit and drape remain estimates. Compare a physical swatch and a finished piece with the preview before making accuracy claims.

### J. Work a complete garment

- [x] Generate body, mirrored sleeves, joined yoke and ribbed edges from finished measurements. Account for four sets of held underarm stitches. Work each half-yoke twice per round.
- [x] Generate a pair of cuff-down socks. Size the flap, write the short-row turn, account for both pickup edges and the instep, then shape the gusset and toe.
- [x] Generate two mirrored mittens. Identify the held range in working order. Replace it with one stitch and include the picked-up bridge stitch in the separate thumb.
- [x] Verify the first four templates through the phone UI. Save complete sets atomically and carry the instructions through project attachment and full backup.
- [x] Add top-down raglan, drop shoulder pullover, open cardigan, slipover, fingerless mitts, beanie and cowl. Create and reopen all eleven constructions through the phone editor.
- [x] Offer plain and reinforced square heels, German short rows and a waste-yarn heel. Mirror side, inset and slanted gussets or mark a waste-yarn thumb opening on each hand.
- [x] Export the complete set from the review screen in working order, with yarn keys, chart rows, transitions and finishing directions.
- [x] Generate matched armhole and set-in sleeve cap shaping. Verify both cap charts on a phone and reconstruct seam lengths independently from the operations in the grids.
- [x] Calculate paired German short rows for optional back-neck rise on round yokes and both raglan directions. Keep partial passes in the instructions, with a solid working round on the chart.
- [x] Generate one to five graded sizes from endpoint measurements. Inspect each size in preview and save or export the whole series. Verify three saved sizes through the phone editor.
- [x] Generate separate shoulders for round, scoop, V and square fronts with a measured back drop. Show both panels assembled from their live cells. Verify colour continuity, shoulder widths, the centre opening and simultaneous decreases.
- [x] Set the right and left armhole balance independently. Match each cap to both seam edges, locate the shoulder join and identify the front and back graft counts.
- [x] Raise either shoulder on seven constructions. Add the same height on the corresponding front and back, refit the matching sleeve cap or move the side seam where appropriate. For circular yokes and raglans use a separate short-row sequence centred on the selected sleeve.
- [x] Calculate the length, cuff stitch count and shaping schedule of each sleeve from its own measurements on six constructions. Align the colour repeat at the underarm and show the two sleeves at a common scale.
- [x] Reuse a named measurement profile with the original motif or the currently open motif. Recompute parts without overwriting existing charts. Include profiles in the private full backup.
- [x] Add signed ease before rounding chest sizes, two-stage waist shaping in both directions and different upper arms on set-in sleeves. Show actual finished measurements before saving.
- [x] Append the selected size after existing project sections, optionally as manual charts for nonstandard counter units. Save the project copies, library set and optional profile together.
- [x] Produce a bounded A4 book for the selected size with measurements, contents, part overviews, assembly instructions and tiled charts.
- [x] Preview all seven tops as rotatable surfaces, compare size grades on a fixed chest and show the minimum stretch required for negative ease.
- [x] Run the unequal shoulder and sleeve save-and-reopen test on an isolated device build. Check the separate seam heights and both short-row markers in the saved instructions.
- [ ] Knit representative graded samples, check neck opening and ease, confirm heel depth and thumb position, and compare measurements after blocking. Keep these physical checks separate from arithmetic tests.

For flat pieces the [neckline construction reference](https://www.sistermountain.com/blog/designing-sweater-necklines) informed the division into independently worked shoulders. The [asymmetric sleeve discussion](https://www.vilnonis.net/post/anatomical-knitting) informed the decision to vary each cap with its matching armhole. KnitTools calculates each seam from the selected measurements and the actual stitch and row gauge.

The [set-in sleeve reference](https://www.interweave.com/wp-content/uploads/Set-InSleeves.pdf#page=3) informed the use of measured seam lengths. The Lab searches knitting intervals in row pairs, using the actual gauge along each edge. The [neck shaping discussion](https://www.susannawinter.net/post/how-to-improve-top-down-raglan-fit-with-short-rows) describes the limits of adding short rows. Here they create a shallow back rise with paired turns, without making a deep scoop or V.

The [German short-row heel](https://addi.de/en/story/boomerang-heel-knitting/) is a written transition. This keeps partial passes separate from full chart rounds. The [afterthought heel](https://www.knitgrammer.com/blog/how-to-knit-socks/) has its own chart after the toe. The [drop shoulder construction](https://lovelifeyarn.com/textured-drop-shoulder-cardigan/) uses the shoulder seam as the sleeve centre. Here the sleeves are worked in the round and the armhole depth follows the selected gauge.

Construction references include [underarm joins](https://blog.tincanknits.com/2017/03/28/that-pesky-underarm/), [the square heel](https://knitting-and.com/crafts-and-needlework/knitting/tips/sock-tips/dutch_heel/) and [thumb gussets](https://blog.tincanknits.com/2016/12/01/letsknitsimplemittens/). The counts, templates and text in the app are derived locally from the selected dimensions.

## Boundaries and verification

Keep work on codex/chart-designer. The owner package is com.finnvek.knittools.chartlab. Use com.finnvek.knittools.chartcheck for destructive tests. Do not touch Play data or distribute the feature during closed testing. Retain the 12 supported resource sets and keep test data synthetic. Use the existing Compose, JUnit, Room and repository boundaries. Test changes in both themes on the Pixel, include short and wide windows when relevant, and follow the repository exclusions for previously completed checks.

Shared accounts, cloud sync, community galleries, public links, collaborative editing, licensed yarn catalogues, other platforms and subscription changes require separate service, rights or product decisions. Keep the offline equivalents usable independently. Never copy competitor content. No automatic release follows this plan.

Record the exact tested build and remaining limitations in [TRIAL.md](TRIAL.md). Each review should cover saved files, failure recovery and whether the corresponding action actually works from the phone.
