# KnitTools — Run the complete Android checklist on the local closed-testing integration

Execute the full checklist described below, resolve confirmed in-scope findings, rerun affected checks and report the final results in Finnish. Work autonomously, one command at a time. Monitor long jobs through completion. Do not stop for routine choices or ask for Samsung confirmation.

## 1. Verify the exact working tree before running anything

This instruction file lives in a DIFFERENT checkout. The only application workspace authorized for this task is

`C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools`

The required branch is `codex/knittools-typography-integration`. Use the absolute worktree path as the working directory for every shell invocation, including scripts, Gradle, diagnostics, fixes and reruns. Some wrappers derive the project root from Get-Location. An absolute script path alone is insufficient.

Start each fresh shell used for checks or edits with the equivalent of this PowerShell guard.

```powershell
$ErrorActionPreference = 'Stop'
$integrationRoot = 'C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools'
Set-Location -LiteralPath $integrationRoot
$actualRoot = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or $actualRoot -ne $integrationRoot) { throw 'Wrong KnitTools worktree' }
$actualBranch = git branch --show-current
if ($LASTEXITCODE -ne 0 -or $actualBranch -ne 'codex/knittools-typography-integration') { throw 'Wrong KnitTools branch' }
```

If needed, locate the exact existing worktree using git worktree list and retry from there. Never substitute C:/Dev/KnitTools, the yarn/PDF/photo worktree, the chart designer worktree, a clean clone, main or an export of HEAD. If the intended worktree or branch genuinely cannot be located, report that blocker before running checks against any other copy.

Read the applicable AGENTS.md, CODEX.md, CLAUDE.md, config/android-check.json and the actual project wrappers. Inspect git status with all untracked files, staged and unstaged diffs, and the current HEAD. At handoff the base was b254b86d98410155a29c8a170402ce22d4c99d37 with 122 local file changes including seven untracked Kotlin files. Treat these numbers as context. Verify the presence of the integrated typography, outlined yarn actions, dye lots, counter PDF shortcut, zoomable yarn photo and the three latest contrast corrections including LibraryTopBar.kt. Preserve all prior changes and report concurrent changes separately. Keep the existing galleries under reports/typography-integration/ intact.

The target is the complete current working tree, including new source and test files. Verify what each checker actually reads. Do not attribute a default-branch scan, a previously cached success or a scan of the base commit to the local changes.

## 2. Run the entire checklist sequentially

Read the owner's checklist at `C:/Users/EmmaH/Documents/ObsidianVault/Instructions/Android-skriptit.md`. Use this integration's own tools/*.ps1 entry points in separate PowerShell invocations from the guarded working directory. Confirm the shared Android-check engine resolves this project and its reports correctly. Preserve the shared run lock. Wait for each command and its child jobs to finish before starting the next. Do not omit individual checks even where an aggregate command repeats them.

Run the following 20 commands in order. Each line is a separate invocation, because the wrappers can exit their PowerShell process.

```powershell
.\tools\lc.ps1
.\tools\ac.ps1
.\tools\dc.ps1
.\tools\ss.ps1
.\tools\ds.ps1 -AllowExternalAI
.\tools\ms.ps1
.\tools\os.ps1
.\tools\ql.ps1
.\tools\db.ps1
.\tools\pc.ps1
.\tools\cs.ps1
.\tools\cr.ps1
.\tools\ga.ps1
.\tools\sc.ps1
.\tools\bc.ps1
.\tools\tc.ps1
.\tools\tc.ps1 -Full
.\tools\sonar.ps1 -AllowExternalUpload
.\tools\rs.ps1
.\tools\rst.ps1
```

Before any device work, apply section 3. Check current wrapper parameters and use any necessary supported arguments to target the correct project, branch, authorized device and full analysis. Do not disable checks, skip dependencies or bypass quality gates.

I explicitly authorize the actual DeepSec and Sonar analyses, including the required source and analysis uploads to the project's existing configured services. Use their required consent flags. Follow the project instructions for scope, cost, credentials and recipients. No new paid services, additional recipients or uploads of unrelated material. Never print tokens, credentials or discovered secrets.

- DeepSec must perform its real scan. Inspect results, validate findings and revalidate affected findings after corrections. A plan, consent check or stale report cannot establish success.
- Verify Sonar's actual project key, branch, source coverage and current analysis task ID. Ensure the local integration is analyzed on the intended feature branch, including uncommitted sources. Wait for server processing and check the matching server-side Quality Gate and overall open or confirmed issues. Require a passing gate and zero open or confirmed issues in overall code per project rules. Do not mistake a successful upload or main-branch result for completion. If the service cannot analyze this branch, report the limitation explicitly.
- For CodeQL and Dependabot, verify the intended repository and identify which results concern the remote default branch. Run the configured local analysis where available. Record permission, service and coverage limitations honestly.

## 3. Physical Samsung only

The connected physical Samsung is authorized. The previously used model was Galaxy A13, SM-A135F. Identify the current Samsung from adb devices -l and verify the selected manufacturer, model and serial. Use adb -s with its verified serial for every device-specific command. Pixel, all other phones and emulators are excluded, even as fallbacks. Leave unrelated devices, connections and global settings alone.

The current tc -Full manifest invokes :app:connectedDebugAndroidTest. Before starting it, verify how the shared runner and Gradle actually select devices. ANDROID_SERIAL alone is insufficient proof of isolation. If multiple devices are visible, establish an effective Samsung-only selection for the runner before starting device tests. Do not start a broadcast run to see which devices it uses. If the wrapper cannot safely target Samsung, run the full authorized equivalent instrumentation suite explicitly on that Samsung with the same project arguments and exclusions. Document the substitution and the wrapper's actual status. Verify the device identity in the resulting test reports.

Verify the isolated activepolicy profile and the generated app and instrumentation package IDs, runner and test target before installation. Expected isolated app ID is com.finnvek.knittools.activepolicytest. Protect the installed Google Play app com.finnvek.knittools, its data and all unrelated installations. Check existing packages before testing. Use only disposable test data. Follow the project exclusions in AGENTS.md and config/manual-layout-device-tests.txt. Do not rerun 320 dp, 200% font scale, their combination or TalkBack. Preserve the project's isolation and exclusion settings when invoking tests manually.

If USB disconnects, retry non-destructive reconnection checks for the same Samsung. Complete independent checks while device work is blocked, then retry pending checks and cleanup. Never count an interrupted or zero-test run as a pass. Remove only task-owned test installations and verify the original app's installation metadata after testing.

## 4. Resolve findings and verify the final state

Inspect actual exit codes, findings, test totals and current report paths after every command. Fix confirmed defects in the integrated changes and verified project findings required by the repository's check rules, using minimal scoped edits. Preserve KnitTools styling, behavior, translations, data, privacy choices and approved features. Keep the Colourwork Chart Designer entirely separate. Preserve existing Chart Symbols, Size Charts and Insights. Do not introduce unrelated redesigns, migrations, dependency upgrades or broad refactors.

Verify each finding before changing code. Do not weaken tests, add suppressions, change thresholds or hide failures to obtain passing results. Diagnose environment and runner problems separately. Retry recoverable failures, continue independent checks after a genuine blocker, and return to unresolved steps. Rerun every check invalidated by a later edit, including affected tests and server analyses. Recheck affected screens on Samsung in both themes for any visible UI change.

Finish with git diff --check and review the final diff and untracked files against the starting state. Confirm the integration still excludes the experimental chart designer. Keep required reports, clean only disposable task-owned artifacts and stop temporary processes as instructed by AGENTS.md.

## 5. Handoff and stopping point

Give concise Finnish updates at meaningful milestones. Finish with one row per command listing final status, verified scope, important results and report location. Include test totals, skips, reruns, Samsung verification, fixes made, remaining blockers, the Sonar gate and issue count, and DeepSec status. State whether the integration is ready for the next GitHub review step. Distinguish the checklist from validation of the eventual signed release bundle.

Leave everything local and uncommitted. Do not stage, commit, push, create a pull request, merge, change version numbers, sign a release, upload an AAB or publish to Google Play. Stop after the checks, necessary scoped corrections, verification, cleanup and report.
