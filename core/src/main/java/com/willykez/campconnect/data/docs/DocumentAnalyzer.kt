package com.willykez.campconnect.data.docs

import kotlin.math.ceil

/**
 * Plain counts about a document (words and reading time). The summary, topics, objectives and study tips
 * always come from the real AI (see [AiAnalysisClient]); nothing is made up on the phone.
 */
object DocumentStats {
  data class Counts(val wordCount: Int, val readingMinutes: Int)

  private val WORD = Regex("""[\p{L}\p{N}][\p{L}\p{N}'’-]*""")

  fun of(text: String): Counts {
    val words = WORD.findAll(text).count()
    return Counts(words, ceil(words / 200.0).toInt().coerceAtLeast(1))
  }
}
