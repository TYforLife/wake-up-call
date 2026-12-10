# Roadmap

What a person asleep on the bus needs, what Sleepers gives them today, and what comes next now that the map and the
routing are Google's (2026-12-01). The how of each "next" item is a step in `docs/PLAN.md` (Run 16 G-steps) or a
feature in `docs/BACKLOG.md` (F-numbers).

Tae (2026-12-01): "Let's fully utilize the capabilities of the Google maps API… I want 100% accurate bus routes,
timing, walk routes, as well as highlighting correct sections, waking me up with distance or time configuration, as
well as UI tweaks, such as showing me as Pukeko on the icon." Then: "think in terms of the product owner lens, and
think of what the people sleeping on the bus will need, and how our app will provide that."

## Who it's for, and the promise

Someone who rides the same bus most days and would rather sleep than watch for their stop. They're tired, often in
earbuds, and wake up groggy. The promise (BACKLOG "The goal"):

> **Fall asleep on the bus, and trust that you'll wake up 30–60 s before your stop. Every time.**

Accurate maps and routing are how that promise is kept. On their own, they aren't the product. What sleepers need,
in the order it matters to them:
1. **Never miss the stop.** An early wake is a small cost; a missed stop is a ruined morning.
2. **Believe it, so they actually sleep.** That belief comes from seeing it work, one ride at a time.
3. **No effort.** The fewer taps, the better: no typing, no remembering, one tap or none.
4. **Wake up knowing where they are,** and what to do next.
5. **Get from the bus to where they're going** without thinking.
6. **Privacy and battery.** Their location stays theirs, and the phone lasts the day.

**Rules that don't move** (CLAUDE.md):
- Google's data, like AT's, may only make an alarm **earlier**, never later.
- GPS and the dead-man's switch ring even when Google or AT can't be reached.
- Google's points are kept 30 days at most and never stored in the app or this repo (Maps Platform Service Terms §18.3,
  §20.3).

**"100% accurate", honestly.** No single source is perfect, so each is cross-checked:
- **The bus's road:** AT's own route shapes. Google's Auckland transit data comes from AT's feed too, so Google's roads
  are a check, not a replacement.
- **Timing:** AT's live prediction for the very bus you're on. Google's traffic can only pull the alarm earlier.
- **Walks:** Google's walking routes, with OpenStreetMap's footpaths as the fallback.

## The ride, moment by moment

Each moment lists what the rider needs, what Sleepers does today, and what comes next. The data source for each next
step is in brackets.

### 1. Before leaving: "Which bus, and when do I go?"
- **Today:**
  - Plan a trip from AT's timetable, offline, with transfers: leave now, leave at, or arrive by.
  - Home and work by address, and your recent places, so a repeat trip needs no typing.
  - It suggests the route you usually take at this time, with its next two buses on Now.
  - It shows a list of rides like Google's, with a map.
- **Next:**
  - ✓ **G11. Search Google's places** ("Commercial Bay", a café, a friend's street) with autocomplete [Places], once
    Places API (New) is on the key; the phone's address search until then.
  - ✓ **G12. Plan a trip checked against Google's transit route**, to catch a better ride or a wrong stop [Routes, transit].
  - ✓ **"Leave in 4 min for the 7:42"** on Now, timed by Google's walk to the stop and AT's live departure, only when
    you're where the walk starts [Routes walking, AT]. F43; as a notification: Tae's call.

### 2. At the stop: "Is my bus coming? Can I shut my eyes now?"
- **Today:**
  - "Walk 2 min to Queen St · NX2 due 8:09, then 8:12 · live", "… or the 82 at 8:05" when another bus gets you
    there first.
  - ✓ **G8.** The coming bus on the map, and Google's traffic.
  - ✓ **F19. Doze at the stop:** one buzz when your bus is about 2 min away (1–5 min, or off): "Time to stand and
    wave it down".
  - "Still waiting for your bus?" after an hour, so a forgotten trip doesn't drain the battery.
- **Next:**
  - ✓ **F20. "Your bus is cancelled"**, with the next option, and one buzz [AT].

### 3. Getting on: "Did it notice? Did I get on the right one?"
- **Today:**
  - One tap on Start.
  - It knows when you've boarded.
  - It matches you to the AT bus riding with you.
  - "Started past a stop" is offered.
- **Next:**
  - **F9. The trip starts by itself** at your usual stop and time, with zero taps.
  - ✓ **"On the NX2 ✓"** once AT matches you to the right bus; "You're on the 82. It doesn't stop at …" on the
    wrong one; and without AT, "Off the 866's road · right bus?" (F45).

### 4. Falling asleep: "Will it really wake me?"
- **Today:**
  - The trip sheet says when the alarm is aimed ("Alarm about 7:58").
  - The ride report says how early it rang last time.
  - Sleep stats.
- **Next:**
  - ✓ **One line of trust on the lock screen:** "Smales Farm in 6 min" / "Wakes you 400 m before · about 8:12".
  - ✓ **F2. Ready check:** "No earbuds: it'll only vibrate" and the battery line above Start; the ring sets its own
    volume.
  - ✓ **G6. The right sections on the map:** the road ridden fades to grey, the road ahead stays blue, and every stop
    to come is a small dot.
  - ✓ **G7. You as the pūkeko**: awake on foot, asleep in the bus's window.
  - ✓ Tap the sheet's alarm line to change when this stop wakes you.

### 5. Asleep: the app does the work
- **Today:**
  - Distance, time and stops left along the bus's road.
  - Past rides calibrate the time.
  - AT's live arrival.
  - The dead-man's switch.
- **Next:**
  - **G10. Today's traffic** when AT's live feed is missing. A car is never slower than the bus, so this only makes the
    alarm earlier [Routes, traffic]. Not yet (2026-12-07): a car's time alone would usually ring minutes early; it needs
    a measured allowance for the bus's stops from real rides first.
  - **G3. The road checked against Google's roads**, used only where a stop moves more than 50 m [Roads].
  - **F17. Battery saver:** slower GPS far from the stop, once F48's numbers say it's needed. ✓ F48: each trip's
    battery use on Now ("Used 4% battery · in 38 min").

### 6. Waking up: "Where am I? Is this my stop?"
- **Today:**
  - Each stop wakes you by time ("2 min before") or by distance ("400 m before"), changed on Set a stop or by tapping
    the stop on the map.
  - The ring escalates in your earbuds and buzzes.
  - Hold the volume key for "I'm awake".
- **Next:**
  - ✓ **F44. The wake screen answers "where am I":** "300 m · your stop is next · Press the bell", and a still map of
    you and the stop. The Street View photo is on the wish list.
  - ✓ **G9. Drag where it wakes you** along the road on the map.
  - ✓ **F6. "1 stop"** before yours, as a wake choice.
  - **F4. Stop the alarm from the earbuds:** waits for a design that can't be done asleep.

### 7. Missed it anyway: "Get me back"
- **Today:** "I'm off this bus" from the notification. After "You passed your stop", Get back to it from Plan a trip;
  after a missed or cancelled bus, **Other ways from here** (F22, 2026-12-07). "You passed Symonds St, 300 m back"
  (2026-12-10).
- **Next:** **F22 + F23.** If you go past your stop, it says so at once and tells you the fastest way back, such as
  "Get off at the next stop: walk 6 min back, or the 82 back in 4 min" [Routes, transit and walking; AT live].

### 8. Off the bus: "Which way now?"
- **Today:**
  - Walks are dotted on the trip map.
  - "Home about 8:07".
  - Share my arrival.
- **Next:**
  - ✓ **G2. Google's walking route and time** from the stop to where you're going, or to your next bus [Routes, walking].
  - ✓ **F21. Transfer guide** in the notification: "Walk 2 min to Queen St · NX2 due 8:09".
  - ✓ On "You're awake": "Tag off your HOP card. Then walk 2 min to Queen St for the NX2 at 8:12", or "Then a 6 min
    walk" at the last stop.
  - ✓ **F31. Weather at your stop:** "Light rain, 14°" on You're awake, from Open-Meteo (free while Sleepers is free).

### 9. After: "Did it work?" (belief)
- **Today:**
  - The ride report ("Rang 42 s before").
  - Sleep stats.
  - The after-trip verdict.
- **Next:**
  - ✓ **A weekly line** on Now: "This week: 12 stops, all woken in time · 41 s before your stop on average". This is
    evidence, and it stays on the phone.
  - ✓ **F47. The sleep card:** "I slept 14 h on the bus in November" as an image to share.

## Build order (product owner's call)

The order comes from the promise first (never miss, believe it), then effort, then delight.

| Order | Step | Why now | Cost: 1 user → 10,000 |
| --- | --- | --- | --- |
| 1 | **G6** right sections ✓, **G7** pūkeko ✓, **G8** coming bus and traffic ✓ | Cheap, visible, and the map is what makes people trust the app | $0 → $0 |
| 2 | **F44** wake screen ✓ (the photo waits for Tae): "where am I", with a photo of the stop | The moment the whole app exists for | Street View is billed per view: $0 → several thousand dollars a month at 10,000 riders (a map snapshot is the free option) |
| 3 | **G2** Google walks, then **F21** transfer guide (F21 ✓ on today's walks) | Off the bus without thinking | $0 → about $1,100 a month |
| 4 | **F22 + F23** missed stop: the way back (started: "or the 82 at 8:05" ✓) | Turns the worst case into a 5-minute detour | $0 → about $100 a month (rare) |
| 5 | **F9** auto start, and **"You're on the NX2 ✓"** (the tick ✓, the wrong-bus warning ✓) | Zero taps | $0 → $0 |
| 6 | **G9** drag the wake ✓, **G10** traffic, **G3** Roads | Fine-tuning accuracy | $0 → capped |
| 7 | **G11** places, **G12** Google transit check, **F43** leave-now nudge | Planning comfort | $0 → about $1,300 a month |
| Before public | **G5** relay: nobody needs their own key | Required for strangers | about $5–10 a month |

While Tae is the only rider, everything here costs $0. The trial can't charge him, so the caps go on when he upgrades.

## What Google can't do here

- **Live bus positions and predictions:** Google doesn't offer them to apps. AT's feed stays the live source (F13).
- **An offline map (F18):** Google's terms forbid downloading its map ahead of time. The ring never needs the map.
- **Turn-by-turn navigation:** Google's terms forbid recreating Google Maps' navigation, and Sleepers is an alarm.
- **Keeping Google's routes:** at most 30 days on the phone or the relay. Never in the app download or this repo.
