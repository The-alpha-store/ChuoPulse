package com.willykez.campconnect.data.docs

import org.json.JSONObject
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Reads a calendar file (.ics: Google Calendar, Outlook, Apple) as a weekly timetable.
 * An event's title is expected as  "CMCS 111 - Algorithm Design and Analysis (Mr. Donald) | LH 4"
 * (code - name, optional lecturer in brackets, optional venue after a bar). The venue is taken from the event's
 * location when it has one. The day comes from the weekly repeat rule (BYDAY) or, for a single event, from its date.
 * Times are the ones written in the event; a time in UTC (ending in Z) is moved to the calendar's own time zone.
 * Events that are not classes (no course code) are skipped and counted.
 */
object IcsTimetableParser {
  private val DT = Regex("""(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})?(Z)?""")
  private val TITLE = Regex("""^\s*([A-Za-z]{2,8}[\s-]?\d{2,4}[A-Za-z]?)\s*[-–—:]\s*(.+?)\s*$""")
  private val LECTURER_AT_END = Regex("""\(([^()]*)\)\s*$""")
  private val BYDAY_DAYS = mapOf("MO" to 1, "TU" to 2, "WE" to 3, "TH" to 4, "FR" to 5, "SA" to 6, "SU" to 7)

  fun looksLikeCalendar(text: String): Boolean = text.contains("BEGIN:VCALENDAR") && text.contains("BEGIN:VEVENT")

  private fun unescape(v: String) = v.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").trim()

  /** Property lines of one event: NAME;PARAMS:VALUE -> NAME to VALUE (first one wins). */
  private fun props(event: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in event.lines()) {
      val colon = line.indexOf(':')
      if (colon <= 0) continue
      val name = line.substring(0, colon).substringBefore(';').trim().uppercase()
      if (name !in out) out[name] = line.substring(colon + 1).trim()
    }
    return out
  }

  private class Stamp(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int)

  private fun stamp(value: String, offsetMinutes: Int): Stamp? {
    val m = DT.find(value) ?: return null
    val g = m.groupValues
    var y = g[1].toInt(); var mo = g[2].toInt(); var d = g[3].toInt(); var h = g[4].toInt(); var mi = g[5].toInt()
    if (g[7] == "Z" && offsetMinutes != 0) {
      val c = GregorianCalendar(TimeZone.getTimeZone("UTC"))
      c.clear()
      c.set(y, mo - 1, d, h, mi, 0)
      c.add(Calendar.MINUTE, offsetMinutes)
      y = c.get(Calendar.YEAR); mo = c.get(Calendar.MONTH) + 1; d = c.get(Calendar.DAY_OF_MONTH); h = c.get(Calendar.HOUR_OF_DAY); mi = c.get(Calendar.MINUTE)
    }
    return Stamp(y, mo, d, h, mi)
  }

  /** 1 = Monday ... 7 = Sunday for a calendar date. */
  private fun weekday(s: Stamp): Int {
    val c = GregorianCalendar(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(s.year, s.month - 1, s.day)
    return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
  }

  private fun hhmm(s: Stamp) = "%02d:%02d".format(s.hour, s.minute)

  fun parse(raw: String, ctx: CatalogContext): JSONObject? {
    // Long lines are folded: a line starting with a space continues the one before.
    val text = raw.replace(Regex("""\r?\n[ \t]"""), "").replace("\r\n", "\n").replace("\r", "\n")
    val tz = Regex("""TZOFFSETTO:([+-])(\d{2})(\d{2})""").find(text)
    val offset = tz?.let { (if (it.groupValues[1] == "-") -1 else 1) * (it.groupValues[2].toInt() * 60 + it.groupValues[3].toInt()) } ?: 0

    val slots = ArrayList<TimetableTableParser.Row>()
    var skipped = 0
    for (match in Regex("""BEGIN:VEVENT(.*?)END:VEVENT""", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
      val p = props(match.groupValues[1])
      if (p["STATUS"].orEmpty().equals("CANCELLED", true)) continue
      val start = stamp(p["DTSTART"].orEmpty(), offset)
      val end = stamp(p["DTEND"].orEmpty(), offset)
      val summary = unescape(p["SUMMARY"].orEmpty())
      val title = TITLE.matchEntire(summary.substringBefore('|').trim())
      if (start == null || end == null || title == null) { skipped++; continue }
      if (end.day != start.day || end.hour * 60 + end.minute <= start.hour * 60 + start.minute) { skipped++; continue }

      val code = title.groupValues[1]
      var name = title.groupValues[2]
      var lecturer = ""
      LECTURER_AT_END.find(name)?.let { lecturer = it.groupValues[1].trim(); name = name.removeRange(it.range).trim() }
      val venue = unescape(p["LOCATION"].orEmpty()).ifBlank { if ('|' in summary) summary.substringAfterLast('|').trim() else "" }

      val days = Regex("""BYDAY=([^;]+)""").find(p["RRULE"].orEmpty())?.groupValues?.get(1)
        ?.split(',')?.mapNotNull { BYDAY_DAYS[it.filter { ch -> ch.isLetter() }.uppercase()] }.orEmpty()
      for (day in days.ifEmpty { listOf(weekday(start)) }) {
        slots += TimetableTableParser.Row(day, hhmm(start), hhmm(end), code, name, venue, lecturer)
      }
    }
    return TimetableTableParser.build(slots, "", skipped, ctx)
  }
}
