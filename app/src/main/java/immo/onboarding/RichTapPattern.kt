package immo.onboarding

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal class RichTapPattern(source: String) {
    private val root = JSONObject(source)

    init {
        require(root.getJSONObject("Metadata").getInt("Version") == 2)
        require(root.getJSONArray("PatternList").length() > 0)
    }

    fun fromPosition(positionMillis: Long): JSONObject? {
        val position = positionMillis.coerceAtLeast(0)
        val srcPatterns = root.getJSONArray("PatternList")
        val outPatterns = JSONArray()
        for (i in 0 until srcPatterns.length()) {
            val pattern = srcPatterns.getJSONObject(i)
            val absolute = pattern.getInt("AbsoluteTime").toLong()
            val skipped = (position - absolute).coerceAtLeast(0)
            val srcEvents = pattern.getJSONArray("Pattern")
            val outEvents = JSONArray()
            for (j in 0 until srcEvents.length()) {
                val wrapper = srcEvents.getJSONObject(j)
                val event = wrapper.getJSONObject("Event")
                val relative = event.getInt("RelativeTime").toLong()
                val remaining = if (relative >= skipped) {
                    copyWith(event, "RelativeTime" to (relative - skipped))
                } else {
                    if (event.getString("Type") != "continuous") continue
                    trimContinuous(event, skipped - relative) ?: continue
                }
                outEvents.put(copyWith(wrapper, "Event" to remaining))
            }
            if (outEvents.length() > 0) {
                outPatterns.put(
                    copyWith(
                        pattern,
                        "AbsoluteTime" to (absolute - position).coerceAtLeast(0),
                        "Pattern" to outEvents,
                    ),
                )
            }
        }
        return if (outPatterns.length() == 0) null else copyWith(root, "PatternList" to outPatterns)
    }

    fun packet(position: Long, pid: Int, sequence: Int): IntArray? {
        val groups = fromPosition(position)?.getJSONArray("PatternList") ?: return null
        val count = groups.length()
        require(count in 1..10)
        return buildList {
            addAll(listOf(2, 2, pid, sequence, (count shl 16) or count))
            for (index in 0 until count) {
                val group = groups.getJSONObject(index)
                val events = group.getJSONArray("Pattern")
                addAll(listOf(index, group.getInt("AbsoluteTime"), events.length()))
                for (j in 0 until events.length()) {
                    addEvent(events.getJSONObject(j).getJSONObject("Event"))
                }
            }
        }.toIntArray()
    }

    private fun MutableList<Int>.addEvent(event: JSONObject) {
        val parameters = event.getJSONObject("Parameters")
        val continuous = event.getString("Type") == "continuous"
        val curve = if (continuous) parameters.getJSONArray("Curve") else null
        add(if (continuous) 4096 else 4097)
        add(if (curve != null) 6 + 3 * curve.length() else 5)
        add(event.getInt("Index"))
        add(event.getInt("RelativeTime"))
        add(parameters.getInt("Intensity"))
        add(parameters.getInt("Frequency"))
        add(if (continuous) event.getInt("Duration") else 0)
        if (curve != null) {
            add(curve.length())
            for (i in 0 until curve.length()) {
                val fields = curve.getJSONObject(i)
                add(fields.getInt("Time"))
                add((fields.getDouble("Intensity") * 100.0).toInt())
                add(fields.getInt("Frequency"))
            }
        }
    }

    private fun trimContinuous(event: JSONObject, skipped: Long): JSONObject? {
        val duration = event.getInt("Duration")
        if (skipped >= duration) return null
        val parameters = event.getJSONObject("Parameters")
        val curveArr = parameters.getJSONArray("Curve")
        val curve = (0 until curveArr.length()).map { curveArr.getJSONObject(it) }
        val before = curve.last { it.getInt("Time") <= skipped }
        val after = curve.first { it.getInt("Time") > skipped }
        val from = before.getInt("Time")
        val to = after.getInt("Time")
        val fraction = (skipped - from).toDouble() / (to - from)
        fun interpolated(key: String): Double {
            val a = before.getDouble(key)
            val b = after.getDouble(key)
            return a + (b - a) * fraction
        }
        val points = JSONArray()
        points.put(JSONObject().apply {
            put("Time", 0)
            put("Intensity", interpolated("Intensity"))
            put("Frequency", interpolated("Frequency").roundToInt())
        })
        for (pt in curve) {
            if (pt.getInt("Time") > skipped) {
                points.put(copyWith(pt, "Time" to (pt.getInt("Time") - skipped)))
            }
        }
        return copyWith(
            event,
            "RelativeTime" to 0,
            "Duration" to (duration - skipped),
            "Parameters" to copyWith(parameters, "Curve" to points),
        )
    }

    private fun copyWith(obj: JSONObject, vararg overrides: Pair<String, Any>): JSONObject {
        val copy = JSONObject(obj.toString())
        for ((k, v) in overrides) copy.put(k, v)
        return copy
    }
}
