package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.stackDataStore by preferencesDataStore(name = "scholar_stack_prefs")

data class StackConfig(
  val openWebUiUrl: String = "",
  val openWebUiApiKey: String = "",
  val llmModel: String = "qwen2.5:7b-instruct-q4_K_M",
  val detectorUrl: String = "",
  val detectorApiKey: String = "",
  val detectorMode: String = "fast_detect",
  val zoteroLibId: String = "",
  val zoteroApiKey: String = "",
  val zoteroLibType: String = "user",
  val remoteTunnel: String = "Tailscale",
  val systemPrompt: String =
    "You are an academic research writer. Use precise scholarly prose with varied sentence cadence. Always verify citations via search_zotero_cite() before citing, and run check_ai_score() on finalized sections.",
)

class ConfigStore(private val context: Context) {
  private object Keys {
    val OPEN_WEBUI_URL = stringPreferencesKey("open_webui_url")
    val OPEN_WEBUI_KEY = stringPreferencesKey("open_webui_key")
    val LLM_MODEL = stringPreferencesKey("llm_model")
    val DETECTOR_URL = stringPreferencesKey("detector_url")
    val DETECTOR_KEY = stringPreferencesKey("detector_key")
    val DETECTOR_MODE = stringPreferencesKey("detector_mode")
    val ZOTERO_LIB_ID = stringPreferencesKey("zotero_lib_id")
    val ZOTERO_API_KEY = stringPreferencesKey("zotero_api_key")
    val ZOTERO_LIB_TYPE = stringPreferencesKey("zotero_lib_type")
    val REMOTE_TUNNEL = stringPreferencesKey("remote_tunnel")
    val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
  }

  val configFlow: Flow<StackConfig> = context.stackDataStore.data.map { prefs ->
    StackConfig(
      openWebUiUrl = prefs[Keys.OPEN_WEBUI_URL].orEmpty(),
      openWebUiApiKey = prefs[Keys.OPEN_WEBUI_KEY].orEmpty(),
      llmModel = prefs[Keys.LLM_MODEL] ?: "qwen2.5:7b-instruct-q4_K_M",
      detectorUrl = prefs[Keys.DETECTOR_URL].orEmpty(),
      detectorApiKey = prefs[Keys.DETECTOR_KEY].orEmpty(),
      detectorMode = prefs[Keys.DETECTOR_MODE] ?: "fast_detect",
      zoteroLibId = prefs[Keys.ZOTERO_LIB_ID].orEmpty(),
      zoteroApiKey = prefs[Keys.ZOTERO_API_KEY].orEmpty(),
      zoteroLibType = prefs[Keys.ZOTERO_LIB_TYPE] ?: "user",
      remoteTunnel = prefs[Keys.REMOTE_TUNNEL] ?: "Tailscale",
      systemPrompt = prefs[Keys.SYSTEM_PROMPT]
        ?: StackConfig().systemPrompt,
    )
  }

  suspend fun save(config: StackConfig) {
    context.stackDataStore.edit { prefs ->
      prefs[Keys.OPEN_WEBUI_URL] = config.openWebUiUrl.trim().trimEnd('/')
      prefs[Keys.OPEN_WEBUI_KEY] = config.openWebUiApiKey.trim()
      prefs[Keys.LLM_MODEL] = config.llmModel.trim()
      prefs[Keys.DETECTOR_URL] = config.detectorUrl.trim().trimEnd('/')
      prefs[Keys.DETECTOR_KEY] = config.detectorApiKey.trim()
      prefs[Keys.DETECTOR_MODE] = config.detectorMode
      prefs[Keys.ZOTERO_LIB_ID] = config.zoteroLibId.trim()
      prefs[Keys.ZOTERO_API_KEY] = config.zoteroApiKey.trim()
      prefs[Keys.ZOTERO_LIB_TYPE] = config.zoteroLibType
      prefs[Keys.REMOTE_TUNNEL] = config.remoteTunnel
      prefs[Keys.SYSTEM_PROMPT] = config.systemPrompt.trim()
    }
  }
}
