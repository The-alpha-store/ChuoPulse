package com.willykez.campconnect.data.docs

import com.willykez.campconnect.data.supabase.Backend
import org.json.JSONObject

/** Saves, checks and removes the signed-in person's own AI key (kept encrypted on the server, never sent back). */
object AiKeyClient {

  class Status(
    val hasKey: Boolean,
    val provider: String,
    val model: String,
    val hint: String,
    val sharedAvailable: Boolean,
    val aiDisabled: Boolean,
    val defaultModels: Map<String, String>
  )

  sealed interface Outcome {
    data class Ok(val status: Status) : Outcome
    data class Failed(val reason: String) : Outcome
  }

  /** The providers a person can choose: id, name, where to get a key, and whether a free tier is known. */
  class Provider(val id: String, val name: String, val keyUrl: String, val note: String)

  val providers = listOf(
    Provider("gemini", "Google Gemini", "https://aistudio.google.com/apikey", "Has a free tier. Good first choice."),
    Provider("groq", "Groq", "https://console.groq.com/keys", "Has a free tier and is very fast."),
    Provider("openai", "OpenAI", "https://platform.openai.com/api-keys", "Needs a billing account."),
    Provider("anthropic", "Claude (Anthropic)", "https://console.anthropic.com/settings/keys", "Needs a billing account."),
    Provider("openrouter", "OpenRouter", "https://openrouter.ai/keys", "One key for many models.")
  )

  suspend fun status(): Outcome = call(JSONObject().put("action", "status"))

  suspend fun save(provider: String, model: String, key: String): Outcome =
    call(JSONObject().put("action", "save").put("provider", provider).put("model", model.trim()).put("key", key.trim()))

  suspend fun remove(): Outcome = call(JSONObject().put("action", "remove"))

  private suspend fun call(payload: JSONObject): Outcome {
    if (!Backend.live) return Outcome.Failed("not_configured")
    var token = Backend.tokenSource?.invoke() ?: return Outcome.Failed("signed_out")
    return try {
      var r = Backend.client.invokeFunction("ai-key", payload, token)
      if (r.code == 401) {
        token = Backend.tokenRefresh?.invoke() ?: return Outcome.Failed("signed_out")
        r = Backend.client.invokeFunction("ai-key", payload, token)
      }
      if (!r.isSuccessful) {
        val code = runCatching { r.jsonObject().optString("error") }.getOrDefault("")
        return Outcome.Failed(code.ifBlank { "failed" })
      }
      val o = r.jsonObject()
      val models = HashMap<String, String>()
      o.optJSONObject("default_models")?.let { m -> m.keys().forEach { k -> models[k] = m.optString(k) } }
      Outcome.Ok(
        Status(
          hasKey = o.optBoolean("has_key"), provider = o.optString("provider"), model = o.optString("model"),
          hint = o.optString("hint"), sharedAvailable = o.optBoolean("shared_available"),
          aiDisabled = o.optBoolean("ai_disabled"), defaultModels = models
        )
      )
    } catch (e: Exception) {
      Outcome.Failed("network")
    }
  }
}
