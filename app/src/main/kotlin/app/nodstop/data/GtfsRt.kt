package app.nodstop.data

import app.nodstop.engine.LatLng

/**
 * The parts of a GTFS Realtime feed (protocol buffers) the app reads from AT's realtime API (DESIGN §2.8): each trip's
 * predicted times at its stops, and each vehicle's position. Read straight from the wire format (varints and
 * length-delimited fields, per the GTFS Realtime spec's `gtfs-realtime.proto`), so no protobuf library is needed.
 * Fields it doesn't use are skipped. Pure: tested on the JVM with replies recorded from AT.
 */
object GtfsRt {
    /** TripDescriptor.ScheduleRelationship: the run won't come. */
    private const val CANCELED = 3L
    private const val DELETED = 7L

    /** One trip's update: its id, when AT last heard from it, its delay, and its stops' predicted times. */
    data class Trip(
        val tripId: String,
        val startDate: String?,
        val routeId: String?,
        val vehicleId: String?,
        /** When AT last heard from the vehicle (epoch seconds), or null. */
        val timestampS: Long?,
        /** The trip's delay now (seconds late; negative: early), or null. */
        val delayS: Int?,
        val stops: List<StopTime>,
        /** AT cancelled this run (GTFS Realtime's CANCELED or DELETED; BACKLOG F20). */
        val cancelled: Boolean = false,
    )

    /** A stop's predicted [arrivalS] and [departureS] (epoch seconds), its delays and AT's uncertainty, or no data. */
    data class StopTime(
        val sequence: Int?,
        val stopId: String?,
        val arrivalS: Long?,
        val arrivalDelayS: Int?,
        val departureS: Long?,
        val departureDelayS: Int?,
        val uncertaintyS: Int?,
        /** GTFS Realtime's NO_DATA (or SKIPPED): no prediction for it. */
        val noData: Boolean,
    ) {
        /** Its predicted time: the arrival, else the departure. */
        val timeS: Long? get() = arrivalS ?: departureS
        val delay: Int? get() = arrivalDelayS ?: departureDelayS
        /** AT's stop code, the stop id before its dash ("8886-6b6a5510" → "8886"). */
        val code: String? get() = stopId?.substringBefore('-')
    }

    /** [occupancy]: how full it is, GTFS Realtime's OccupancyStatus (0 empty … 3 standing room only … 5 full), if AT says. */
    data class Vehicle(
        val tripId: String?, val vehicleId: String?, val pos: LatLng, val timestampS: Long?, val speedMps: Float?, val occupancy: Int? = null,
    )

    /**
     * A service alert (BACKLOG F50): what it says ([header], "Stops moved: Route 805 - Ngataringa Road"), when it
     * applies (none: always), and the stops (AT codes) and routes (short names) it names.
     */
    data class Alert(val header: String, val periods: List<LongRange>, val stopCodes: Set<String>, val routes: Set<String>)

    data class Feed(val timestampS: Long?, val trips: List<Trip>, val vehicles: List<Vehicle>, val alerts: List<Alert> = emptyList())

    /** A feed, or null when [bytes] aren't one (a cut-off reply, an error page). */
    fun parse(bytes: ByteArray): Feed? = try {
        val r = Reader(bytes)
        var ts: Long? = null
        val trips = ArrayList<Trip>()
        val vehicles = ArrayList<Vehicle>()
        val alerts = ArrayList<Alert>()
        r.fields { f, w ->
            when {
                f == 1 && w == LEN -> r.message { r.fields { hf, hw -> if (hf == 3 && hw == VARINT) ts = r.varint() else r.skip(hw) } }
                f == 2 && w == LEN -> r.message { entity(r, trips, vehicles, alerts) }
                else -> r.skip(w)
            }
        }
        Feed(ts, trips, vehicles, alerts)
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: IllegalStateException) {
        null
    }

    private fun entity(r: Reader, trips: MutableList<Trip>, vehicles: MutableList<Vehicle>, alerts: MutableList<Alert>) = r.fields { f, w ->
        when {
            f == 3 && w == LEN -> r.message { trips += tripUpdate(r) }
            f == 4 && w == LEN -> r.message { vehicle(r)?.let(vehicles::add) }
            f == 5 && w == LEN -> r.message { alert(r)?.let(alerts::add) }
            else -> r.skip(w)
        }
    }

    /** An Alert: active_period 1, informed_entity 5 (route_id 2, stop_id 5), header_text 10 (English, else the first). */
    private fun alert(r: Reader): Alert? {
        var header: String? = null
        val periods = ArrayList<LongRange>()
        val stops = HashSet<String>()
        val routes = HashSet<String>()
        r.fields { f, w ->
            when {
                f == 1 && w == LEN -> r.message {
                    var start = 0L
                    var end = Long.MAX_VALUE
                    r.fields { pf, pw -> when { pf == 1 && pw == VARINT -> start = r.varint(); pf == 2 && pw == VARINT -> end = r.varint(); else -> r.skip(pw) } }
                    periods += start..end
                }
                f == 5 && w == LEN -> r.message {
                    r.fields { ef, ew ->
                        when {
                            ef == 2 && ew == LEN -> routes += r.string().substringBefore('-')
                            ef == 5 && ew == LEN -> stops += r.string().substringBefore('-')
                            else -> r.skip(ew)
                        }
                    }
                }
                f == 10 && w == LEN -> r.message { header = translated(r) }
                else -> r.skip(w)
            }
        }
        return header?.let { Alert(it, periods, stops, routes) }
    }

    /** A TranslatedString's English text, else its first. */
    private fun translated(r: Reader): String? {
        var english: String? = null
        var first: String? = null
        r.fields { f, w ->
            if (f == 1 && w == LEN) r.message {
                var text: String? = null
                var lang: String? = null
                r.fields { tf, tw -> when { tf == 1 && tw == LEN -> text = r.string(); tf == 2 && tw == LEN -> lang = r.string(); else -> r.skip(tw) } }
                if (first == null) first = text
                if (lang == "en" && english == null) english = text
            } else r.skip(w)
        }
        return english ?: first
    }

    private class Descriptor(var tripId: String? = null, var startDate: String? = null, var routeId: String? = null, var relationship: Long? = null)

    private fun descriptor(r: Reader): Descriptor {
        val d = Descriptor()
        r.fields { f, w ->
            when {
                f == 1 && w == LEN -> d.tripId = r.string()
                f == 3 && w == LEN -> d.startDate = r.string()
                f == 5 && w == LEN -> d.routeId = r.string()
                f == 4 && w == VARINT -> d.relationship = r.varint()
                else -> r.skip(w)
            }
        }
        return d
    }

    private fun vehicleId(r: Reader): String? {
        var id: String? = null
        r.fields { f, w -> if (f == 1 && w == LEN) id = r.string() else r.skip(w) }
        return id
    }

    private fun tripUpdate(r: Reader): Trip {
        var d = Descriptor()
        var vehicle: String? = null
        var ts: Long? = null
        var delay: Int? = null
        val stops = ArrayList<StopTime>()
        r.fields { f, w ->
            when {
                f == 1 && w == LEN -> r.message { d = descriptor(r) }
                f == 2 && w == LEN -> r.message { stops += stopTime(r) }
                f == 3 && w == LEN -> r.message { vehicle = vehicleId(r) }
                f == 4 && w == VARINT -> ts = r.varint()
                f == 5 && w == VARINT -> delay = r.varint().toInt()
                else -> r.skip(w)
            }
        }
        return Trip(d.tripId.orEmpty(), d.startDate, d.routeId, vehicle, ts, delay, stops, cancelled = d.relationship == CANCELED || d.relationship == DELETED)
    }

    private class Event(var time: Long? = null, var delay: Int? = null, var uncertainty: Int? = null)

    private fun event(r: Reader): Event {
        val e = Event()
        r.fields { f, w ->
            when {
                f == 1 && w == VARINT -> e.delay = r.varint().toInt()
                f == 2 && w == VARINT -> e.time = r.varint()
                f == 3 && w == VARINT -> e.uncertainty = r.varint().toInt()
                else -> r.skip(w)
            }
        }
        return e
    }

    private fun stopTime(r: Reader): StopTime {
        var seq: Int? = null
        var stop: String? = null
        var arr: Event? = null
        var dep: Event? = null
        var relationship = 0
        r.fields { f, w ->
            when {
                f == 1 && w == VARINT -> seq = r.varint().toInt()
                f == 2 && w == LEN -> r.message { arr = event(r) }
                f == 3 && w == LEN -> r.message { dep = event(r) }
                f == 4 && w == LEN -> stop = r.string()
                f == 5 && w == VARINT -> relationship = r.varint().toInt()
                else -> r.skip(w)
            }
        }
        // StopTimeUpdate.ScheduleRelationship: SCHEDULED 0, SKIPPED 1, NO_DATA 2.
        return StopTime(
            seq, stop, arr?.time, arr?.delay, dep?.time, dep?.delay, arr?.uncertainty ?: dep?.uncertainty,
            noData = relationship == 1 || relationship == 2,
        )
    }

    private fun vehicle(r: Reader): Vehicle? {
        var d = Descriptor()
        var pos: LatLng? = null
        var speed: Float? = null
        var ts: Long? = null
        var id: String? = null
        var occupancy: Int? = null
        r.fields { f, w ->
            when {
                f == 1 && w == LEN -> r.message { d = descriptor(r) }
                f == 2 && w == LEN -> r.message {
                    var lat: Float? = null
                    var lng: Float? = null
                    r.fields { pf, pw ->
                        when {
                            pf == 1 && pw == I32 -> lat = r.float()
                            pf == 2 && pw == I32 -> lng = r.float()
                            pf == 5 && pw == I32 -> speed = r.float()
                            else -> r.skip(pw)
                        }
                    }
                    val la = lat
                    val ln = lng
                    if (la != null && ln != null) pos = LatLng(la.toDouble(), ln.toDouble())
                }
                f == 5 && w == VARINT -> ts = r.varint()
                f == 8 && w == LEN -> r.message { id = vehicleId(r) }
                f == 9 && w == VARINT -> occupancy = r.varint().toInt()
                else -> r.skip(w)
            }
        }
        val p = pos ?: return null
        return Vehicle(d.tripId, id, p, ts, speed, occupancy)
    }

    private const val VARINT = 0
    private const val I64 = 1
    private const val LEN = 2
    private const val I32 = 5

    /** Protocol buffers' wire format over [b], from [pos] to [end]. */
    private class Reader(private val b: ByteArray) {
        private var pos = 0
        private var end = b.size

        /** Each field of the current message, by number and wire type, until its end. */
        inline fun fields(each: (field: Int, wire: Int) -> Unit) {
            while (pos < end) {
                val key = varint()
                each((key ushr 3).toInt(), (key and 7).toInt())
            }
        }

        /** Reads a length-delimited field as a message: [read] sees only its bytes. */
        inline fun message(read: () -> Unit) {
            val len = varint().toInt()
            check(len >= 0 && pos + len <= end) { "bad length" }
            val outer = end
            end = pos + len
            read()
            pos = end
            end = outer
        }

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                check(shift < 64) { "bad varint" }
                val x = b[pos++].toInt()
                result = result or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return result
                shift += 7
            }
        }

        fun string(): String {
            val len = varint().toInt()
            check(len >= 0 && pos + len <= end) { "bad length" }
            return String(b, pos, len, Charsets.UTF_8).also { pos += len }
        }

        fun float(): Float {
            val bits = (b[pos].toInt() and 0xff) or ((b[pos + 1].toInt() and 0xff) shl 8) or
                ((b[pos + 2].toInt() and 0xff) shl 16) or ((b[pos + 3].toInt() and 0xff) shl 24)
            pos += 4
            return java.lang.Float.intBitsToFloat(bits)
        }

        fun skip(wire: Int) {
            when (wire) {
                VARINT -> varint()
                I64 -> pos += 8
                LEN -> { val len = varint().toInt(); check(len >= 0 && pos + len <= end) { "bad length" }; pos += len }
                I32 -> pos += 4
                else -> error("wire type $wire")
            }
        }
    }
}
