# Backlog

Everything Tae wants that isn't built yet, as a feature list with **his** priorities (2026-11-23). `docs/PLAN.md`
holds the runs planned in detail; this list is the queue they come from. `docs/ROADMAP.md` puts both in the rider's
order: what someone asleep on the bus needs, moment by moment. Tick a feature when its PR merges and move
it to Done at the bottom. Add every new ask as he makes it, with his priority if he gave one.

**Running a feature from the phone:** `/goal Build F10 in docs/BACKLOG.md and merge it`. The session follows
`docs/PLAN.md`'s runbook (latest `main`, tests, PR ending with "Test on phone", merge when green), and `CLAUDE.md`'s
rules win over anything written here. One feature is one PR unless it lists steps. Feature numbers (F1–F38, then new
ones from F39) never change or get reused. The older numbered items (1–26) are retired: item 1 is now F13.

Each feature says what he sees, in his words where he gave them, and "Done when" for the ones ranked medium or
higher. A session turns "Done when" into tests; anything only a bus can prove goes in "Test on phone".

## The goal (read this first)

> **Fall asleep on the bus, and trust that you'll wake up 30–60 s before your stop. Every time.**

Two things have to be true, and the second one is the product:
1. **It works**: zero missed stops; 30–60 s before the stop on 90% of legs once learned, never under 25 s
   (DESIGN §1).
2. **He believes it works**, enough to actually close his eyes without a backup alarm. Belief comes from evidence
   the app shows him, not from his memory of the last miss.

And it should cost nothing to use: **no typing, no remembering, one tap or none** (OWNER "What he cares about").

**How we know we're winning** (all measured on the phone, from the trip log, never sent anywhere):
- missed stops: 0;
- legs rung 30–60 s before the stop: 90% or more of learned legs;
- commute days he forgot to start a trip: 0;
- taps from pocket to "alarm armed": 1, then 0;
- battery per 40-minute trip: under 5% on the Galaxy A17.


## Product direction (2026-11-23)
- **Auckland and AT only, for now.** Tailor everything to Auckland Transport: AT's timetable, AT's live data,
  Auckland places. Then add the next region, and so on.
- **Post about it** once it's solid for Auckland (items 21–24 are what "solid" means for a stranger).
- [x] **A map of covered regions**, at the end of Settings ("Where Nodstop works"), that grows as regions are added.
- [x] **Each region gets a small, kind welcome joke** when it's added (Auckland's: "…and long before you move to
  Australia"). A little cheeky is fine, such as the NZ–Australia "brain drain" jokes. Kind, never mean.


## High

### F35. [ ] On the Play Store, starting with Tae
"high high prio." Install and update from Play instead of the GitHub APK, for him first, the public later.
Steps only he can do, the plain answer to "is there no approval?", and the secrets' names: `docs/play/README.md`.
- **Done when:**
  - [x] A release key in GitHub secrets (never in the repo) and a signed release build (`.aab`) from CI. CI side
        done: `bundleRelease` on every push, signed from secrets, and the `make-release-key` workflow that makes the
        key straight into secrets. `ArchitectureTest` keeps keys out of the repo. The key exists once Tae runs it (step 3).
  - [ ] An **internal testing** track he installs from: no 14-day wait, no review queue to speak of, updates
        through Play. The debug APK keeps working alongside it. CI side done: every merge to `main` uploads to the
        internal track (`tools/play_upload.sh`), and the debug APK is now `app.sleepers.debug` ("Sleepers dev"), so
        both install side by side. Ticked once Tae has installed from Play (steps 1–8).
  - [x] The Play declarations DESIGN §8 lists are written (`docs/play/declarations.md`): exact alarm and full-screen
        intent (an alarm app), location foreground service (with what the demo video must show). The
        battery-optimisation request would likely be refused (alarm apps aren't on Google's list), so the app no
        longer asks for it: Keep running opens App info → Battery → Unrestricted instead.
  - [x] A privacy policy page (`docs/privacy.md`). "Your location never leaves the phone" holds for trips, but not
        for Plan a trip, which sends its start and end points (your position when you start from here) to
        OpenStreetMap's footpath and walking-route services. The policy says so. Making the slogan true again means
        planning walks on the phone, which is Tae's call.
  - [x] The steps only Tae can do are listed, one line each (`docs/play/README.md`): developer account, identity
        check, and the 12 testers for 14 days a new personal account needs before production.
- **Name and ID decided** (2026-11-28): **Sleepers**, `app.sleepers`. Play developer account: verified.

### F43. [x] "Leave in 4 min for the 7:42"
A nudge timed by the walk to the stop (Google's walking route) and AT's live departure, for a route you take at
this time. Notification only; it never changes an alarm. `docs/ROADMAP.md` moment 1.
- Done (2026-12-07): on Now, above Start, for the picked route: "Leave in 4 min for the 7:42 · live", from its
  planned walk (Google's since Run 16 G2) and AT's time. Decided (2026-12-10, Tae: "make the call for trivial
  things"): the line on Now is enough. A notification while Now isn't open would need a second way to wake the app
  (rule 1).

### F44. [ ] The wake screen says where you are
Done (2026-12-01): "300 m · your stop is next" and a still Google map of you and your stop. The photo of the stop is
on the wish list (Tae, 2026-12-01).
"Your stop next · Smales Farm, 300 m", a small map of you and the stop, and a photo of the stop (Street View, or a free
map snapshot), so a groggy brain recognises it. The ring path doesn't change: the screen only shows more. `docs/ROADMAP.md`
moment 6.

### F41. [ ] Google Maps Platform for the map, the bus's road and walks
"Let's use the map API, roads API, etc, and not care about the cost for now. I am the sole tester mostly." (2026-11-29)
He expects Google's data to be "much more accurate" than the OpenStreetMap services used today. He has a Google Cloud
project (`sleepers`, the same one as the Play upload account) with free-trial credits.
- Which APIs, each only where it beats what's there: Roads (snap the ride's GPS and the timetable shape to the real
  road for `Course`, DESIGN §2.7), Routes (walks in Plan a trip, instead of FOSSGIS), the Maps SDK or Google tiles (the
  map already copies Google's look, OWNER "v2 visual language"). Measure each against today's answer before swapping.
- **AT stays the live source** (F13): Google's APIs don't give AT's vehicle positions or per-stop predictions. Live
  data may only make an alarm earlier (rule 6), and GPS stays the fallback when Google is unreachable.
- **Privacy changes, and Tae says yes first:** Roads and Routes send GPS points to Google. `docs/privacy.md`, the Play
  data-safety answers (`docs/play/declarations.md`) and DESIGN §5 change in the same PR.
- **The key:** a Maps key is restricted to `app.sleepers` and `app.sleepers.debug` with their signing certificates,
  never in the repo (`ArchitectureTest` keeps keys out). Before the public release it goes behind the same relay as
  F13 step 5, or stays an app-restricted key with a quota cap.
- **Cost** (2026-12-01, Google's price list in USD; plan in PLAN Run 16). While one tester uses it: $0, inside each
  API's monthly free allowance. At 10,000 users, about 44 trips a month each:
  - the map (Maps SDK for Android): free, with no limit;
  - Roads (5,000 free a month, then $10 per 1,000, falling with volume): through the relay's shared 30-day cache,
    about 675 patterns a month, so about $0; each phone snapping its own, about $1,400 a month; snapping every
    ride's GPS, about $16,000 a month (not planned);
  - Routes walks (10,000 free a month, then $5 per 1,000): about 24 a user a month, so about $1,100 a month; $0 if
    walks stay on OpenStreetMap;
  - the relay: about $5–10 a month.
  Google's terms allow caching its points for 30 days and never storing them outside Google's services, so
  snapped shapes can't ship in the app. Quotas and a budget alert are set from day one (PLAN Run 16 G0).
- New dependencies (Maps SDK) need their one-line reason (CLAUDE.md rule 5, DESIGN §5).

### F29. [x] Trains and ferries
"Yes. Add soon." AT's trains and ferries, not just buses.
- **Done when:**
  - [x] Plan a trip, stop search and the map show stations and wharves with train and ferry icons, and rides
        that mix them ("Western Line › 866"). AT's feed has them; `tools/gtfs_index.py` doesn't filter by mode, so
        check what's already in the index first.
  - [x] The engine's limits fit trains: `V_MAX` and boarding detection are checked against a train's speed.
        Underground stations lose GPS, so the failsafe rings early there (rule 4); engine tests for a fast train
        and for a tunnel just before the station, with the invariant holding. Each leg has a mode; a train's
        failsafe assumes 120 km/h (`TrainFerryTest`, `InvariantPropertyTest` on trains).
  - [x] A ferry ride (open water, no roads) rings in time: a synthetic test.
  - [x] The index knows each route's mode from AT's feed (`modes.tsv`), and Plan a trip marks train and ferry legs.
  - [x] Words say train or ferry, not bus, wherever the ride knows its mode ("I'm off this train", "Then ferry 2 to
        Devonport"); bus when it doesn't (`ModeWordsTest`).
  - [x] Stations and wharves in search: a train or ferry icon and "Train station" / "Ferry wharf" (`modeAt`).
  - [x] A stop set by hand at a station (the stop editor, within 40 m of one) is a train leg, a wharf a ferry leg
        (`TransitIndex.modeNear`).
  - [x] The train and ferry icons on the map (2026-12-10): a station or a wharf where you get on or off in Plan a
        trip, and a trip's stop got to by train or ferry, is a blue disc with a white train or boat (`MapIcons.station`).

### F3. [ ] Buzz on the watch: Coros first, Galaxy Watch too
"and for Coros as well. I use coros. somewhat high prio." The ring buzzes the wrist.
- **Done when:**
  - [ ] Coros: Coros has no app platform for this; the COROS app mirrors phone notifications to the watch. So the
        ring's notification must reach the watch and **keep buzzing** it until "I'm awake" (one buzz isn't an
        alarm). The session finds what makes the Coros buzz again (re-posting from `RingService` every few seconds,
        or a separate alerting notification) and proves it on Tae's watch. Built: a new notification every 6 s on
        its own silent channel ("Wake-up on your watch"); ticked once it buzzes his Coros.
  - [ ] Galaxy Watch: the same mirroring first; a watch app with hold-to-stop only if mirroring can't buzz enough.
  - [x] Everything comes from the ring itself (`RingService`): the watch never rings on its own or at another time
        (rule 1), and losing the watch never stops or delays the phone's ring. `RingPathTest` covers it.
  - [x] Setup or Settings says "Turn on Nodstop in the COROS app's notifications" with the steps (Alarm sound →
        Buzz my watch).
- **Test on phone:** a test ring buzzes the Coros until you hold "I'm awake".

## Medium-high

### F22 + F23. [ ] Missed a connection or a stop: get me back on track
"Seems like a nice feature for sleepers like me." Bundled.
- **Missed a connection:** you're still at the change stop after your planned bus left (the timetable, or live when
  F13 is there), or you're moving with a different bus. Nodstop says "Missed the NX2. Next 8:12, or the 82 at 8:05"
  and offers **Use this**, which changes the rest of the trip.
- **Missed a stop:** after a "You passed your stop" ring: "Get off at Akoranga, walk back 9 min, or the 866 back
  at 8:04", tap for the map.
- Built so far: after "You passed your stop", "You're awake" says "Get off at the next stop · You passed Symonds
  St" and offers **Get back to Symonds St**, which opens Plan a trip from where you are (one way to plan). Plan a
  trip also says "Walk instead · 9 min · 750 m" when it's a walk away, along the footpaths. Missed a connection,
  first step: waiting for a bus Plan a trip knows, once one was due while you were there and left over 3 min ago,
  the sheet and notification say "Missed the 8:04? Next NX2 8:12" (`PlanText.waitLine`). And another bus that gets
  you there first: "…, or the 82 at 8:05" (`Departures.sooner`, 2026-12-01; by arrival, not departure). And on a
  different bus: "You're on the 82. It doesn't stop at / Symonds St", or "On the 82 · it stops at too" (2026-12-01;
  from AT's whole vehicle feed, nothing about you sent, the same bus two polls in a row).
- 2026-12-07: missed or cancelled while waiting, the sheet offers **Other ways from here**: Plan a trip from where
  you are to where the trip goes, and Start now replaces the trip with a one-off route through the usual start (no
  engine change, so nothing about the alarm moves).
- 2026-12-10: "You passed Symonds St, 300 m back." (straight from where you are, updated as you go). The stop named
  is the one the ring was for: after a quick get-off that wasn't one, it was the stop before this leg's, and "Get back
  to" used to plan to the wrong one (fixed with `Status.passedLeg`).
- **Done when:**
  - [x] Detection is pure and tested: on time; the bus left without you; no timetable (`PlanText.waitLine`,
        `PlanTextTest`); you're on a different bus (`LiveMatch`, `TextsTest`).
  - [x] Re-planning uses the existing planner (`Planner`), one way to plan.
  - [ ] Changing the rest of the trip is an ordinary leg update: any alarm it changes may only get earlier
        (property test), and a stop still ahead is never dropped silently.

### F28. [ ] Learn a trip by riding it
"we have this no? But yes, allow this. Medium to high." Not yet: only the L0 recording spike exists. This is
`docs/LEARN.md` L0–L5, and Tae has now said go.
- **Done when:** LEARN.md's milestones, in order, each its own PR. Next: L0's report from one recorded ride.

### F6 (+F5). [x] "Wake me 1 stop before", and the circle by default (superseded by F40, 2026-11-28)
**2026-12-01, kept by the ideas round:** "1 stop before" as a third Distance choice where the bus's road is known:
the road distance from the stop before yours, stored as `Wake.Distance`. Done 2026-12-01: "1 stop" is the first
Distance choice on Set a stop and the trip map's wake sheet, where the bus is known.
Tae replaced this with F40: "x minutes before the stop, or x m before. Just those two. (no more circle)". What's left of
it: a "1 stop before" choice would be a distance along the bus's road (F40's road knows each stop's), only if he asks.
"that'd be nice. If we can know. this beats 5." And for 5: "wake when inside the radius, not time."
- Today the alarm is timed (about 45 s before the stop), and your own circle rings on entry if you've set one.
  Tae wants place, not time, to be what he thinks in.
- **Done when:**
  - [ ] A route made by Plan a trip knows its bus's stops, so a stop can be set to **1 stop before** (or 2): it
        rings as the bus leaves the stop before yours. This becomes the default where the stops are known.
  - [ ] Otherwise the circle is the default way to say when (shown solid, set on the map), not the timing.
  - [ ] Whichever setting he picks, the timed estimate still applies as well: **whichever comes first** (rule 4).
        Property test: never later than the timed alarm alone.
  - [ ] The stop's line says it plainly: "Wakes you 1 stop before (Akoranga)".

### F9. [ ] Start mid-ride knowing exactly where you are; start by itself
"if possible. I thought we had this?"
- What exists: starting mid-ride picks the right stop by GPS ("Start anywhere", DESIGN §2.1). Nothing starts by
  itself yet.
- **Done when:**
  - [ ] **Mid-ride:** on a route that knows its buses, a start on a moving bus uses that bus's stop sequence to
        place you ("On the 866, 4 stops to Symonds St"), on top of the GPS pick. Shown so far: the sheet reads "On
        the 866 · 4 stops to / Symonds St" from where you are on the bus's line (`Departures.stopsLeft`). The leg
        pick at Start uses the bus's own line too (`LegPicker` 2b, `StartAnywhereTest`), never skipping a stop still
        ahead on it. Engine tests: start between each
        pair of stops; on the wrong bus. Never skips a stop still ahead (`SkipPropertyTest`).
  - [ ] **By itself (opt-in):** once Nodstop knows you're on a bus on a known route at a usual time, it starts the
        trip and buzzes once: "To work is on". It uses activity recognition, not always-on GPS, so it waits on
        LEARN.md L0's numbers. It only ever starts a trip, never stops one or changes an alarm.

### F34. [ ] First run in under a minute
"less than 1 minute." From install to the first armed trip.
- **Done when:**
  - [ ] Timed in the PR, by counting screens and taps: home and work by address, then the permissions in one
        flow, each with one plain line why (no "DND", "failsafe"), Samsung's steps only on Samsung. Done so far:
        the order (home and work first, then Setup in the same run, `FirstRun`); counted in PR #91.
  - [x] Screenshot tests for each step: `home`, `work`, `first-ride`, `setup`, `now`.
  - [ ] Anything that can wait until the first ride does.
  - [ ] Screenshot tests for each step.

### F37. [ ] Other regions (after a decent MVP, not yet)
"Up there in medium to high… after we have a decent MVP." Wellington (Metlink) and Christchurch (Metro), each with
its own kind welcome joke (Product direction). Don't start until Tae says the MVP is there.

## Medium

- [x] **F45. "You're off your bus's road."** (2026-12-01: "Off the 866's road · right bus?", `OffRoadTest`) On a bus Plan a trip knows, when your fixes stay well off its road (or the
  stop keeps getting further) while you move at bus speed, the sheet says so, so you notice the wrong bus or direction
  before you sleep. Without an AT key too. Words only; pure detection, tested against loops and GPS jitter.
- [x] **F46. "Tag off your HOP card"** (2026-12-01; on every get-off, as AT's fares need) on the get-off nudge and "You're awake" at your last stop, and "wave it down" on
  F19's buzz (P2, P3). Auckland's words from `Regions`.
- [x] **F48. Battery per trip, measured** (2026-12-01): the trip log records the battery when it opens and ends, and
  Now's last trip says "Used 4% battery · in 38 min" (not when it charged on the way). The goal's "under 5% per
  40-minute trip", measured on every ride; F17 waits for these numbers.
- [x] **F47. The sleep card** (P5; 2026-12-01, black and white type, no bird yet: the design session's call): Now's sleep line → Share: an image, "I slept 14 h on the bus in November ·
  Sleepers", in the app's black and white with the pūkeko. Counts only: no map, stops or times.

- [ ] **F13. Your bus, live, from AT.** "when AT server isn't down": live when it's up, the timetable and GPS when it
  isn't, and it never makes an alarm later (rule 6). **Waiting on Tae:** a free AT API key, entered in Settings,
  kept on the phone, never in the repo.
  - 2026-11-24: AT's developer portal gave a server error when he tried to sign up. He'll try again; reminded
    2026-11-26.
  - 2026-11-28: he has the key. It's saved for cloud sessions as a network secret on his environment, never in the
    repo. AT's feed works: about 1,200 vehicles live, 435 on a trip; about 1,050 trip updates with each trip's delay.
    Trip IDs match the bundled timetable's.

  Steps, each its own PR:
  1. [x] Settings → Live buses: paste the key, and **Check** says whether AT accepts it. CI works without a key; a key
     never goes in the repo, CI or a log.
  2. While you wait: [x] AT's departure times, "NX2 due 8:09, then 8:12 · live" (2026-11-29); [x] the coming bus on the
     map (2026-12-01, PLAN Run 16 G8).
  3. [x] On the bus: you're matched to the AT vehicle riding with you (within 200 m, seen in the last 90 s); its predicted
     arrival is the time shown, "6 min · live" (2026-11-29, DESIGN §2.8).
  4. [x] The alarm uses AT's arrival only to ring earlier; `LiveTest` proves it never rings later (400 random trips).
  5. [ ] **Nobody needs their own AT key (required before F35 goes public).** Tae (2026-11-29): "will the users on my
     application be unable to use it on their own? perhaps I am happy to host a cheap server then, so that the secret
     key is unexposed via the application… for the current prototype, this is fine." Proposed: a small relay (e.g. a
     Cloudflare Worker) holds one AT key and serves AT's feeds, cached about 15 s; the phone sends no location, keeps
     matching on the phone, and falls back to timetable and GPS when the relay is down (rule 6). Abuse kept out with
     Play Integrity and a rate limit. "Use my own AT key" stays optional in Settings. **On hold** (Tae, 2026-11-29:
     "hold for now, we have google map API"), while he weighs Google Maps (F41). Google doesn't carry AT's live feed,
     so this step is still needed before going public. When it resumes, Tae picks how much data
     to trade for privacy: (a) whole feeds every 60 s, about 10–15 MB a ride; (b) his route plus 2 decoy routes, about
     10 KB a poll (recommended); (c) whole feeds only in the last 10 min. And AT's terms must allow relaying the feed.
- [x] **F19. Doze at the stop.** One **buzz** (not the alarm; Tae, 2026-12-01: "Not a ring but a buzz maybe. Make it
  customizable to 1 minute") when your bus is about 2 min away, so you can stand and hail it: "NX2 in about 2 min /
  Time to stand · live". AT's time when fresh, else the timetable's, labelled. Settings → Alarm sound → Buzz when my
  bus is close: Off, 1, 2 (default), 3 or 5 min (`DozeAtStop`, 2026-12-01).
- [x] **F20. Late or cancelled bus alerts** (2026-12-01, cancelled: "The 8:04 is cancelled · NX2 due 8:12" and one
  buzz, "Next NX2 8:12"; late was already there as AT's live times), with the next option, from AT's alerts and trip updates (needs F13's
  key). Notifications only; never changes an alarm.
- [x] **F53. Tight change** (2026-12-02): riding to a change, "Change at Queen St: 7 min to spare", or "Tight
  change at Queen St: 1 min for the 8:04 NX2 · next 8:12", and "1 min to spare" on You're awake. Words only. Not
  built: offering to wake you a stop earlier for a tight change (tap the stop on the map does it by hand).
- [x] **F51. Seats** (2026-12-02): while you wait with the AT key, "NX2 due 8:09 · standing room only · the 8:17
  has seats" (AT's occupancy for the next two runs; said only when you'd stand). Words only.
- [x] **F50. AT's notices on your trip** (2026-12-06): once a trip, with the AT key, "AT notice on your trip: Stops
  moved: Route 805 - Ngataringa Road" when a notice in force names your stop or your bus. Words only.
- [x] **F54. Many options, folded, like Google's list** (Tae, 2026-12-06, a Google Maps screenshot: "I want this
  sort of view for my bus trips as well. Many options re concatenated"). Plan a trip: done 2026-12-06 (rides on and
  off at the same stops are one option, "25B/25L › NX2 › 871", "also 5:25"). A saved trip: Now → Other ways, the
  same list from here to where it goes (2026-12-06). Live with the AT key: "Symonds St at 5:17 · live, 2 min late".
- [x] **F52. Low battery and power saving at Start** (2026-12-07): above Start, "Battery 12%: plug in if you can"
  (under 15%, not charging) or "Power saving is on: GPS may be slower. The alarm still rings." Words only.
- [x] **Your walking pace** (2026-12-07): each change between buses on a real trip times your walk to the next
  stop. From 3 walks, Plan a trip times every walk at your pace (0.9–1.8× of 4.5 km/h), so routes planned after that
  carry it into "Walk 2 min" and the change warnings. On the phone only. Words only: never moves an alarm.
- [ ] **F17. Battery saver.** Slower GPS far from your stop, back to 1–2 s near it. A slower rate may only make the
  failsafe fire earlier; the property tests run with it. Battery per trip measured on the A17.
- [ ] **F26. More saved places** (gym, a friend's), "if clean": only if it reuses Home and work's code as one list
  of places, not a second mechanism. Recent places (2026-12-01) covers the untyped half: ask Tae whether named places
  are still wanted.
- [ ] **F4. Stop the alarm from the earbuds.** "would like to have. actually pretty nice." A press or squeeze on
  the earbuds (media button) counts as "I'm awake", held like the volume key so a brush can't stop it.
  **Dropped (Ideas weighed, 2026-12-01; don't build):** a tap against a pillow would stop the ring while you're
  asleep, and earbuds don't send a hold. Built once by mistake on 2026-12-07 (a double tap) and closed unmerged.
  Only if Tae asks for a design that can't be done asleep.
- [ ] **F38. Other languages** (yes; accessibility not yet: keep the app intuitive). Which languages first: ask Tae.

## Low

- [x] **F2. Ready check at Start** (later): earbuds battery, volume, Mute access. Done (2026-12-07, review list #34):
  "No earbuds: it'll only vibrate" above Start when none are connected and the speaker is off. Closed 2026-12-10:
  battery and power saving are F52's line; Mute access is Now's "things to set up" row; the volume needs no check, as
  the ring sets its own volume (`RingService`); and Android has no public way to read an earbud's battery.
- [ ] **F11. Voice** ("Hey Google, wake me at…"), not at the bus stop.
- [ ] **F12. Samsung Modes and Routines** start the trip, if Samsung allows it.
- [x] **F21. Transfer guide** as text in the trip notification ("Walk to Stop C, 2 min · NX2 in 6 min"), not a
  notification of its own. Maybe. Done so far: while you wait for a bus Plan a trip knows, the notification's
  second line is its next ones, "NX2 due 7:43, then 7:51". And the walk first, while you still have one (2026-12-01):
  "Walk 2 min to Queen St · NX2 due 8:09" (`PlanText.walkFirst`, Plan a trip's walk scaled by how far you still are).
- [x] **F31. Weather at your stop** on "You're awake", if a free source fits: Open-Meteo or MET Norway need no key.
  Done (2026-12-07): "Light rain, 14°" under what to do, from Open-Meteo (free for non-commercial use: Sleepers is
  free with no ads). A paid or ad-supported release needs Open-Meteo's paid plan or another source first.
  Only the stop's rough area (rounded to about 1 km) may be sent, like map tiles (DESIGN §5 privacy).

## Ideas weighed (2026-12-01)
Tae: "spend time ideating the next idea. If the idea fails don't do it. If good, put it in the to-do list. The next
feature should improve app engagement or usability or sharpen the app." Each idea was tested against the goal (wake
30–60 s before the stop, believe it, no effort), Tae's rules (one ring path, nothing later, no typing, privacy) and his
past answers. What competitors do: a "get off in 2 stops" alert and a "leave now" nudge (Moovit, Transit GO, Citymapper
GO); dedicated alarm apps are judged on "hasn't failed me yet".

Kept, in the order they get built:
1. **F6 "1 stop before"** as a distance choice: the sleeper's own words for a wake ("as the bus leaves the stop
   before mine"), now that the bus's road knows every stop. Stored as a distance, so the engine doesn't change.
2. **F45 "You're off your bus's road"**: without an AT key (every user until the relay), GPS alone can catch the
   wrong bus or the wrong direction before you fall asleep. Words only.
3. **F46 "Tag off your HOP card"** on the last get-off, and "wave it down" on the bus-close buzz (P2, P3): a sleepy
   rider who forgets to tag off pays the default fare. Auckland's words live with Auckland (`Regions`).
4. **F47 The sleep card** (P5): "I slept 14 h on the bus in November" as an image to share. No map, no stops. The
   thing people post, and how Sleepers spreads.
5. **F17 Battery saver** (already in the backlog): a flat phone is a missed stop. **Failed the evidence test** when
   it came to building: no measurement and no complaint from Tae, and a slower GPS rate meets the engine's 10 s
   "GPS lost" limit near the ring. Measure first instead: **F48**, below. F17 waits for its numbers.

Dropped, and why:
- A pre-alarm buzz before the ring: two wake-ups; Tae turned down re-doze checks and countdowns ("let me sleep").
- "Get off in 2 stops" notifications: the same as F14, which Tae declined. The sheet already counts stops.
- Streaks: the week's line ("9 stops, all woken in time") already does this without a game.
- A "Going to work? Start" reminder at the usual time or place: needs background location or a second alarm (rule 1,
  DESIGN §5). F9 by activity recognition is the way, once LEARN.md L0 has data.
- A weekly digest notification: another scheduled wake-up for something Now already shows.
- A trip history screen: the last trip, the week's line and the sleep stats cover it; revisit if Tae asks.
- Smart wake by sleep stage: no sensor to read it from, and it could only make waking less sure.

### Round 2 (2026-12-01)
Kept and built:
- **Tap the trip sheet's alarm line** ("Wakes you 400 m before · about 7:45") to change when this stop wakes you: the
  same sheet as tapping the stop on the map, which few people would find (OWNER: "one tap from where he already is").
- **What's after the last bus**, on "You're awake": "Tag off your HOP card. Then a 6 min walk." (Plan a trip's walk).

Kept for later:
- **F49. A pretend ride on first run** (for the public release, with F34): "See how it works: a 1-minute ride that
  rings", the simulated trip Debug already has, so a stranger believes it before trusting it with a real stop.
  Built 2026-12-10: on Now until tried, only on a phone with no trip log.

Dropped:
- Merging Now's week and sleep rows into one: loses the "how early" and "this month" lines for one row saved.
- Auto-texting someone when you're near (F16 is share-on-a-tap, on purpose): sends something without a tap.
- Tuning the lead from "too early / too late" ratings: Tae chose explicit time or distance (F40); a hidden shift
  would undo his setting.
- Tapping the coming bus for its ETA: the sheet already says "NX2 due 8:09 · live".

### Round 3 (2026-12-01): never miss the stop, never run flat
Kept and built:
- **"Still waiting for your bus?"** A trip started by mistake that never gets on a bus keeps GPS on for hours, and
  that's the battery the next ride needs. After an hour of waiting, one quiet notification with Stop trip (after
  unlocking). It never stops a trip by itself: the dead-man's switch is yours to turn off.
- **"Press the bell"** on the ring screen, on a bus: Auckland's buses stop only when asked, so a sleeper who wakes in
  time but doesn't ask is still carried past. Region words (`Regions.Region.bell`); not on a train or ferry, nor
  when GPS is lost (that line says to check where you are).

### Round 4 (2026-12-01)
Kept and built:
- **Recent places in Plan a trip:** with the field empty, your last 5 destinations (not home or work) come under Home
  and Work, so a repeat trip (the gym, a friend's) needs no typing (OWNER: "no typing"). On the phone only. It's the
  untyped half of F26 (more saved places) without a second mechanism.

Dropped:
- The next bus on each route on Now: already there (F8, "866 7:43, 7:51 · …"). With the AT key, the selected route's
  by AT's time, "866 7:46, 7:51 · live" (2026-12-07).
- "Leave by 7:35" on Now: Now doesn't know you're at the route's start, so it could say the wrong time. (2026-12-07:
  F43 built it anyway, then fixed it the same day: only within 200 m of where the route's walk starts.)
- Te reo greetings (P4) and native-bird alarms (P1): brand and words are the design session's, and Tae picks them.

### Round 5 (2026-12-01)
Kept and built:
- **The change, exactly, on "You're awake":** "Then walk 2 min to Queen St for the NX2 at 8:12." in place of "Then bus
  2 to B.", from the route's next leg (Plan a trip's bus, where you get on and the walk) and the timetable's next
  departure after you'd get there. Tae's "From work" is three buses: this is the groggiest moment of it.

Dropped, for now:
- **F4, stop the alarm from the earbuds:** wanted ("actually pretty nice"), but a squeeze against a pillow would
  silence the alarm without you awake, the one failure the app exists to prevent. Revisit only with a design that
  can't be done asleep (say, a press that pauses for 30 s and rings again unless the phone confirms).
- **F31, weather at your stop:** Open-Meteo is free only for non-commercial use, and the others need an identifying
  User-Agent or cost per call. Low on Tae's list; wait until a source fits. (2026-12-07: built on Open-Meteo, as
  Sleepers is free with no ads; see F31.)

### Round 6 (2026-12-01): sharpen the code every session copies
Kept and built:
- **Dead code out:** `FollowPolicy` and `FollowMode` (a follow button that no longer exists), `Readiness.fullScreenSettings`
  (repeated inline where it's used) and `TripService.phaseLabel`, all called only by their tests. The trip map's own
  heading memory now uses `Heading.update` instead of repeating it (CLAUDE.md "one way to do each thing").

## Wish list (not planned; Tae may pick one up later)
- **A Street View photo of your stop on the wake screen** (Tae, 2026-12-01: "keep it out of scope. Put it in wish
  list"). F44's map is there instead. Free for one rider; about $3,500–7,000 a month at 10,000, or $200–700 if only shown
  for stops you've ridden fewer than about 5 times. Daytime photos only, 1–5 years old, a second or two to load.

## Not doing (Tae, 2026-11-23)
- F7 re-doze check ("nah"), F14 stop countdown ("let me sleep"), F24 "Got everything?", F32 calendar on wake.
- F36 other phone brands: Samsung only for now.
- F18 offline map: Google's terms forbid downloading its map ahead of time (Maps Platform Terms 3.2.3). The ring
  never needs the map (2026-12-02).
- An accessibility pass: not yet; make the app intuitive instead.

## Product directions (proposed 2026-11-23, Tae to pick)
Ideas in the spirit of the Pūkeko alarm: what makes Nodstop feel made in Auckland, for sleepers.
- **P1. Native birds as alarms:** tūī for morning rides, ruru (morepork) for the evening, from real recordings (his,
  or DOC's if the licence allows). Picked by time of day by default.
- **P2. "Tag off your HOP card"** at the get-off nudge and on "You're awake" when it's your last stop, so a sleepy
  rider doesn't pay the default fare. And "Cheers, driver".
- **P3. "Wave it down":** Doze at the stop (F19) wakes you with "Your 866 is 2 min away: wave it down".
- **P4. A little te reo Māori:** "Mōrena" in the morning, "Kia ora" otherwise, "Ka kite" when you get off. Te reo as
  the first extra language (F38).
- **P5. The sleep stats card:** "I slept 14 h on AT buses in November" as a shareable image (F30). No map, no
  stops. The thing people post, and the way he posts about Nodstop.
- **P6. The privacy promise as the brand:** "Your location never leaves your phone" on the first screen, the Play
  listing and the post.
- **P7. Kind Auckland humour, rarely:** a cheeky line on "You're awake" now and then ("Four seasons in one day:
  jacket?"), the way each region gets its welcome joke. Never on a ring that went wrong.

## Done
- [x] **F40. Measure the ride on the bus's road; wake by time or distance (2026-11-28, Run 14).** "Show accurate bus
  route & walk routes… accurate bus time, and walk time… remaining time until arrival… alarm me x minutes before stop,
  or x m before my next stop. Just those two. (no more circle)."
  - Each stop: Wake me → Time (45 s, 1–5 min, or a slider) or Distance along the road (200 m–1.5 km, or a slider), on
    Set a stop and by tapping the stop on the trip map. The circle is gone.
  - On a bus Plan a trip knows, the trip rides on its road from the timetable: the distance left, the time left at
    today's pace against the timetable, stops left, and where a distance wake rings on the map.
  - Plan a trip's walks stay with the route: dotted on the trip map, "Walk 5 min" in the journey, "Home about 8:07".
  - DESIGN §2.4, §2.6, §2.7; `CourseTest`, `CourseRideTest`, `DistanceWakeTest`, the invariant on the road.
- [x] **F25. "Where to?" on Now (2026-11-24).** Under your routes, "Where to? · A one-off trip, from one search"
  opens Plan a trip with the destination field ready (the same planner as Routes → Plan a trip).
- [x] **F1. Ride report (2026-11-24).** Now's "Last trip" says how long before each stop it rang: "Rang 42 s
  before Smales Farm" (or "after reaching"), from the trip log's ring and the bus reaching the stop (`TripVerdict`).
- [x] **F27. Departures board (2026-11-24).** Routes → Departures: search any stop by name or number, then every
  route and direction leaving it in the next hour, "866 · Britomart / 3 min · 7:51 · 8:02", from the timetable,
  refreshed each minute. With the AT key, each row's next bus by AT's time, "5 min live · 7:51" (2026-12-07).
  `Departures.board`, `BoardText`.
- [x] **F8. Suggest the right ride from use (2026-11-24).** Now preselects the route you start most at this time
  (as before) and each route's line leads with its bus's next two: "866 7:43, 7:51 · Smales Farm, then Symonds St",
  redrawn each minute, from the same once-a-day departures the widget uses (`TransitData.todayDepartures`).
- [x] **F15. Arrival time at the destination (2026-11-24).** "should be simple." "Work about 8:22" on the trip
  sheet while buses are still to come, from the journey's own times (the timetable for the buses still to come;
  nothing when it doesn't know one). `JourneyText.arrival`, `ArrivalTextTest`.
- [x] **F16. Share my arrival (2026-11-24).** "nice. medium-high prio." Trip sheet ⋯ → Share my arrival: the share
  sheet with one line, "On the 866, at Symonds St about 8:22 · Nodstop" (the sheet's own time). Text only, never a
  position or a link, only on a tap (`ShareArrivalText`, `ShareArrivalTextTest`, `NotifyIsolationTest`). Not on the
  widget yet.
- [x] **F33. While You Slept: the message summary only (2026-11-24).** "message summary. We'll find ways to use AI…
  later."
  - The alarm screen and "You're awake" show the plain digest; Settings shows no model. The model, its import, the
    Briefing lab and the tones are under Debug only. No trip loads a model unless Debug → "Use the model on trips"
    is on (off by default; `TripModelTest`). W1–W6 and their tests unchanged.
- [x] **F30. Sleep stats (2026-11-24).** "amazing. High prio (exclude phone on time)."
  - Now: "You slept 14 h on the bus this month" / "3 h 20 min this week · last ride 25 min". Only time on a trip
    with the screen off counts. Counts from the trip logs on the phone, nothing sent. P5 (sharing it) is still open.
  - The trip log now has the screen's state (`scr`), so it counts from the first trip after this update.
    DESIGN §4 "Sleep on the bus", `SleepTest`, `SleepTextTest`, screenshot `now-sleep`.
- [x] **F10. Home screen widget (2026-11-24).** "that'd be amazing. high prio."
  - No trip: the route Now would pick and its next two buses, "To work · 866 7:43, 7:51", with **Start** (opens the
    app to start it, as the tile does). Riding: "Smales Farm · 6 min · alarm 7:45" with **I'm off this bus**, the
    notification's own action, redrawn with the notification.
  - RemoteViews, no new dependency. Home screen only, so the notification's unlock rule holds. DESIGN §5 Widget,
    `WidgetTextTest`, `WidgetResourcesTest`.
- [x] **The missed ring at the first stop (2026-11-23).** "It didn't ring again… It rang fine on 2nd stop."
  - The start-of-trip leg pick could skip stop 1 because of a learned ride for stop 2 that began at home. Every
    such trip taught it the same again.
  - Fixed three ways:
    - the pick never skips a stop that's still ahead on that ride;
    - a stop's learned ride starts after the previous stop;
    - a skipped stop the bus comes up to rings at once.
  - Tests in `StartAnywhereTest`.
- [x] **The trip map shows the stops to come.** The current stop's circle is strong, later stops are faint, and
  stops behind you aren't circled.
- [x] **A scale bar on the trip map.**
- [x] **After changing buses, the map frames you and the next stop again.**
- [x] **Walking along real footpaths (2026-11-23).** OpenStreetMap's paths around each end, by Overpass, cached
  30 days. Real walks near Auckland City Hospital were 1.4–2× the straight line.
- [x] **F39. Every walk follows the footpaths, on the map too; the straight line is the last resort (2026-11-23,
  was item 27).** "Make it match. Find a way. No nos. The fallback is last last last resort."
  - The map draws each walk along the paths it measures. Walks between buses follow the footpaths too, and a
    change the real walk can't make isn't offered.
  - A stop the paths can't reach can't be walked to. Places up to 250 m from a street still walk, and a lane
    that leads nowhere doesn't trap a walk. Trunk roads with footpaths count, and plazas are crossed.
  - Sources, in order: the cache, Overpass and two mirrors, the old cache, FOSSGIS's foot router. Only then
    the straight line, saying "about". Home, work and change stops are fetched ahead.
  - CI fetches real paths with retries and fails rather than skips. It compares walks near Auckland City Hospital
    with the foot router, and plans Britomart → the hospital (`RealWalkTest`). DESIGN "Plan a trip".
- [x] **The alarm and "min left" agree.** The sheet shows both, labelled: "Alarm about 7:58 at your 400 m circle ·
  stop ~8:02". Live AT arrival times come with item 1.
- [x] **Arrive by is remembered** for work and home ("To work" arrive by 8:30, set once).
- [x] **Alarm sounds.** Beeps, Chime, Rising, or your own mp3/wav/m4a (the first 20 s loop). The beeps
  if your file can't play. "Try it" is a real test ring.
- [x] **Pūkeko is back, from real recordings (2026-11-23).** A morning chorus that loops, with screams at
  random on top, different every ring.
- [x] **Say when a trip starts past a stop.** "Started past Smales Farm", with **Start at Smales Farm**.
