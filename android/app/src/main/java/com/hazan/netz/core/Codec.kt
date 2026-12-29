package com.hazan.netz.core

import org.json.JSONArray
import org.json.JSONObject

/** שמירה וטעינה. קטעים שהמשתמש ערך נשמרים במלואם. */
object Codec {
    private inline fun <T> arr(l: List<T>, f: (T) -> Any) = JSONArray().apply { l.forEach { put(f(it)) } }
    private inline fun <T> list(a: JSONArray?, f: (JSONObject) -> T): List<T> =
        if (a == null) emptyList() else (0 until a.length()).map { f(a.getJSONObject(it)) }
    private inline fun <reified E : Enum<E>> en(s: String?, def: E): E = enumValues<E>().firstOrNull { it.name == s } ?: def

    fun profile(p: Profile): JSONObject = JSONObject().put("id", p.id).put("name", p.name).put("nusach", p.nusach.name)
        .put("start", p.startMode.name).put("fixed", p.fixedStart).apply { p.fixedShabbat?.let { put("fixedShabbat", it) } }.put("auto", p.autoStart).put("base", p.base)
        .put("segments", arr(p.segments) { segment(it) })
        .put("rules", arr(p.rules) { r ->
            JSONObject().put("id", r.id).put("from", r.from).put("to", r.to).put("kind", r.kind.name).put("secs", r.seconds).put("on", r.enabled).put("days", r.days.name)
        })

    private fun segment(s: Segment): JSONObject = JSONObject().put("id", s.id).put("name", s.name).put("kind", s.kind.name).put("quiet", s.quiet).put("aloud", s.aloud)
        .put("days", s.days.name).put("cue", s.cue).put("on", s.enabled).put("learned", s.learned).put("min", s.minPct).put("max", s.maxPct)
        .apply { if (s.merged) put("parts", arr(s.parts) { segment(it) }) }

    private fun segment(s: JSONObject): Segment {
        val k = en(s.optString("kind"), Kind.NORMAL)
        return Segment(s.getString("id"), s.getString("name"), k, sec(s.getDouble("quiet")), sec(s.getDouble("aloud")),
            en(s.optString("days"), Days.ALL), s.optString("cue"), s.optBoolean("on", true), s.optInt("learned"),
            s.optInt("min", (k.min * 100).toInt()).coerceIn(30, 100), s.optInt("max", (k.max * 100).toInt()).coerceIn(100, 400),
            list(s.optJSONArray("parts")) { segment(it) }.distinctBy { it.id })
    }

    fun profile(o: JSONObject): Profile {
        val segs = list(o.getJSONArray("segments")) { segment(it) }.distinctBy { it.id }
        require(segs.isNotEmpty()) { "אין קטעים בקובץ" }
        return Profile(o.getString("id"), o.getString("name"), en(o.optString("nusach"), Nusach.ASHKENAZ), segs,
            list(o.optJSONArray("rules")) { r ->
                Rule(r.getString("id"), r.getString("from"), r.getString("to"), en(r.optString("kind"), RuleKind.EXACT), r.getInt("secs").coerceIn(0, 7200), r.optBoolean("on", true), en(r.optString("days"), Days.ALL))
            },
            en(o.optString("start"), StartMode.RECOMMENDED), o.optInt("fixed", 780).coerceIn(30, 7200),
            if (o.has("fixedShabbat")) o.getInt("fixedShabbat").coerceIn(30, 7200) else null, o.optBoolean("auto"), o.optInt("base", 1))
    }

    private fun sec(v: Double) = if (v.isNaN()) 0.0 else v.coerceIn(0.0, 3600.0)

    fun session(s: Session): JSONObject = JSONObject().put("id", s.id).put("profile", s.profile).put("learning", s.learning)
        .put("target", s.target).put("end", s.end ?: JSONObject.NULL).put("include", s.include).put("practice", s.practice)
        .put("samples", arr(s.samples) { g ->
            JSONObject().put("seg", g.seg).put("total", g.total).apply { g.quiet?.let { put("quiet", it) }; g.planned?.let { put("planned", it) }; if (g.parts.isNotEmpty()) put("parts", JSONArray(g.parts)) }
        })

    fun session(o: JSONObject) = Session(o.getLong("id"), o.getString("profile"), o.getBoolean("learning"), o.getLong("target"),
        if (o.isNull("end")) null else o.getLong("end"),
        list(o.optJSONArray("samples")) { g ->
            Sample(g.getString("seg"), g.getDouble("total"), if (g.has("quiet")) g.getDouble("quiet") else null, if (g.has("planned")) g.getDouble("planned") else null,
                g.optJSONArray("parts")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList())
        }, o.optBoolean("include", true), o.optBoolean("practice"))

    fun marks(l: List<Mark>): JSONArray = arr(l) { JSONObject().put("s", it.seg).put("t", it.at).put("k", it.kind.name) }
    fun marks(a: JSONArray): List<Mark> = list(a) { Mark(it.getInt("s"), it.getLong("t"), en(it.optString("k"), MarkKind.START)) }

    fun <T> each(a: JSONArray, f: (JSONObject) -> T): List<T> = list(a, f)
}
