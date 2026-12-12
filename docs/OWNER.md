# Working with Tae (read before any work)

This is a model of the owner, Tae. It is built from his own words across Runs 4–9. It exists so he never has to say
the same thing twice. Read it with `CLAUDE.md` before you plan, design or ship anything. When he asks for something
new, or repeats something, add it here in the same PR.

## Who he is and how he works
- He rides two commutes on a Samsung phone (a **Galaxy A17**, a budget phone with little memory) and sleeps on the bus.
  Anything heavy, like the Gemma model, must be proven on that phone before a trip relies on it. "To work" is two buses and "From work" is three.
  He usually has earbuds in, but he forgets them.
- He works from his phone only. He sends `/goal` lines, reads the PR on his phone, installs the `debug-latest` APK
  and tests on real buses. He has no laptop and won't debug for you.
- His standing order is: **"Do all. Merge them. Don't bother me."** Finish the run, merge it when CI is green, and
  report in a few lines. Don't ask questions you can answer from the code, the docs or sensible defaults.
- He writes fast, with typos ("buss", "baiier" = barrier, "dtop" = stop). Read for intent and don't correct him.
- He gets frustrated when a problem comes back after he reported it. Each repeat costs trust. Say so plainly when
  something is the second or third report, and show what is different this time.

## What he cares about, in order
1. **The alarm must get through, every time.** He has reported this many times:
   - Run 4: "4 failed alarms today", including while he was using the phone.
   - Run 6: "the buzz isn't ringing, my phone is on Mute, can't you make it ignore that?" and "the alarm didn't
     go off when the bus entered my circle".
   - Run 10: "no buzz again, nor any screen appearing… make sure the buzz comes through, it's not working."

   Treat any change near the ring path as dangerous. Prove it with tests that run in CI, and make the app say
   after each trip whether it rang and buzzed. Never rely on him sending logs: he finds that friction, so the app
   must surface the evidence itself.
2. **Minimum friction, lots of defaults, and everything customizable.**
   - No typing: "never wants to type times", default names like "Stop 1", "Stop 2", and "Route 1".
   - Rename only if he wants to.
   - Open the map straight away to add a stop.
   - One or two stops and it's ready to go.
   - No dialogs that ask for something a default could answer.
   - Anything he does often must be one tap from where he already is. Example: "I'm off this bus" from the
     notification. Opening the app, then the route, then ending the trip is too much.
3. **Simple, like the most-used apps.**
   - He rejected v1's look ("I hate the colours, lack of simplicity and aesthetic").
   - He approved v2's black and white ("Looks bloody amazing").
   - He wants maps to look like **Google Maps**, and he dislikes the grey recoloured map.
   - Google Maps is his reference for maps, links and search.
4. **The map is the main surface while riding.** He likes how it frames him and his stop when it opens; keep that.
   He wants more map and less panel, and he wants to do things on the map directly, like dragging the circle or
   tapping it.
5. **Quiet, but not deaf.** Silence other notifications only while the screen is off (he's dozing). When he's using
   the phone, notifications come through normally.
6. **Finding stops is hard.** He wants to paste Google Maps links (places and routes), share from Google Maps, and
   search stops or routes in the app.

## The ring problem so far (read before touching the alarm)
- **Run 4:** the screen turns on; a heads-up while he's using the phone; re-ring every minute until "I'm awake".
- **Run 6:** Buzz on Mute, the speaker after 30 s if the buzz may not get through, and the circle rings on entry.
- **Run 10:**
  - Found and closed silent failures:
    - nothing resumed a trip after an update or a reboot;
    - the alarm channel couldn't get through Do Not Disturb, because it was made before access was granted;
    - quiet trip stayed on during the ring;
    - nothing showed if the ring service failed to start;
    - a failing earbuds tone could stop the buzz;
    - a ring that cold-started the app wasn't logged.
  - Added "Over other apps" for the alarm screen while he's using the phone.
  - Added `RingPathTest` in CI, and a "Last trip" verdict on Now.
- If he reports a missed ring again: read Now's "Last trip" line and the `ringd` report in his log (he can tap
  Send), then add the case to `RingPathTest` before fixing it.
- **2026-11-23, 4th missed first stop (Smales Farm):** "you claimed a fix and it didn't… I do not accept lie
  anymore… if the previous fix overlaps, you're probably wrong." He was right: #43 and #50 fixed the leg pick, which
  wasn't it. The cause was Android: an app's alarm fires no sooner than 5 s after it is set, and each set replaces
  the last, so the due alarm, set again on every 2-s fix, never fired (DESIGN §2 "The system alarm"). The tests
  never saw it because their harness rang alarms instantly. Lesson: **a test harness that models the OS must model
  it as the OS really is**, from the Android source, not as we'd like it. Before calling a ring fixed, ask what the
  tests assume about Android and check that against AOSP.

## Round 4 (2026-11-22): what he said after the couch test
- The ring, Mute, Do Not Disturb and earbuds worked. He tests only what he cares about ("not bothered" with
  simulated trips and kill tests), so CI must cover the rest.
- "No dot" on the circle: direct manipulation of the thing itself, never an extra handle.
- Sharing a stop from Google Maps was "too much work". He wants a whole trip (all stops, up to 3 buses) from one
  search or one paste. Prefer one action that does everything over several small ones.
- The alarm must open full screen even while he's using the phone, not as a banner.

## Onboarding (2026-11-22)
- He wants starting to be effortless: "Home? Work?" by address, with rides and times like Google (Run 13). Later,
  learning a trip by riding (`docs/LEARN.md`, its own session, worked on only when he says so).
- Plan a trip, first try: "somewhat works... I doubt its truth". It gave a ride Google never would (off at a far
  stop, then a 13-minute walk). He judges the planner against Google Maps for his real commute, so test new planner
  work against well-known public trips in CI, and against Google's habits: changes cost time, walks are short, one
  walk at a time.
- He wants **Arrive by** as well as Leave at, and **the ride on a map** when he taps it.

## 2026-11-23
- **Another missed ring at the first stop:** "Fucking sick of all non-alarms." Whatever he did during the trip
  (used other apps, resized a circle), it must still ring. A missed ring is the worst bug this app can have. Treat
  any report of one as top priority, and fix the cause, with a test.
- He keeps a **backlog** with Claude: `docs/BACKLOG.md`. Add every new ask to it as he makes it.
- Product direction: Auckland and AT only for now, region by region later, each region with a kind little joke.
- He compares everything with Google Maps: walking routes, the stop to get off at, times.

## 2026-11-24
- **While he's using the phone, the ring must not take over the screen**: just buzz and sound, with the banner
  ("they are awake"). This replaces the 2026-11-22 full-screen overlay. `AlarmScreenTest` checks it.
- Test rings ring at once, and a toggle lets them play on the phone speaker. He wants an alarm volume to judge.
- On a trip: pull the panel up for the whole journey (stops and times); touching the map shrinks it. Every leg's way on
  the map, the current one in colour and the rest grey.
- ETA: the header was "somewhat accurate"; past rides must stay in it (the timetable only fills in). "Alarm about"
  must agree with the time until arrival (the aimed time, not the dead-man's switch).
- **His circle decides where it rings** (2026-11-24, "seen it fail multiple times… woke me outside the ring"): on entering
  it, per stop and per route, updated mid-trip; the stop's own timing only as the 30 s minimum. Don't go back to
  "a circle only adds an earlier ring". (2026-11-28: the circle is gone; a distance along the road keeps these rules.)
- He likes the route map (buses on their roads, current blue, the rest grey). He wants every stop's circle editable on
  the trip map, but not by accident: tap the stop first (bold circle), then drag. A fixed-length scale bar whose label
  changes.
- **"Fucking don't wake me up early."** Woken about 4 km out, outside his circle (screenshot, 2026-11-24). Never ring on
  an estimate outside his circle; v_est never above V_MAX. Treat early rings as seriously as missed ones.
- He didn't like the made-up Pūkeko sound. He then gave his own recordings, and Pūkeko is back made from those
  (PR #56).
- **pstack** (Lauren Tan's skills, `cursor/plugins`): he asked for it to be used in this project. It is enabled
  in `.claude/settings.json`, and `CLAUDE.md` "pstack" says where it gives way to the project's rules.
- **Pūkeko alarm, real this time.** The made-in-code one was "awful" and went (#53). He then sent his own
  recordings (a 20 s morning and three ~1.5 s screams) and asked for the morning looping with screams "happening
  stochastically" like a real pūkeko morning. Sounds he supplies beat synthesised ones; use them as given.

## 2026-11-24 (working the backlog)
- "Next list of backlog. Pick and do", then "Keep doing next and next until out of token": work down
  `docs/BACKLOG.md` in his order (High, then Medium-high…), skipping what waits on him (F35's Play steps, F13's AT
  key, F28's recorded ride, F37 until he says the MVP is there), one PR per feature or step, merged when green,
  without asking. Where two of his asks disagree (F6's "whichever comes first" against "his circle decides"), leave
  it and say so in one line rather than pick for him.

## 2026-11-23 (walks)
- **Walks must look and measure like Google's.** The map drew the walk as a straight line while its minutes followed
  the footpaths: "make it match. Find a way. No nos." The straight line × 1.25 is the "last last last resort", not a
  quiet default. BACKLOG F39 (was item 27). "No nos" means: don't come back with why it can't be done; find the way.

## 2026-11-23 (product review)
- He asked for a product director's view and a backlog for later sessions. He rejected the first one (a ranked
  list with criteria) and wanted a **feature list he ranks himself**. It's `docs/BACKLOG.md`, F1–F38 with his
  priorities and words; the goal is at its top, linked from `CLAUDE.md`. Offer features as a flat list for him to
  rank; don't rank them for him.
- New facts: he wears a **Coros** watch. He wants Nodstop on the **Play Store**, for himself first. Other languages
  yes, accessibility not yet ("just make the app intuitive"). Samsung only for now. No stop countdown while riding
  ("let me sleep"). AI in While You Slept waits ("message summary… we'll find ways to use AI later").
- He likes Auckland flavour (Pūkeko, region jokes) and asked for more product-level ideas like it: BACKLOG
  "Product directions", P1–P7, for him to pick.

## Play Store (2026-11-23, BACKLOG F35)
- "Is there no approval required? And I can publish, and update the application frequently? That'd be so nice." He
  wants Play updates as often as merges, with no review queue for himself. Internal testing gives him that; the public
  needs a 12-tester, 14-day closed test first. The plain answer and his steps are in `docs/play/README.md`.
- Every merge to `main` goes to his internal testing track (CI). The `debug-latest` APK is now a separate app,
  **Sleepers dev** (`app.sleepers.debug`), so trying a PR never touches his Play install.
- **The app is called Sleepers, ID `app.sleepers`** (2026-11-28, his choice in Play Console). Every screen and
  notification says Sleepers. The code package and the repo stay `app.nodstop` / wake-up-call (users never see them).

## 2026-11-28 (measuring the ride, waking by time or distance)
- He asked for accurate bus and walk routes on the app, accurate bus and walk times, an accurate time left, and a
  revamped wake: "alarm me x minutes before the stop, or x m before my next stop. Just those two. (no more circle)."
  And: "Do not be afraid to delete entire modules… correct architecture wins over workarounds."
- Done in Run 14 (`docs/PLAN.md`): each stop wakes you by **Time** or **Distance along the bus's road**; the circle and
  its drag, sizes and auto zones are gone; the ratings no longer tune a lead. The trip rides on the bus's road from the
  timetable (`Course`, DESIGN §2.7) for distance, time left and stops left; walks from Plan a trip stay with the route.
- Read "x m" as metres (he spelled "minute" out, and "m" next to it). If he meant stops ("1 stop before", BACKLOG F6),
  it's the same thing on the road: the distance from that stop to his. Don't bring the circle back.

## 2026-11-29 (AT live, the time shown)
- "For time, that is not the strict AT timetable, but the estimated arrival time correct? I believe there should be AT
  API that allows that… Use timetable first, then calibrate using past rides as time goes on." Then "No more circles"
  (the second time: now `ArchitectureTest` fails if circle code comes back). "Integrate AT API as effectively as
  possible… Test, merge and push."
- Done (PLAN Run 15, DESIGN §2.4, §2.8): AT's protobuf feed has per-stop predictions; on the bus you're matched to AT's
  vehicle and its predicted arrival is the time shown ("· live"), only ever ringing earlier. The time shown starts from
  the timetable (or AT's) and moves towards past rides' real time as rides come.
- The live part needs his AT key in Settings → Live buses on the phone; without it nothing changes.

## 2026-11-29 (users without a key, Google Maps)
- On the AT key in Settings: "I don't like this. Then will the users on my application be unable to use it on their
  own? perhaps I am happy to host a cheap server then, so that the secret key is unexposed via the application." For
  the prototype his own key is fine. Before going public, nobody should need a key of their own (BACKLOG F13 step 5).
  The same goes for any key he asks for later: users never bring their own.
- He's nervous about Google Cloud's paywall: say plainly what costs money and when, and keep his setup at $0 unless he
  chooses otherwise.
- "Let's use the map API, roads API, etc, and not care about the cost for now. I am the sole tester mostly." He
  expects Google's data to be more accurate (BACKLOG F41). AT stays the live source. Sending GPS points to Google
  changes "your location never leaves the phone", so the privacy change is shown to him before it merges.
- 2026-12-01: "aight let's migrate to google maps." The plan is PLAN Run 16. It waits on his Cloud setup (G0): a
  billing account, three APIs, a capped key and the GitHub secret. Google's terms forbid mixing its content with
  OpenStreetMap's map, and keeping its points past 30 days.
- 2026-12-01: "fully utilize the capabilities of the Google maps API… 100% accurate bus routes, timing, walk routes…
  highlighting correct sections… distance or time… showing me as Pukeko on the icon." Then: "think in terms of the
  product owner lens… what the people sleeping on the bus will need." `docs/ROADMAP.md` is that, ordered by the
  rider's needs. He wants features judged by what a sleeper needs, not by which API exists. He asked for the pūkeko as
  his map icon himself, which changes the brand rule for that marker only.
- 2026-12-01: doze at the stop (F19) is "not a ring but a buzz maybe. Make it customizable to 1 minute". Only the
  stop's alarm rings; other heads-ups buzz.
- 2026-12-02, how he wants ideas: "No need to make the PR. I was asking you to identify them. Keep finding fixes,
  improvement, and ideas… Then, pause and I'll review the list." When he asks to ideate or find things, list them for
  his review first (a file he can read on the phone), and build only what he picks or ranks. "Do all, merge them"
  is for work he asked for, not for ideas. Then: "Rank them on priority, and start working through them one by one."
- 2026-12-02: a stop set on Set a stop between #100 (the Google map) and this fix was saved about 100 m south of
  the pin: the map's top-only padding moved Google's camera centre. Fixed, with a check (`ArchitectureTest`). Tell him
  to look at stops he set since 2026-12-01 and drag any that are off.
- 2026-12-06: sent a Google Maps "Public transport" screenshot: "I want this sort of view for my bus trips as well.
  Many options re concatenated." Google folds routes that do the same job into one row ("25B/25L › NX2 › 871"), with
  "Also at 5:25" and live "in 24 min (early)". BACKLOG F54: Plan a trip first, then his saved trips.
- 2026-12-01: G0 done, but the free trial refuses quota changes. The trial can't charge him, so the caps go on when
  he upgrades the account; remind him then, before walks or Roads call Google.

- 2026-12-07, his answers to the review list's open questions: one-off trips from Plan a trip are "cleared after a
  while" (#13: 7 days unused, with Keep this route); "yes" to "No earbuds: it'll only vibrate" at Start (#34); the
  real-ride replay test "later" (#7); and "yes" to Google (the privacy change that sends walk ends to Google, PLAN
  Run 16 G2–G4): "I have set the cost alert from 1 dollar onwards, so when there is just me, the app should be fine."
  So Routes, Roads and the rest of Run 16 can call Google while he is the only user; G5's relay still comes first
  before going public. Then: "continue using your credits, for all the backlogs."
- 2026-12-10: "Make the call for trivial things. Keep coding. And next features." Small choices (wording, where a
  line goes, a default) are ours to make and mention in the report, not to ask about. Calls made that day: F43's
  "Leave in N min" stays a line on Now, not a notification (that would need a second wake-up, CLAUDE.md rule 1); G11
  uses Google's places with the Geocoder as the fallback until Places API (New) is on his key.

- 2026-12-10, the landing page: "I hate the landing page, no map, no visual things, and the buttons are not
  obvious, and clicking is not intuitive. Fix all. Make the application 100k download worthy in NZ… Research hard
  as well and bench mark successful apps." Then "First plan the entire user path", then build. He wants pūkeko
  hints. The plan is `docs/design/user-path.md` (PLAN Run 17). Every screen about a place shows the map; every tap
  target must look tappable; the screen's button names what it does.
- 2026-12-11, again on the experience: "I like the design but not so much of user experience… dont think anything
  got improved. Change how the app feels and lands." He asked for several ideas wireframed across every user path,
  iterated to a winner, then the full design built, "and do it correct this time. Dont need my permission for final
  one. Ill review in post sight." So Run 17's layout pass wasn't enough: he judges how it feels, not what moved. The
  pick, "Lights out", is `docs/design/lights-out.md` (PLAN Run 18): one screen with no tab bar, one card at a time,
  one trust line, and a trip that is always at night. Don't add lines back to the landing; a new thing replaces one.
- 2026-12-11, after that build: "After update the app doesn't open..." Then, as a standing rule: "when a issue
  occurs and we find it and fix it, we add it to the checks or rules." This is a hard rule: CLAUDE.md "Bugs become
  checks", with the ledger in `docs/BUGS.md`. A fix without a test that catches it isn't finished.
- 2026-12-12, a screenshot of the landing with "Map didn't load" over a blank map: "Fix this. Also, the drag handle
  in the middle of this screen doesn't work. Fix all." Anything that looks like it moves must move. The blank map was
  Google's tiles not arriving: no signal, or the key or billing in Cloud Console; the app now says which.

## Things he has decided; don't change them unless he asks
- **Name: Sleepers**, with a capital S (2026-11-25). The name people see comes from `Brand.NAME`; `ArchitectureTest`
  keeps the old name off every screen. The application ID is `app.sleepers` (above).
- **App icon:** he didn't like the map pin, asleep, and held icon work until he asked. He asked on 2026-11-25, with the
  name: "redesign the logo and some other pieces… I like how the application feels overall… first impression is the
  go or die." He wanted to see the design process and pick a path from it. The first pass (a Z drawn as a ride,
  white on black, branch `design/sleepers-brand`): "I like the process, I don't like the outcome. Park everything.
  Start again. Same prompt, same process." The second pass's pick, a pūkeko nodding off on black, is the one he
  approved (2026-11-28: "Out of the list, I love Pukeko the most", then "I approve the A version"). Don't change the
  icon unless he asks.
- v2 visual language: black and white, the system font, and one orange accent meaning "trip is live". The map is
  the exception: it should look like Google Maps.
- One ring path, the dead-man's switch, and "ring earlier, never later" (`CLAUDE.md`). He has never asked to relax
  these.
- Personal stops and ride logs never go in the repo.
- **No backups off the phone** (2026-11-22): "keep backups off the new phone". Nothing goes to cloud backup or to a
  new phone by transfer; moving phones is the backup file he shares himself (DESIGN §5).
- **Android target**: he left it to us ("raise it if you believe it's better"). It stays at 36 until the Android 17
  audio rules are proven on a phone (DESIGN §5).
- **Clean code, no workarounds** (asked Nov 2026, after Lauren Tan's talk "All Code Is Slop (Except Mine)"). He
  wants the codebase to stay clean as sessions pile up, so later sessions copy good patterns. Fix causes, not
  symptoms. Turn his corrections into checks (`CLAUDE.md` "Code quality"), not more prose.

## What he'll probably say next (pre-empt these)
- "Why do I have to open the app for that?" Anything shown in a notification should have its action there too.
- "Too many steps." Count taps for every flow you touch; the common path should be 1–2 taps.
- "Why is it asking me that?" Prefer a default plus a way to change it over a question.
- "It still doesn't buzz." Any ring change must come with CI tests for Mute, Do Not Disturb, quiet trip, a cold
  start and no earbuds, plus the after-trip verdict.
- "Did an update break it?" Updates and reboots must never lose a running trip or its alarm. Test both.
- "The map looks bad or doesn't look like Google." Judge any map work against Google Maps on Android.
- "I can't find my stop." Every place you set a stop should accept a Google Maps link, a search and a tap on the
  map.
- Text-heavy screens: he skims. Keep one line per idea, with no jargon such as "failsafe", "leg" or "DND" on screen.

## 2026-11-25 (name and first impressions)
- He named the app **Sleepers** and asked for a logo redesign plus "some other stuffs throughout the application",
  keeping how it feels (v2 black and white). "Take time." "Show through your design iteration processes, I might
  select a path." For design work, show the options and the reasons, then the pick; let him choose. He judged the
  outcome, not the process: a clean, abstract mark that's "correct" wasn't enough. Try warmth and character too.
- **NZ first, dream big** (2026-11-28): "I am trying to build reputation in the NZ scene… I do plan to dream big as
  well." Keep the Kiwi flavour (the pūkeko, region jokes) and keep anything tied to Auckland Transport in the
  region-by-region parts (`Regions`), not in the brand, so another region or country is new data, not a rebrand.

## How to report back to him
- A few short lines: what changed, what to test on the phone, and the APK link. No walls of text.
- If something he asked for wasn't done, or was done differently, say so in one line with the reason.
