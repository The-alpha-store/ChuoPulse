package com.willykez.campconnect.data.docs

import com.willykez.campconnect.data.supabase.Backend
import org.json.JSONObject

object TimetableAiClient {

  sealed interface Outcome {
    data class Success(val proposal: JSONObject) : Outcome
    data class Unavailable(val reason: String) : Outcome
  }

  suspend fun propose(text: String, fileName: String, context: JSONObject): Outcome {
    if (!Backend.live) return Outcome.Unavailable("not_configured")
    var token = Backend.tokenSource?.invoke() ?: return Outcome.Unavailable("signed_out")
    val payload = JSONObject().put("text", text.take(TimetableText.MAX_CHARS)).put("file_name", fileName).put("context", context)
    return try {
      var r = Backend.client.invokeFunction("ai-timetable", payload, token)
      if (r.code == 401) {
        token = Backend.tokenRefresh?.invoke() ?: return Outcome.Unavailable("signed_out")
        r = Backend.client.invokeFunction("ai-timetable", payload, token)
      }
      if (!r.isSuccessful) {
        val code = runCatching { r.jsonObject().optString("error") }.getOrDefault("")
        return Outcome.Unavailable(code.ifBlank { "failed" })
      }
      val proposal = r.jsonObject().optJSONObject("proposal")
      if (proposal == null) Outcome.Unavailable("empty") else Outcome.Success(proposal)
    } catch (e: Exception) {
      Outcome.Unavailable("network")
    }
  }

  fun explain(reason: String): String = when (reason) {
    "not_authorized" -> "Only campus administrators can use the timetable assistant."
    else -> AiErrors.explain(reason)
  }
}
