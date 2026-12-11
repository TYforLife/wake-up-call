# Nodstop (bus alarm): agent instructions

Android app that wakes the owner (Tae) before his bus stop so he can sleep on the bus.
The full spec is in `docs/DESIGN.md`. Read it before any work; it wins over your instincts.
Read `docs/OWNER.md` too: who Tae is, what he has already asked for, and what not to touch. Add to it
whenever he asks for something new or repeats himself.
The product goal and the feature backlog, with Tae's priorities, are in `docs/BACKLOG.md`.
The work queue is `docs/PLAN.md`. A prompt like `/goal Finish Run N in docs/PLAN.md and open its PR` means:
follow that file's runbook for Run N, starting from the latest `main`.
`/goal Build F10 in docs/BACKLOG.md` means the same runbook, for that feature.

## How this project is worked on

- Tae prompts cloud sessions **from his phone** and reviews PRs on his phone. He has no laptop
  during the day, and there is no emulator or device in the cloud session.
- CI builds every push and publishes `app-debug.apk` to the rolling GitHub prerelease `debug-latest`.
  Tae installs from that URL and tests on real buses.
- So: every PR description must end with a **"Test on phone"** checklist covering only what
  can't be verified in CI, plus the APK link.

## Architecture rules (non-negotiable)

1. **One ring path.** Only `AlarmManager.setAlarmClock` → `AlarmReceiver` → `RingService` rings.
   "Ring now" means scheduling at `now` (Android rings it 5 s later; DESIGN §2 "The system alarm").
   Never add a second way to make sound for the main alarm. Set the alarm only through `SystemAlarm.update`.
2. **Dead-man's switch.** Whenever a stop is left to protect, exactly one system alarm is scheduled,
   at `min(wakeAt, failsafeAt)` (DESIGN §2). The receiver rings unconditionally. Never add logic that
   lets a cold-started receiver skip or defer the ring.
3. **`:engine` and `:brief` are pure Kotlin/JVM.** No Android imports, no clocks, no randomness, no I/O. Time comes in through inputs.
   All decision logic lives here, and `:app` only adapts OS APIs to engine inputs and outputs.
4. **When in doubt, ring earlier.** Every approximation must err early. If a change could make
   any alarm later, it needs a test proving the invariant in DESIGN §2 still holds.
5. No new dependencies beyond DESIGN §5 without a one-line reason in the PR.
6. Live data (AT, roadmap) may only make an alarm earlier, never later. GPS stays the guaranteed fallback.
7. **The AI can only ring earlier.** The While You Slept briefing (DESIGN §10) never delays, cancels or
   silences a ring, and message text never reaches traces, logs, files or network code (invariants W1–W6).

## Code quality

The codebase is the biggest prompt every session reads, and whatever is in it gets copied as "how it's done
here". A workaround merged today becomes the pattern three sessions from now. So:

1. **Fix the cause, not the symptom.** No retry, delay, timer, flag or catch-all that makes a symptom go away
   while its cause stays. If the clean fix is outside this PR, leave the code as it was and list it under
   "Not fixed" in the PR, with the cause you found.
2. **Escape hatches only go down.** Each file's count of `!!`, `@Suppress`, `runCatching` and catch-alls
   (`catch (e: Exception)` or `Throwable`) is pinned in `app/src/test/resources/escape-hatches.txt`. Don't add one;
   when you remove one, lower its line. Raising a line needs a reason under "Escape hatches" in the PR. Catch the
   exception an API documents by its type (`ActivityNotFoundException`, `IOException`), not everything. Where a
   failure must not take the ring or the trip down, use `isolated("what") { … }`: it logs the failure instead of
   hiding it.
3. **Comments say what the spec requires, never why a shortcut is fine.** Cite `DESIGN §n` when it helps. Comments
   containing "workaround", "for now", "hack", "TODO" or "FIXME" fail CI.
4. **Copy a nearby pattern only if it follows these rules.** If it doesn't, don't spread it; fix it if it's
   small, otherwise note it under "Not fixed".
5. **One way to do each thing.** Search for an existing helper before writing one, and extend it rather than
   adding a second. Code that a change makes dead is deleted in the same PR, not kept "just in case".

**Corrections become checks.** When Tae or a review corrects something, first ask whether a test could catch it
next time. If it could, add that test in the same PR. Source-scanning tests like `ArchitectureTest` count, and
need no new dependency. Prose here is the last resort, kept for things that need judgement. One correction fixes
one case: record it in `docs/OWNER.md`, and don't turn it into a new hard rule unless he says it is one. Never
loosen a check to get green. If a check is wrong, change it in its own commit and say why in the PR.

**Bugs become checks** (Tae, 2026-12-11). Every bug we find and fix, whether Tae hit it on a bus, a review caught
it or you found it, ships with:

1. **A test that fails without the fix.** Prove it fails first: run it before the fix, or in CI when it can't run
   here. Test what he saw, such as "the app opens", not only the line that changed.
2. **A row in `docs/BUGS.md`**: the date, what he saw in his words, the cause, and the check, as `TestClass` or
   `TestClass.test name`. `BugLedgerTest` fails if a listed check is renamed or deleted.
3. **A `fix:` commit.** CI's "Every fix comes with its check" step fails a branch whose fix commits come without
   a test and a `docs/BUGS.md` row.

Then ask whether the same kind of bug can happen elsewhere. If one check can cover the whole class (every screen
opens, every receiver is in the manifest), write that instead of one for this case.

| Rule | Checked by |
| --- | --- |
| Bugs become checks: each fixed bug keeps a test that catches it | `BugLedgerTest`, `tools/fix_has_check.sh` (CI) |
| The app opens through the launcher's activity | `LaunchTest` (CI, blocks the merge) |
| 1. One ring path | `ArchitectureTest` (one `setAlarmClock`, no other exact or waking alarm, audio only in the ring service), `RingPathTest` |
| 2. Dead-man's switch, 4. ring earlier | `InvariantPropertyTest` (also on the bus's road with a wrong timetable), `SkipPropertyTest` (a stop skipped at Start still rings), `DistanceWakeEdgeTest` and `UpdateLegsTest` (a distance wake never rings later than the 30 s minimum), engine scenario tests, `ReplayTest` |
| A stop wakes you by a time or a distance along the bus's road, never a circle (DESIGN §2.6, §2.7) | `DistanceWakeTest`, `CourseTest`, `CourseRideTest`, `RouteTextTest` (`WakeChoice`), `ArchitectureTest` (no circle code) |
| 6. Live data only earlier (DESIGN §2.8) | `LiveTest` (AT's prediction, wrong both ways, never rings later; never while waiting), `LiveMatchTest`, `GtfsRtTest` |
| The alarm rings the way Android fires it (5 s floor, each set replaces the last; a due ring is never moved) | `Harness` in every engine test, `SystemAlarmTest` |
| 3. Pure `:engine` and `:brief` | `PurityTest` in each module |
| 7. The AI only rings earlier (W1–W6) | `UrgentTest`, `GuardrailsTest`, `NotifyIsolationTest`, `:brief` `PurityTest` |
| Code quality 2 and 3 | `ArchitectureTest` |
| Target SDK 36, nothing copied off the phone (DESIGN §5) | `ArchitectureTest` |
| Every map is Google's, and no Google key is in the repo (PLAN Run 16, Maps Platform Terms 3.2.3(e)) | `ArchitectureTest` |
| The home screen widget keeps the notification's unlock rule and the v2 colours (DESIGN §5 Widget) | `WidgetResourcesTest`, `WidgetTextTest` |
| One screen with no tab bar, one trust line, and every trip at night (docs/design/lights-out.md) | `ArchitectureTest`, `LandTextTest` |
| Release key only in GitHub secrets, debug APK installs next to the Play build (DESIGN §6) | `ArchitectureTest` |
| Android pitfalls (permissions, Compose, leaks) | `:app:lintDebug`, warnings as errors, baseline in `app/lint-baseline.xml` |

A rule without a check in this table is one a session can break unnoticed. When you add a rule, add its check.

## Commands

```bash
./gradlew :engine:test                 # must pass before every push
./gradlew :brief:test                  # must pass before every push (While You Slept, pure Kotlin)
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug           # must succeed before every push
./gradlew :app:lintDebug               # must pass before every push (new warnings fail; known ones in app/lint-baseline.xml)
```

The Android SDK is at `$ANDROID_HOME` (`/opt/android-sdk`) in cloud sessions, installed by the
environment's setup script. If it's missing, say so in your reply. Don't try to work around the
network allowlist.

## Conventions

- Kotlin, Jetpack Compose (Material 3), coroutines and Flow. No Hilt, no Room.
- Engine tests use JUnit 5 and plain asserts. Synthetic trips come from the trace generator in `engine/src/test`.
- Real ride logs go in `engine/src/test/resources/traces/*.jsonl`, **location-hidden exports only**
  (Debug → Share, location hidden), and must keep replaying identically.
  If an intentional engine change alters their outputs, regenerate the expected `out` lines in the
  same PR and explain why in the description.
- Small PRs, conventional commit messages.
- Never commit secrets. The committed `keystore/debug.keystore` is debug-only and expected.
- Keep `docs/DESIGN.md` in sync when behaviour or parameters change.

## pstack

The pstack plugin (`.claude/settings.json`, from the `cursor/plugins` marketplace) adds skills such as
`/pstack:poteto-mode`, `/pstack:how`, `/pstack:interrogate` and `/pstack:tdd`. Use them for rigour. Where a
pstack skill and this project disagree, the project wins: this file, `docs/DESIGN.md`, `docs/OWNER.md` and
`docs/PLAN.md`'s runbook, in that order.

- **PRs and forge steps.** A playbook that says `gh pr create` or another `gh` command means the GitHub MCP
  tools here (`gh` only works for search). The PR body still ends with the "Test on phone" checklist and the APK link.
- **Missing tools.** Steps that need `cursor-team-kit` (`/deslop`, `control-ui`, `control-cli`), Bugbot or Cursor
  Automations are skipped with one line in the reply. There is no emulator, so "prove it works" means CI tests
  plus the phone checklist.
- **Models.** `/pstack:setup-pstack` writes to `~/.claude/rules/`, which a cloud container loses, so pstack's
  default models apply. Gemini seats run on the session model.
- **Comments.** `/pstack:no-comments` may delete a comment only where Code quality 3 allows it. Keep comments that
  state what the spec requires.
- **Asking.** Tae's standing order (`docs/OWNER.md`) is the autonomy setting: finish, merge when green, report briefly.

## Device facts to respect

- Samsung phone; One UI kills background apps aggressively. Readiness screen and Samsung steps are part of v0.
- Owner usually wears earbuds: the ring escalates in the earbuds with vibration; without earbuds it is vibration only.
  The phone speaker is an opt-in last resort, off by default (DESIGN §5).
- Commute: "To work" is two legs, "From work" is three (DESIGN §1). The owner wants the alarm 30–60 s
  before the stop and never wants to type times: everything comes from GPS and learned rides.
- Personal stop coordinates and ride logs never go in this public repo.
