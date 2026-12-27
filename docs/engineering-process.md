# Engineering process

How a change travels from an idea to `main`. What to build lives in GitHub Issues. This file covers only how we work.

## Sessions

- A session handles one issue, on one branch, with one PR. After handover it watches the PR's checks, then it stops: the owner merges and starts the next issue in a new session.
- A session that starts on an issue first checks whether it already has a branch or a draft PR. If it does, it reads the PR description and reports the current state and the next step before doing anything else.
- Sessions share nothing but committed files and GitHub. A decision that is not written down in the repo or an issue does not exist for the next session.

## Tasks

- Open work is GitHub Issues. Milestones are the phases, worked in order.
- A problem that is not fixed right now becomes an issue, with the evidence.
- A PR that finishes an issue says `Closes #<n>` in its description.

### Task state

Open the draft PR early and update its description when a decision is made, not at the end:

```markdown
Closes #<n>

## Goal
What is true when this is done.

## Decisions
- <decision>: <reason>

## Rejected options
- <option>: <why not>

## Do not touch
- <file or area>: <reason>

## Next step
The one thing to do next.
```

## Branches and merging

- `main` is protected. Changes land only through a PR. Nobody pushes to `main` directly, admins and Claude included.
- One branch per logical change, named `feat/`, `fix/`, `docs/` or `chore/` plus a short slug. Branch from current `main` and merge within days.
- Claude opens the PR: as a draft while work is in progress, and ready for review once the work is verified.
- **Only the human merges**, after reading the diff. Claude never merges. `.claude/settings.json` denies `gh pr merge`; other routes, such as `gh api`, are not blocked, and the rule covers them too.
- Merge with a merge commit, then delete the branch.

## Planning and review

1. **Plan.** Every issue starts with the short plan described under "How we work" in `CLAUDE.md`. The human approves it before code is written.
2. **Build.** The session implements the plan, commits and pushes.
3. **Self-review.** For changes to security or to how untrusted text is handled, run `/code-review` before marking the PR ready.
4. **Review.** The human reads the diff and merges. The merge closes the issue.

### After handover

Claude marks the PR ready and says so right away, so the owner can review while the checks run. If the PR has checks, Claude watches them in the background with `gh pr checks <n> --watch`. Start it only when the checks of the latest run are listed, and again after every push or re-run.

| Result | What Claude does |
|--------|------------------|
| All green | Says so in one short message, then stops |
| Simple failure: caused by the PR, with one obvious fix within the issue's scope | Says what failed, fixes it and pushes. Then says which commit is new and what changed |
| Looks flaky | Re-runs the job once and says so |
| Anything else | Changes nothing. Reports the cause, the options and a recommendation, and the owner decides |

The owner decides, for example, when:

- the fix changes behaviour, the approved plan or the scope
- there is more than one reasonable fix
- a test or a gate would have to be weakened, skipped or changed to pass
- the cause is unclear, is outside the PR, or already exists on `main`
- the first fix or the re-run did not work

When in doubt, Claude asks.
