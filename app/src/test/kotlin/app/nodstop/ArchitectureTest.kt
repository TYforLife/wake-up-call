package app.nodstop

import app.nodstop.ui.v2.Brand
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * CLAUDE.md "Code quality", checked in the source so a rule never depends on someone remembering it.
 * Each failure message says what to do instead. Fix the cause; never loosen a check to get green.
 */
class ArchitectureTest {
    private val repo = File("..")
    private val mains = listOf("app", "engine", "brief").map { File(repo, "$it/src/main/kotlin") }
    private val app = File("src/main/kotlin/app/nodstop")

    private fun kt(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun rel(f: File) = f.canonicalFile.relativeTo(repo.canonicalFile).invariantSeparatorsPath
    private fun isComment(l: String) = l.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }
    private fun code(f: File) = f.readLines().withIndex().filterNot { (_, l) -> isComment(l) }

    /** The comment text of a line: the whole line if it is a comment, else whatever follows `//`. */
    private fun commentText(l: String): String? = if (isComment(l)) l else l.indexOf("// ").takeIf { it >= 0 }?.let { l.substring(it) }

    /**
     * Owner, 2026-11-28 and again 2026-11-29: "No more circles." A stop wakes you by a time or a distance along the bus's
     * road (DESIGN §2.6); nothing draws, sizes or rings on a circle around a stop.
     */
    @Test
    fun `no wake circles come back (owner, 2026-11-29)`() {
        val circle = Regex("""wakeRadius|CircleDrag|EdgeDrag|ZoneScale|CircleChoice|CircleSheet|zonesJson|autoZone|tripZones|circlesFor|zoneM\b""")
        val hits = mains.flatMap(::kt).flatMap { f -> code(f).filter { (_, l) -> circle.containsMatchIn(l) }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
        assertTrue(hits.isEmpty(), "wake circle code at $hits. A stop wakes you by a time or a distance along the road (DESIGN §2.6).")
    }

    @Test
    fun `only AlarmScheduler sets the system alarm (rule 1)`() {
        val users = kt(app).filter { f -> code(f).any { (_, l) -> "setAlarmClock(" in l } }.map(::rel)
        assertTrue(
            users == listOf("app/src/main/kotlin/app/nodstop/alarm/AlarmScheduler.kt"),
            "setAlarmClock in $users. Schedule through AlarmScheduler; \"ring now\" is scheduling at now (CLAUDE.md rule 1).",
        )
    }

    @Test
    fun `only the ring alarm wakes the phone, and the widget redraw never changes it (rule 1, BACKLOG F10)`() {
        // The ring is the one exact, waking alarm (setAlarmClock). Anything else that waits for a time (the widget's
        // redraw) is inexact and non-waking, so it can never be mistaken for, or replace, the ring.
        val waking = listOf("RTC_WAKEUP", "ELAPSED_REALTIME_WAKEUP", "setExact", "setAndAllowWhileIdle", "setRepeating", "setInexactRepeating")
        val users = kt(app).flatMap { f -> code(f).filter { (_, l) -> waking.any { it in l } }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
        assertTrue(users.isEmpty(), "a waking or exact alarm at $users. Only AlarmScheduler sets one (CLAUDE.md rule 1).")
        val widget = code(File(app, "widget/TripWidget.kt")).map { it.value }
        val bad = widget.filter { l -> listOf("setAlarmClock", "SystemAlarm", "scheduler.set", "scheduler.cancel", "scheduler.markFired").any { it in l } }
        assertTrue(bad.isEmpty(), "the widget changes the ring's alarm: $bad. It may read when it is set; it only redraws itself.")
    }

    @Test
    fun `only the ring service makes sound (rule 1)`() {
        val audio = listOf("AudioTrack", "MediaPlayer", "SoundPool", "Ringtone", "ToneGenerator")
        val allowed = setOf("alarm/RingService.kt", "alarm/Tone.kt").map { "app/src/main/kotlin/app/nodstop/$it" }.toSet()
        val users = kt(app).filter { f -> code(f).any { (_, l) -> audio.any { it in l } } }.map(::rel).toSet()
        assertTrue(allowed.all { it in users }, "ring audio not found; did RingService move? Update this test with it.")
        assertTrue(
            (users - allowed).isEmpty(),
            "audio outside the ring path: ${users - allowed}. Never add a second way to make sound; " +
                "schedule a ring through AlarmScheduler instead (CLAUDE.md rule 1).",
        )
    }

    @Test
    fun `target SDK stays at 36 (DESIGN 5)`() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(
            Regex("""targetSdk\s*=\s*36\b""").containsMatchIn(gradle),
            "targetSdk changed. Targeting 37 can silently mute the earbuds ring in the background (Android 17 audio " +
                "hardening). Raise it only as its own PR, proven on an Android 17 phone (DESIGN §5), and update this test there.",
        )
    }

    @Test
    fun `nothing is copied off the phone (DESIGN 5)`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android:allowBackup=\"false\"" in manifest, "allowBackup must stay false (owner: no backups).")
        assertTrue("android:dataExtractionRules=\"@xml/data_extraction_rules\"" in manifest, "the data extraction rules are not used")
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        for (section in listOf("cloud-backup", "device-transfer")) {
            val body = rules.substringAfter("<$section>", "").substringBefore("</$section>")
            for (domain in listOf("root", "file", "database", "sharedpref", "external")) {
                assertTrue(
                    "<exclude domain=\"$domain\" path=\".\" />" in body,
                    "$section must exclude $domain: nothing leaves the phone (owner, DESIGN §5).",
                )
            }
            assertTrue("<include" !in body, "$section includes something: nothing leaves the phone (owner, DESIGN §5).")
        }
    }

    @Test
    fun `the release key and Play access stay out of the repo (DESIGN 6)`() {
        val skip = setOf("build", ".gradle", ".git", ".kotlin", ".idea", "node_modules")
        val files = repo.canonicalFile.walkTopDown().onEnter { it.name !in skip }.filter { it.isFile }.toList()
        val keyFiles = files.filter { it.extension.lowercase() in setOf("jks", "keystore", "p12", "pfx", "pem") }.map(::rel)
        assertTrue(
            keyFiles == listOf("keystore/debug.keystore"),
            "key files in the repo: $keyFiles. Only the debug keystore is committed; the Play upload key lives in GitHub " +
                "secrets only (make-release-key workflow, DESIGN §6).",
        )
        // Built from parts so this test doesn't match itself.
        val secrets = listOf("-----BEGIN " + "PRIVATE KEY-----", "\"type\": \"" + "service_account\"")
        val leaks = files.filter { it.length() < 2_000_000 && it.extension !in setOf("png", "jpg", "pcm", "jar", "keystore") }
            .filter { f -> f.readText().let { t -> secrets.any { it in t } } }.map(::rel)
        assertTrue(leaks.isEmpty(), "a private key or service-account key in $leaks. Delete it, rotate it, and keep it in GitHub secrets only.")
        // A Google API key (PLAN Run 16): only ever in the MAPS_API_KEY GitHub secret, put in the manifest at build time.
        val googleKey = Regex("AI" + "za[0-9A-Za-z_-]{35}")
        val googleLeaks = files.filter { it.length() < 2_000_000 && it.extension !in setOf("png", "jpg", "pcm", "jar", "keystore") }
            .filter { googleKey.containsMatchIn(it.readText()) }.map(::rel)
        assertTrue(googleLeaks.isEmpty(), "a Google API key in $googleLeaks. Delete it, rotate it in Cloud Console, and keep it in the MAPS_API_KEY secret only.")
        val gradle = File("build.gradle.kts").readText()
        assertTrue(
            Regex("""storePassword\s*=\s*"""").findAll(gradle).count() == 1 && "environmentVariable(\"RELEASE_KEYSTORE_PASSWORD\")" in gradle,
            "the release signing config must read its keystore and password from the environment (GitHub secrets in CI), " +
                "never from a value in the repo. Only the debug key's password is written down.",
        )
    }

    @Test
    fun `every map is Google's, and its key comes from the build (PLAN Run 16, Maps Platform Terms 3_2_3(e))`() {
        // Google's content may not be shown on or near a non-Google map, so no other map library or tile server.
        val other = Regex("""org\.maplibre|openfreemap|tile\.openstreetmap|mapbox|osmdroid""", RegexOption.IGNORE_CASE)
        val hits = kt(app).flatMap { f -> code(f).filter { (_, l) -> other.containsMatchIn(l) }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
        assertTrue(hits.isEmpty(), "another map at $hits. Every map is Google's (SleepersMap).")
        assertTrue(other.find(File("build.gradle.kts").readText()) == null, "another map library in app/build.gradle.kts")
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(
            Regex("""android:name="com\.google\.android\.geo\.API_KEY"\s+android:value="\$\{mapsApiKey\}"""").containsMatchIn(manifest),
            "the manifest's Maps key must be the \${mapsApiKey} placeholder, filled from the MAPS_API_KEY secret at build time.",
        )
        // Set a stop saves the camera's centre, which Google puts in the middle of the padded area: the padding must
        // be the same top and bottom, or the stop is saved away from the pin (found 2026-12-02, about 100 m off).
        val picker = code(File(app, "map/PickerMap.kt")).map { it.value }.filter { "padding = PaddingValues(" in it }
        assertTrue(picker.isNotEmpty() && picker.all { "PaddingValues(vertical = " in it }, "PickerMap's padding must be symmetric: $picker")
        val maps = kt(app).filter { f -> code(f).any { (_, l) -> "GoogleMap(" in l } }.map(::rel)
        assertTrue(maps == listOf("app/src/main/kotlin/app/nodstop/map/GoogleLook.kt"), "GoogleMap is made only in SleepersMap, found in $maps")
    }

    @Test
    fun `the debug APK installs next to the Play build (DESIGN 6)`() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(
            Regex("""debug\s*\{[^}]*applicationIdSuffix\s*=\s*"\.debug"""").containsMatchIn(gradle),
            "the debug build must keep its own application ID, or installing it would replace (or be refused by) the Play build.",
        )
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val authorities = Regex("""android:authorities="([^"]*)"""").findAll(manifest).map { it.groupValues[1] }.toList()
        assertTrue(
            authorities.all { it.startsWith("\${applicationId}") },
            "provider authorities $authorities must start with \${applicationId}: two installs can't share one.",
        )
        val name = Regex("""name="app_name">([^<]*)<""")
        val main = name.find(File("src/main/res/values/strings.xml").readText())?.groupValues?.get(1)
        val debug = name.find(File("src/debug/res/values/strings.xml").readText())?.groupValues?.get(1)
        assertTrue(debug != null && debug != main, "the debug app needs its own name on the home screen (it is \"$debug\", Play's is \"$main\").")
    }

    @Test
    fun `the app is called Sleepers everywhere people see it (owner, 2026-11-25)`() {
        val name = Regex("""name="app_name">([^<]*)<""")
        val main = name.find(File("src/main/res/values/strings.xml").readText())?.groupValues?.get(1)
        val debug = name.find(File("src/debug/res/values/strings.xml").readText())?.groupValues?.get(1)
        assertTrue(main == Brand.NAME, "the launcher label is \"$main\", the app's name is \"${Brand.NAME}\".")
        assertTrue(debug == "${Brand.NAME} dev", "the debug build is \"$debug\": it should be the name plus \" dev\".")
        // The old name stays out of anything shown or sent: string literals, labels and resources. Code names
        // (the package, NodstopV2Theme, Theme.Nodstop) aren't seen by anyone.
        val shown = Regex(""""[^"\n]*\bNodstop\b[^"\n]*"""")
        val inCode = mains.flatMap(::kt).flatMap { f -> code(f).filter { (_, l) -> shown.containsMatchIn(l) }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
        val res = File("src/main").walkTopDown().filter { it.isFile && it.extension == "xml" }
            .flatMap { f -> f.readLines().withIndex().filter { (_, l) -> Regex(""">[^<]*\bNodstop\b|="[^"]*(?<![.\w])Nodstop\b""").containsMatchIn(l) }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
            .toList()
        assertTrue(inCode.isEmpty() && res.isEmpty(), "the old name \"Nodstop\" is still shown at ${inCode + res}: use Brand.NAME.")
    }

    @Test
    fun `the pukeko appears only where the app says who it is (docs-design-system README, Brand)`() {
        val ui = kt(app)
        fun users(call: String) = ui.filter { f -> code(f).any { (_, l) -> call in l && "fun ${call.substringBefore('(')}" !in l } }.map { it.name }.toSet()
        val mark = users("BrandMark(")
        assertTrue(
            setOf("Components.kt", "SetupScreens.kt", "AlarmScreens.kt", "NowScreens.kt").containsAll(mark),
            "BrandMark is for BrandRow, Settings (the about line, the pūkeko sound), Now's sleep chip and after \"I'm awake\" only, not $mark",
        )
        // The alarm: the bird only after "I'm awake", awake; never on the ring itself.
        val alarm = File(app, "ui/v2/AlarmScreens.kt").readText()
        val ring = alarm.substring(alarm.indexOf("fun AlarmRing("), alarm.indexOf("fun AlarmAwake("))
        assertTrue("BrandMark(" !in ring && "ic_" !in ring, "the ring screen shows the bird: nothing stands between you and \"I'm awake\"")
        val asleepOnAlarm = alarm.lines().filter { "BrandMark(" in it && !isComment(it) && "awake = true" !in it }
        assertTrue(asleepOnAlarm.isEmpty(), "after \"I'm awake\" the bird is awake too: $asleepOnAlarm")
        // You on the map (ROADMAP G7) is the map's; the awake bird goes through BrandMark.
        val markers = users("R.drawable.ic_marker_").filterNot { n -> kt(File(app, "map")).any { it.name == n } }
        assertTrue(markers.isEmpty(), "the map markers are the maps' own (the trip map and Now's), not $markers")
        val foreground = users("R.drawable.ic_launcher_foreground")
        assertTrue(
            setOf("Components.kt", "SleepCard.kt").containsAll(foreground),
            "the icon's bird inside the app is BrandMark's and the sleep card's only, not $foreground",
        )
        val awake = users("R.drawable.ic_brand_awake")
        assertTrue(awake.isEmpty() || awake == setOf("Components.kt"), "the awake bird is drawn through BrandMark, not in $awake")
        val row = users("BrandRow(")
        assertTrue(row == setOf("PlanScreens.kt"), "BrandRow is for the first run's first screen only, not $row")
        val colours = users("Tokens.brand")
        assertTrue(colours == setOf("Components.kt"), "the bird's colours are for BrandMark only, not $colours")
        val birdHex = Regex("(?i)4b47c8|e5352b")
        val res = File("src/main/res").walkTopDown().filter { it.isFile && it.extension == "xml" && !it.name.startsWith("ic_") }
        val leaked = (ui.filter { it.name != "Tokens.kt" } + res).filter { birdHex.containsMatchIn(it.readText()) }.map(::rel)
        assertTrue(leaked.isEmpty(), "the bird's violet or red is used outside the icon at $leaked: screens use the UI tokens")
    }

    @Test
    fun `one screen with no tab bar, and every trip at night (owner, 2026-12-11, docs-design-lights-out)`() {
        val tabs = Regex("""\bTabBar\b|\bNavigationBar\(|\bTabRow\(|\benum class Tab\b""")
        val hits = kt(app).flatMap { f -> code(f).filter { (_, l) -> tabs.containsMatchIn(l) }.map { (i, _) -> "${rel(f)}:${i + 1}" } }
        assertTrue(hits.isEmpty(), "a tab bar at $hits: Now is the one screen, and Routes and settings is one page behind ≡")
        val shell = File(app, "ui/v2/Shell.kt").readText()
        val now = shell.substring(shell.indexOf("fun NowTab("), shell.indexOf("private fun NightSystemBars("))
        assertTrue(
            Regex("""NodstopV2Theme\(dark = true\)\s*\{\s*NightSystemBars\(\)[\s\S]*NowRidingTab\(""").containsMatchIn(now),
            "the trip is always at night, from Start until it ends: NowTab draws NowRidingTab inside NodstopV2Theme(dark = true)",
        )
    }

    @Test
    fun `one kind of link, without an underline (docs-design-system README)`() {
        val underlined = kt(app).filter { f -> code(f).any { (_, l) -> "TextDecoration.Underline" in l } }.map(::rel)
        assertTrue(underlined.isEmpty(), "underlined text at $underlined: a text action is LinkButton")
    }

    @Test
    fun `no permission Play would refuse (docs-play-declarations)`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val refused = listOf("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "ACCESS_BACKGROUND_LOCATION").filter { "android.permission.$it\"" in manifest }
        assertTrue(
            refused.isEmpty(),
            "$refused in the manifest. Play restricts these to core functions Sleepers doesn't have: setAlarmClock rings " +
                "through Doze, and trips start in the foreground. Open App info → Battery instead (docs/play/declarations.md).",
        )
        val askers = kt(app).filter { f -> code(f).any { (_, l) -> "ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" in l } }.map(::rel)
        assertTrue(askers.isEmpty(), "$askers ask for the battery exemption directly; open App info instead (docs/play/declarations.md).")
    }

    @Test
    fun `no comment justifies a workaround`() {
        val phrases = listOf(
            "workaround", "work around", "hack", "for now", "quick fix", "temporary fix", "band-aid", "bandaid",
            "TODO", "FIXME", "XXX",
        )
        val hits = mains.flatMap(::kt).flatMap { f ->
            f.readLines().withIndex().flatMap { (i, l) ->
                val c = commentText(l) ?: return@flatMap emptyList()
                phrases.filter { c.contains(it, ignoreCase = it.lowercase() == it) }.map { "${rel(f)}:${i + 1}: \"$it\"" }
            }
        }
        assertTrue(
            hits.isEmpty(),
            "$hits. A comment that explains a shortcut gets copied as the pattern. Fix the root cause; if that is out " +
                "of scope, leave the code as it was and report it in the PR (CLAUDE.md \"Code quality\").",
        )
    }

    /**
     * Escape hatches may only go down. `!!`, `@Suppress`, `runCatching` and catch-alls (`catch (e: Exception)`,
     * `Throwable`, `RuntimeException`, `Error`) hide a problem instead of fixing it, so each file's count is pinned
     * in `escape-hatches.txt`. Catching the one exception an API documents (`ActivityNotFoundException`,
     * `IOException`) is handling it, so that doesn't count. Some are the right design (the ring path must survive
     * any failure: see `isolated`), which is why this is a baseline and not a ban.
     */
    @Test
    fun `escape hatches never increase`() {
        val kinds = mapOf(
            "!!" to Regex("!!"),
            "@Suppress" to Regex("@Suppress"),
            // runCatching is a catch-all too (it catches Throwable): turning one into the other is neither better nor worse.
            "catch-all" to Regex("""\brunCatching\b|catch\s*\(\s*\w+\s*:\s*(Throwable|Exception|RuntimeException|Error)\s*\)"""),
        )
        val baselineFile = File("src/test/resources/escape-hatches.txt")
        val baseline = baselineFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
            val (path, kind, n) = line.split("\t")
            (path to kind) to n.toInt()
        }
        val actual = mains.flatMap(::kt).flatMap { f ->
            val lines = code(f).map { it.value }
            kinds.map { (k, re) -> (rel(f) to k) to lines.sumOf { re.findAll(it).count() } }
        }.filter { it.second > 0 }.toMap()

        val over = actual.filter { (key, n) -> n > (baseline[key] ?: 0) }
            .map { (key, n) -> "${key.first}: ${key.second} x$n (allowed ${baseline[key] ?: 0})" }
        val under = baseline.filter { (key, n) -> (actual[key] ?: 0) < n }
            .map { (key, n) -> "${key.first}\t${key.second}\t${actual[key] ?: 0}  (was $n)" }
        assertTrue(
            over.isEmpty(),
            "new escape hatches: $over. Fix the cause instead: make the type non-null, handle the error where it can be " +
                "handled, or use the current API. If one truly is the right design, raise its line in " +
                "${baselineFile.path} and give the reason under \"Escape hatches\" in the PR.",
        )
        assertTrue(
            under.isEmpty(),
            "fewer escape hatches than the baseline, good. Lower these lines in ${baselineFile.path} so they can't " +
                "creep back (drop a line that reaches 0): $under",
        )
    }
}
