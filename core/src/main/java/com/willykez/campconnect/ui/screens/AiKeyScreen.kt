package com.willykez.campconnect.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.willykez.campconnect.data.docs.AiErrors
import com.willykez.campconnect.data.docs.AiKeyClient
import com.willykez.campconnect.ui.theme.BrandDeep
import com.willykez.campconnect.ui.theme.BrandLight
import com.willykez.campconnect.ui.theme.BrandPrimary
import com.willykez.campconnect.ui.theme.DangerRed
import com.willykez.campconnect.ui.theme.SuccessGreen
import com.willykez.campconnect.viewmodel.CampusViewModel
import kotlinx.coroutines.launch

/**
 * Each person adds their own AI key here. It is tested with the provider, then kept encrypted on the server and
 * never shown again. Document summaries and the timetable assistant use it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiKeyScreen(viewModel: CampusViewModel, modifier: Modifier = Modifier) {
  val scope = rememberCoroutineScope()
  val uriHandler = LocalUriHandler.current
  val sw = viewModel.t("en", "sw") == "sw"
  fun tr(en: String, s: String) = if (sw) s else en

  var status by remember { mutableStateOf<AiKeyClient.Status?>(null) }
  var loading by remember { mutableStateOf(true) }
  var provider by remember { mutableStateOf("gemini") }
  var model by remember { mutableStateOf("") }
  var key by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var message by remember { mutableStateOf<String?>(null) }
  var error by remember { mutableStateOf<String?>(null) }

  fun handle(r: AiKeyClient.Outcome, onOk: (AiKeyClient.Status) -> Unit = {}) {
    when (r) {
      is AiKeyClient.Outcome.Ok -> { status = r.status; error = null; onOk(r.status) }
      is AiKeyClient.Outcome.Failed -> { error = AiErrors.explain(r.reason); message = null }
    }
  }

  LaunchedEffect(Unit) {
    handle(AiKeyClient.status()) { s -> if (s.hasKey) { provider = s.provider; model = s.model } }
    loading = false
  }

  val chosen = AiKeyClient.providers.first { it.id == provider }
  val defaultModel = status?.defaultModels?.get(provider).orEmpty()

  Column(
    modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(BrandDeep, BrandPrimary, BrandLight)), RoundedCornerShape(20.dp)).padding(20.dp)) {
      Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(26.dp))
          Spacer(Modifier.width(10.dp))
          Text(tr("My AI key", "Ufunguo wangu wa AI"), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(
          tr(
            "Document summaries and the timetable assistant are made by a real AI. Add your own key from an AI provider so they work for you.",
            "Muhtasari wa nyaraka na msaidizi wa ratiba hufanywa na AI halisi. Weka ufunguo wako kutoka kwa mtoa huduma wa AI ili vifanye kazi kwako."
          ),
          color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium
        )
      }
    }

    if (loading) {
      Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(color = BrandPrimary) }
    }

    status?.let { s ->
      Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          if (s.hasKey) {
            val name = AiKeyClient.providers.firstOrNull { it.id == s.provider }?.name ?: s.provider
            Text(tr("Your key is saved ✓", "Ufunguo wako umehifadhiwa ✓"), fontWeight = FontWeight.Bold, color = SuccessGreen)
            Text("$name  ·  ${s.model.ifBlank { s.defaultModels[s.provider].orEmpty() }}  ·  …${s.hint}", style = MaterialTheme.typography.bodyMedium)
          } else if (s.aiDisabled) {
            Text(tr("AI is switched off by the app manager.", "AI imezimwa na msimamizi wa jukwaa."), fontWeight = FontWeight.Bold, color = DangerRed)
          } else if (s.sharedAvailable) {
            Text(tr("No personal key yet", "Bado huna ufunguo wako"), fontWeight = FontWeight.Bold)
            Text(
              tr("A shared key from the app manager is used for now, with a daily limit. Add your own for no limit.", "Ufunguo wa pamoja wa msimamizi unatumika kwa sasa, wenye kikomo cha kila siku. Weka wako ili usiwe na kikomo."),
              style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            Text(tr("No AI key yet", "Bado hakuna ufunguo wa AI"), fontWeight = FontWeight.Bold, color = DangerRed)
            Text(
              tr("Summaries and the timetable assistant will not work until you add one below.", "Muhtasari na msaidizi wa ratiba havitafanya kazi hadi uweke ufunguo hapa chini."),
              style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }

    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
      Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Provider", "Mtoa huduma"), fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(AiKeyClient.providers.size) { i ->
            val p = AiKeyClient.providers[i]
            FilterChip(selected = provider == p.id, onClick = { provider = p.id; model = ""; error = null }, label = { Text(p.name) }, modifier = Modifier.testTag("ai_provider_${p.id}"))
          }
        }
        Text(chosen.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { uriHandler.openUri(chosen.keyUrl) }) {
          Text(tr("Get a key from ${chosen.name}", "Pata ufunguo kutoka ${chosen.name}"))
        }
        OutlinedTextField(
          value = key, onValueChange = { key = it; error = null; message = null }, singleLine = true,
          label = { Text(tr("Paste your key", "Bandika ufunguo wako")) },
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag("ai_key_field")
        )
        OutlinedTextField(
          value = model, onValueChange = { model = it }, singleLine = true,
          label = { Text(tr("Model (optional)", "Modeli (hiari)")) },
          placeholder = { if (defaultModel.isNotBlank()) Text(defaultModel) },
          shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag("ai_model_field")
        )
        error?.let { Text(it, color = DangerRed, style = MaterialTheme.typography.bodySmall) }
        message?.let { Text(it, color = SuccessGreen, style = MaterialTheme.typography.bodySmall) }
        Button(
          onClick = {
            scope.launch {
              busy = true; error = null; message = null
              handle(AiKeyClient.save(provider, model, key)) { key = ""; message = tr("Key tested and saved. AI is ready.", "Ufunguo umejaribiwa na kuhifadhiwa. AI iko tayari.") }
              busy = false
            }
          },
          enabled = !busy && key.trim().length >= 16, shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary), modifier = Modifier.fillMaxWidth().testTag("ai_key_save")
        ) { Text(if (busy) tr("Testing…", "Inajaribu…") else tr("Test and save", "Jaribu na uhifadhi")) }
        if (status?.hasKey == true) {
          OutlinedButton(
            onClick = {
              scope.launch {
                busy = true; error = null; message = null
                handle(AiKeyClient.remove()) { key = ""; model = ""; message = tr("Your key was removed.", "Ufunguo wako umeondolewa.") }
                busy = false
              }
            },
            enabled = !busy, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag("ai_key_remove")
          ) { Text(tr("Remove my key", "Ondoa ufunguo wangu")) }
        }
        Text(
          tr(
            "Your key is tested with the provider, then stored encrypted on the server. It is never shown again and is used only for your own requests. You pay your provider directly; free tiers are enough for study use.",
            "Ufunguo wako unajaribiwa kwa mtoa huduma, kisha unahifadhiwa ukiwa umefichwa kwenye seva. Haonyeshwi tena na unatumika kwa maombi yako tu. Unamlipa mtoa huduma moja kwa moja; viwango vya bure vinatosha kwa masomo."
          ),
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
    Spacer(Modifier.height(12.dp))
  }
}
