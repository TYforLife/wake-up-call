# Lights out: how Sleepers lands and feels (PLAN Run 18)

Tae, 2026-12-11: "I like the design but not so much of user experience… dont think anything got improved. Change how
the app feels and lands." Run 17 (`user-path.md`) put the map back and made buttons look tappable, but it kept the
model: three tabs, and a landing that grew a line for every feature. This round changes the model.

The whole process, with every idea and how it was scored, is on a Claude Design canvas (private to Tae until he shares
it): https://claude.ai/artifact/3E11NhpQNgt8ZwfcUJ78FQ. The final screens' artboards are in `v3/src/`, rendered to
`v3/<id>.png` for `compare.py`.

## Why Run 17 didn't land

1. It changed the layout, not the model: the same three tabs and the same pile of lines.
2. Up to 15 things on the landing: greeting, two chips, tiles per route with a figure each, Other ways, a setup row, a
   trip still on, the after-trip card, Leave in, the battery, the earbuds, Start, the 45 s hint, the demo row.
3. Nothing changes when you fall asleep: the riding screen is the landing with another sheet.
4. Whether it will wake you was spread over four places (setup row, battery line, earbuds line, the hint).
5. Three tabs for an app with one job.

## Four ideas, scored

Each idea was drawn for the eight moments (open, start, at the stop, asleep, ring, change buses, arrive, manage) and
scored 1–3 on: one tap to start, map first, trust at a glance, a mode for sleep, few words, Google-like, the pūkeko in
its place, and nothing new to learn.

| Idea | What it is | Score |
| --- | --- | --- |
| A, The Clock | The app as an alarm clock: one huge time | 18 |
| B, Maps mode | Google Maps' navigation, bus by bus | 16 |
| C, Your day | A day timeline, the trip as one entry | 15 |
| **D, Lights out** | **Light to plan, black once you start: the trip is a night mode** | **23** |

D won, taking A's one big line per moment, B's Google map furniture and C's proof of the week.

## The decisions

- **No tab bar.** Now is the one screen. Routes and settings is one page behind ≡ beside "Where to?" (and ⋯ on a trip).
- **Land: one card at a time**, in this order: a trip still on, the last trip until Done ("Morning"), the likely trip.
- **The likely trip** is: your routes as chips; one big line saying what to do next ("Leave in 4 min" where the route's
  walk starts, else "866 in 4 min"); one line under it; one trust line; Start <route>; "Other ways" as a link.
- **One trust line**, in this order: setup that stops the alarm reaching you (red, opens Setup), a route that can't
  start (red, the button becomes "Finish <route>"), the battery, power saving or no earbuds, else "Ready to wake you
  before Central Station, then Harbour St" with a tick.
- **Lights out.** Start turns the screen black for a moment: the live dot, "To work is on", "Sleep well.", and the stops
  it will wake you before. Then the trip fades in under it.
- **Ride: always at night**, from Start until the trip ends, whatever the phone's theme: Google's night map, the
  true-black sheet, white status bar icons. It is the "trip is live" mode; the orange dot leads the sheet.
- **Asleep, the alarm leads.** On the bus the sheet says where you get off, then "Alarm about 7:45" as the big line;
  how far and when the stop is are a small line under it. No countdown to watch (OWNER.md, 2026-11-23).
- **Unchanged:** the ring and the awake screen, the alarm itself, the map's look, the design system's colours and the
  pūkeko's places.

## Screens

| Mockup id | Artboard | In the app |
| --- | --- | --- |
| `now-leave` | F01 Land | `NowIdle`, likely trip, `LandText` |
| `now-last-trip` | F02 Land after a ride | `NowIdle`, `AfterTripCard` |
| `now-not-ready` | F03 Land with something to fix | `NowIdle`, red trust line |
| `lights-out` | F04 Start | `LightsOutScreen`, `NowTab` |
| `riding-waiting` | F05 At the stop | `NowRiding`, `TripSheet` |
| `riding` | F06 Asleep | `NowRiding`, `TripSheet` |
| `transfer` | F07 Changing buses | `NowRiding`, `TripSheet` |
| `gps-lost` | F08 GPS lost | `NowRiding`, `TripSheet` |
| `menu` | F11 Routes and settings | `MenuScreen`, `MenuHost` |

F09 (the ring) and F10 (awake) are the v2 `ring` and `awake` mockups, unchanged.

## Checked by

`LandTextTest` (the card's words and the trust line's order), `ArchitectureTest` "one screen with no tab bar, and
every trip at night", and the screenshots above, recorded in CI and paired with these mockups by `compare.py`.
