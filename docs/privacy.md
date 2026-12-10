# Sleepers privacy policy

Last updated: 29 November 2026

**Your trips never leave your phone.** Sleepers is an alarm that wakes you before your bus stop. Your GPS track during a
trip, your stops, learned rides and settings are kept only on your phone. Sleepers has no account and no server. It
doesn't send any of that to us or to anyone else, and it doesn't back it up to the cloud or copy it to a new phone.
The one exception is planning a trip: its start and end points go to public map services to find the walks (below).

## What stays on your phone

- **Location.** GPS is used only while a trip you started is running, to know when to wake you. Positions are kept in
  that trip's log in the app's own storage.
- **Your stops, routes, learned rides and walking pace.** Kept in the app's own storage.
- **Chat notifications (While You Slept, off unless you turn it on).** During a trip, Sleepers can read your chat
  notifications to show what you missed on the alarm screen. They are kept in memory only. They're never saved,
  logged or sent anywhere, and they're gone when the trip ends.
- **Logs.** Trip logs stay on your phone. They leave it only when you tap Share and pick where they go, and the
  default share hides your location.

## What goes over the internet, and what it reveals

Sleepers makes only these requests. None of them carries your name, an account or your trips:

- **The map** is Google's (Maps SDK for Android). Google sees your IP address and which map area is loaded. Its SDK
  also sends Google your phone's model and Android version, crash reports, and an ID of its own that counts daily
  users ([Google's list](https://developers.google.com/maps/documentation/android-sdk/play-data-disclosure)). Your
  position, stops and trips are drawn on the map on the phone; they aren't sent to Google.
- **Plan a trip.** The planned trip's start and end points go to OpenStreetMap services to work out the walks. If you
  start from where you are, that start point is your current position. Two services are used:
  - Footpaths from Overpass (overpass-api.de, or its mirrors overpass.private.coffee and maps.mail.ru), for an area
    about 2 km across around each point.
  - Walking routes from FOSSGIS's foot router (routing.openstreetmap.de), for the exact points and the stops near
    them.
  - When you open a ride, each of its walks goes to Google's Routes API (routes.googleapis.com) for Google's walking
    route: the walk's two ends only (a stop, or where you start or are going, which can be home, work or your current
    position), with the app's own key. Google's answers are kept on the phone for 30 days at most, then deleted.
  - Each plan also asks Google's Routes API for its own bus ride between the same start and end points at the same
    time, to say when Google finds a better one. Its answer isn't kept.
- **Searching for a place** (Plan a trip, Home and work). What you type goes to Google's Places API
  (places.googleapis.com), limited to the Auckland region, and the place you pick is looked up there for its position.
  Google's position is kept with the place for 30 days at most: home and work are looked up again before then. Without
  an answer from Google, what you type goes to your phone's own address search (Android's Geocoder) instead.
- **The weather at your stop.** When an alarm wakes you, Sleepers asks Open-Meteo (api.open-meteo.com) for the
  weather at the stop's rough area, rounded to about 1 km, to show it on "You're awake".
- **Google Maps short links** (maps.app.goo.gl) that you paste or share into Sleepers are opened with Google, to turn
  them into a place.
- **Live buses (only if you add your own Auckland Transport key in Settings).** During a trip, Sleepers asks Auckland
  Transport's realtime service (api.at.govt.nz), with your key, about the few timetabled bus runs that could be yours:
  their trip numbers only. AT answers where those buses are and when they'll reach each stop; Sleepers works out which
  one you're on on the phone. Your position is never sent. AT sees your key, your IP address and those trip numbers.
  If none of those buses is with you once you're on board, Sleepers asks for AT's whole list of buses, up to 4 times
  in the first 2 minutes, to tell you which bus you're on; that request carries nothing about you. While you wait,
  it also reads AT's notices of cancelled runs for those trip numbers. Once a trip, at its start, Sleepers reads AT's
  whole list of service notices (stops closed or moved, detours; about 100 KB) and matches it to your stops on the
  phone; that request carries nothing about you. While Plan a trip shows rides leaving now, it asks the same way,
  every 30 seconds, about the first bus of each ride shown (their trip numbers only), to show how late or early
  each is. Now (for the route it has selected) and the departures board ask the same way once a minute while open,
  about the next buses they show.

Bus stops and timetables come from Auckland Transport's public data, bundled inside the app. Looking them up sends
nothing.

## What we collect

Nothing. We run no server, use no analytics and no ads, and have no access to anything on your phone.

## Deleting your data

Uninstalling Sleepers deletes all of it. Settings → Debug → **Forget all learned stops** deletes learned rides.

## Children

Sleepers is meant for adults and is not directed at children.

## Changes and contact

Changes to this policy appear on this page, with its date. Questions: open an issue at
<https://github.com/tyforlife/wake-up-call/issues>, or use the contact email on Sleepers's Play Store page.
