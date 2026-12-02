package com.willykez.campconnect.data.docs

/** One place for what the AI errors mean in plain words, so every screen says the same thing. */
object AiErrors {
  fun explain(reason: String): String = when (reason) {
    "ai_not_configured", "not_configured" ->
      "No AI key yet. Open the menu, tap “My AI key” and add your own key."
    "ai_key_rejected" ->
      "Your AI provider did not accept the key. Open “My AI key” and check it or paste a new one."
    "ai_key_unreadable" ->
      "Your saved AI key can no longer be read. Open “My AI key” and save it again."
    "ai_model_not_found" ->
      "That AI model is not available for your key. Open “My AI key” and clear the model name to use the default."
    "ai_no_credit" ->
      "Your AI provider says the account has no credit or quota left. Add credit, wait, or use another key."
    "ai_disabled" -> "AI has been switched off by the app manager."
    "daily_limit" -> "The shared AI allowance for today is used up. Add your own key in “My AI key” to continue."
    "ai_busy" -> "The AI service is busy. Try again in a minute."
    "ai_timeout" -> "The AI took too long to answer. Try a smaller file."
    "ai_blocked" -> "The AI could not read that file."
    "text_too_short" -> "That file has too little text to read."
    "text_too_large" -> "That file is too large. Split it into smaller files."
    "campus_paused" -> "Your campus is paused at the moment."
    "not_authorized" -> "This account cannot use AI."
    "network", "signed_out" -> "No connection. Connect to the internet and try again."
    "key_format" -> "That does not look like an AI key. Copy the whole key and paste it again."
    "unknown_provider" -> "Choose one of the listed AI providers."
    else -> "The AI could not do that. Try again in a moment."
  }
}
