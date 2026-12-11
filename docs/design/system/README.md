Sleepers is an alarm for sleeping on the bus. Its design follows what the most-used apps share: black and white, the phone's own typeface, one button per screen, plain lists, a full-screen map with a sheet over it, and an alarm that looks like the phone's clock. Its one bit of character is the pūkeko on its icon. When in doubt, take something away.

## Rules

- **One button per screen.** `primary` on `bg`, full width, at the bottom, in the thumb's reach, and its words name what it does ("Start To work", not "Start"). Everything else is a list row, a chip, a pill or a link.
- **Everything you can tap looks tappable** (Tae, 2026-12-10: "the buttons are not obvious"; `docs/design/user-path.md`). A choice you pick between is a chip (`RouteChip`): `fill` with its icon; picked, it's filled `primary`, and the screen answers at once (Now's map moves to the route). Search on a map is a `MapSearchBar`, which looks like a field.
- **Lists, not cards.** Rows sit on `bg`, divided by `line` hairlines, at least `row` tall: a `row` title and a `secondary` second line. A chevron (`faint`) means it opens; a pill (`fill`) means it acts.
- **One kind of link.** A text action that isn't the screen's button ("Skip", "Not now", "Add a stop") is `LinkButton`: `button` type in `fg`, no underline, at least `tap` tall. Centred under a button, left-aligned in a list.
- **Colour is information, so there's almost none.** `fg` and `muted` on `bg` do all the work. `accent` (orange) means one thing: a trip is live (the dot that leads the trip sheet and Lights out, the alarm's hold ring, the trip notification and its progress bar). `danger` means something needs you, always in words ("GPS lost. Alarm at 7:44 at the latest."). The map's blue is the map's: your route and your location dot, as in Google Maps.
- **Dark is true black** (`bg` #000 in Dark), for a dark bus at night. A trip is always dark, from Start until it ends ("Lights out", `docs/design/lights-out.md`), and so are the alarm and the screen after it.
- **Every screen about a place shows the map.** Now, idle, is the map with a sheet, like riding: you, your route, "Where to?" on top, your routes in the sheet.
- **The map is the screen while riding.** The route in `fg`, your stop as an `fg` pin with your circle as a faint `fg` ring, you as the standard blue dot. One sheet (`radius-sheet`, `shadow-sheet`) holds the words: "Get off at", the `stop`, the `figure` line, the alarm line, one button.
- **Type:** Roboto Flex (the system's Roboto on the phone). `title` for screens, `stop` for where you get off, `figure` for time and distance, `alarm` only on the ring. Nothing on a riding or alarm screen is smaller than 15px.

## Brand

- **The name is Sleepers**, with a capital S, set in the phone's own font like everything else (bold where it stands with the icon). In code it is `Brand.NAME`, never typed out. Never "Nodstop" (`ArchitectureTest`).
- **The icon is a pūkeko nodding off**, white tail and red shield, violet-blue, on `brand-night`. It comes only from `docs/design/gen_icon.py`'s drawables: never redrawn, recoloured, stretched, outlined or put on another background. Where the system draws it in one colour (status bar, notifications, Quick Settings, themed icons), it is the silhouette with the eye cut out (`ic_tile`, `ic_launcher_monochrome`).
- **The bird appears in few places, so it stays special** (the owner picked these, 2026-12-01): the launcher, the splash, the system's one-colour places, the Play Store, and inside the app:
  - asleep, as `BrandMark`, where the app says who it is: the first screen of a first run (`BrandRow`) and the about line at the foot of Settings;
  - asleep, on the sleep card you share from Now (`SleepCard`), above "I slept" (Tae, 2026-12-02), and beside your sleep on Now's map (its chip, Tae 2026-12-10: "hints of Pukeko");
  - awake (`BrandMark(awake = true)`): beside "Pūkeko" in Alarm sound (his own recordings), next to "Now" after "I'm awake", and on the card on Now after the trip ("You slept 23 min"): the icon's bird sleeps, and wakes with you;
  - as you on the trip map (ROADMAP G7), on Now's map and on the first run's map of home and work: `ic_marker_foot` on foot (the awake bird in a disc, under Google's blue halo and heading beam) and `ic_marker_bus` once you're on the bus (asleep, in a rounded square: the bus window). Every other map keeps Google's blue dot;
  - as footprints: a walk in the trip and plan lists is a trail of three-toed pūkeko prints (`Footprints`, in `faint`), not a dot and a line, and so is "Leave in 4 min" on Now. The map's walking line stays Google's.

  Never on the ring itself: nothing stands between you and "I'm awake" (`ArchitectureTest`).
- **The bird's colours are the bird's.** `brand-night`, `brand-violet`, `brand-red` and `brand-white` are for the icon, the map markers and `BrandMark` only. Screens never use them for text, buttons, states or the map, and the bird never takes `accent` or `danger` (`TokensTest`, `ArchitectureTest`).
- **Kiwi, lightly.** Warmth lives in the few lines that are about the app or the region ("Kia ora, Auckland…", the region jokes, the about line), never in instructions or alarms. Te reo place and bird names keep their macrons: Tāmaki Makaurau, pūkeko.

## Words

- Talk to the rider as "you", in short plain sentences. "Get off at Harbour St". "Alarm about 7:45". "Hold to stop".
- Say the outcome, not the mechanism: "Buzz on Mute", not "Do Not Disturb access". "Quiet other notifications", not "Interruption filter".
- Problems say what still happens: "GPS lost. Alarm at 7:44 at the latest."
- No emoji, no exclamation marks. Times as on a clock (7:45); estimates with "about".

## Icons

Thin outline icons (1.8px stroke, round caps) at 24px, drawn in `fg` or `muted`: a target (where you are), Routes (a route line), ≡ (Routes and settings), back, chevron, bell, locate, search, plus. No filled icons. There is no tab bar (`docs/design/lights-out.md`). The pūkeko is the app's icon, not one of these: it never stands in for an action.
