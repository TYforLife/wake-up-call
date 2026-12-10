# The user path, redesigned (Run 17, owner 2026-12-10)

Tae: "I hate the landing page, no map, no visual things, and the buttons are not obvious, and clicking is not
intuitive. Fix all. Make the application 100k download worthy in NZ." Then: "First plan the entire user path."

This is that plan: every step a rider takes, from the first open to the day after, what's wrong with it today, what
the best transport apps do there, and what changes. The build order is at the end, and `docs/PLAN.md` Run 17 tracks it.
The ring, the dead-man's switch and "never later" don't change (`CLAUDE.md`).

## What the best apps do (benchmarks)

| App | What it gets right | What we take |
| --- | --- | --- |
| **Transit** | Opens on a map of where you are, with the lines near you and their real-time waits underneath, big. Its value is "less uncertainty" ([MacStories][transit1], [Pratt][transit2]). | The landing is a map with you on it, and the wait is the biggest number. |
| **Citymapper** | "Get me home" and "To work" are one tap. Critics call its home screen cluttered ([Econsultancy][cm1], [Pratt][cm2]). | The likely trip is one tap; everything else stays out of the way. |
| **Uber** | Rebuilt around one question, "Where to?", with shortcuts that predict where you're going, so most rides start in one tap ([Uber][uber1], [Uber 2023][uber2]). | "Where to?" is a search bar on the map, not a list row. |
| **Google Maps** | The map is the screen; a sheet holds the words; Home and Work are chips. Tae's own reference (`OWNER.md`). | Now idle looks like Now riding: map and sheet. |
| **AT Mobile** | About 300k monthly users, but reviews and RNZ hit loading, login and disruption accuracy ([RNZ][rnz]). | Show the bus that's coming from AT's feed; never a login. |
| **Bus alarm apps** | Reviews praise "it just went off"; they punish failing to ring, ads, confusing setup and paywalls ([OmniBuzz][omni], [Don't Miss the Stop][dmts]). | Setup stays short and the ring stays sacred. |
| **Duolingo** | One recognisable character with a range of moods; simple shapes ([Duolingo][duo]). Guilt nudges irritate in a utility. | The pūkeko is a companion in a few places that mean something, never a nag. |
| **Material 3 Expressive** | Google's eye-tracking study: bigger buttons and clear containers cut the time to find the key action by seconds ([Google Design][m3e]). | Tap targets look like tap targets: filled tiles, icons in discs, the button names the action. |

## The rules this plan adds

1. **Every screen shows where you are.** If a screen is about a place or a trip, it has the map (Google's).
2. **Every tap target looks tappable.** A choice is a tile with a fill and a clear selected state; a row that opens
   has its icon in a disc and a chevron; the screen's one button names what it does ("Start To work", not "Start").
3. **A tap answers at once.** Picking a route redraws the map; starting shows the trip; nothing waits silently.
4. **The likely thing is one tap; anything else is two.** Count taps on every flow (`OWNER.md`).
5. **The pūkeko keeps you company, and the screens stay black and white.** See "Pūkeko hints".

## The path, step by step

Taps count from the launcher icon.

### 1. First open (Home and work)
- **Today:** "Where's home?" with the bird's logo, a search box and three rows on a white page. Half the screen is
  empty. You can't see where you picked.
- **Change:** a map sits above the search, centred on Auckland and, once you pick, on your place, with a pin. "Where's
  work?" shows home already on it, so the second pick reads as a line across town. The sleeping pūkeko and "Kia ora"
  stay at the top on the first screen only.
- **Taps:** unchanged (type, pick; type, pick).

### 2. "So it always wakes you" (Setup)
- **Today:** one list of checks and Continue. It works; the rows look like text.
- **Change:** each check's icon in a disc, done ones ticked, a "2 of 4" line on top. No new steps.

### 3. Your first ride (To work, From work)
- **Today:** Plan a trip's choices are text rows; the map shows only in a ride's detail.
- **Change:** the map is on top and shows the choice you tap; tapping another redraws it. "Use this" stays the one
  button.

### 4. Every day: open the app (Now, idle). The landing page.
- **Today:** "Good morning", "Where are you riding?", radio rows, "Other ways", "Where to?", and a black Start under
  half a screen of white. No map. Picking a route then pressing Start is two taps, and the radio doesn't look like
  it does anything.
- **Change:** the same shape as the riding screen, so the app feels like one thing:
  - **Map, top half:** you (the pūkeko on foot, as on the trip map), the picked route: the walk to your stop, the bus's
    road in route blue, where you get off, and where you're going.
  - **On the map:** a "Where to?" search bar at the top, like Google Maps and Uber; your sleep this week as a small
    chip with the sleeping bird.
  - **Sheet:** your routes as tiles. Each has its name, where it gets off, and the next bus as the biggest thing on
    it ("4 min", "7:42"). The picked one is filled and ticked, and the map shows it. "Leave in 4 min for the 7:42" with
    footprints, then **Start To work**.
  - Problems go to the top of the sheet in words ("1 thing to set up"), as today.
- **Taps:** the likely route: 1 (Start). Another: 2 (its tile, Start).

### 5. At the stop, waiting (Now, riding, before the bus)
- **Today:** the trip map and "Get off at" from the first second. The coming bus shows on the map (G8).
- **Change:** until you board, the sheet's big line is the wait: "866 in 3 min", with the walk if you're still
  walking. Then it turns into "Get off at". The coming bus is already on this map (G8); Now's idle map gets it here
  too, from the same AT vehicle feed.

### 6. On the bus, dozing
- **Today:** good (map, sheet, notification, lock screen). Keep it.
- **Change:** none beyond the sheet's buttons following rule 2.

### 7. The ring
- **No change.** Nothing stands between you and "I'm awake" (`ArchitectureTest`).

### 8. Awake, getting off, changing buses
- **Today:** "Now" with the awake bird, then the next bus. Keep it.

### 9. After the trip (back on Now)
- **Today:** up to three separate blocks: "Last trip" verdicts with OK, "How was the ring timing?" with three pills
  per stop, and sleep and rings rows. Easy to miss, slow to clear.
- **Change:** one card at the top of the sheet: the awake pūkeko, "You slept 23 min. Woke 48 s before Harbour St.",
  the rating as three big buttons, and Share. It clears itself after you rate or close it.

### 10. Routes
- **Today:** "Plan a trip", "Departures", then route names on white.
- **Change:** each route shows a small picture of its map (Google's lite map, cheap), the next bus, and its tile
  opens the route. "Plan a trip" becomes the same search bar as Now.

### 11. Settings
- **Today:** a plain list. It works.
- **Change:** icons in discs, sections with short headers. Lowest priority.

## Pūkeko hints: options, and the pick

| Option | What it means | Why not / why |
| --- | --- | --- |
| **A. A companion where it means something (the pick)** | The bird is *you* on Now's map as on the trip map; it sleeps on your sleep chip and wakes on the after-trip card; it says "Kia ora" on the first screen; footprints mark every walk. Screens stay black and white. | Keeps the look Tae approved ("Looks bloody amazing") and the brand rule that keeps the bird special, while it shows up every day. |
| B. The bird's colours in the UI | A violet Start button, red-shield accents. | The violet fights the map's blue (which means *your route* and *you*), and the red reads as danger. |
| C. A mascot with moods everywhere | Duolingo-style reactions and nudges. | A sleeper wants calm; nags in an alarm app irritate, and the ring must stay plain. |

## Build order (one PR each, merged when green)

1. **P1. Now is a map** (step 4), with the tap rules (rule 2) in the shared components it needs. The biggest change,
   first, because it's the page Tae hates.
2. **P2. After the trip, one card** (step 9).
3. **P3. Waiting at the stop** (step 5).
4. **P4. First open with a map** (step 1).
5. **P5. Plan a trip, map on top** (step 3).
6. **P6. Routes with their maps** (step 10).
7. **P7. Setup and Settings rows** (steps 2 and 11).

Each PR updates `docs/design/system/README.md` and DESIGN §5 where it changes a rule, and its screenshot tests.

[transit1]: https://www.macstories.net/reviews/transit-is-still-the-best-designed-transit-app-on-the-iphone-in-2024/
[transit2]: https://ixd.prattsi.org/2026/02/design-critique-transit/
[cm1]: https://econsultancy.com/six-features-to-appreciate-about-citymappers-ux/
[cm2]: https://ixd.prattsi.org/2026/09/design-critique-citymapper/
[uber1]: https://www.uber.com/newsroom/newriderapp
[uber2]: https://www.uber.com/newsroom/were-redesigning-the-uber-app-just-for-you
[rnz]: https://www.rnz.co.nz/news/top/560901/auckland-transport-urged-to-do-better-in-managing-unplanned-transport-disruptions
[omni]: https://apps.apple.com/us/app/omnibuzz-bus-alarm/id1076106050
[dmts]: https://play.google.com/store/apps/details?id=br.com.rf.ndnp
[duo]: https://design.duolingo.com/writing/duo
[m3e]: https://design.google/library/expressive-material-design-google-research
