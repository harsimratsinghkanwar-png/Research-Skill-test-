package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AcademicStackClient
import com.example.data.ConfigStore
import com.example.data.DeliverableFile
import com.example.data.DetectionResult
import com.example.data.HealthReport
import com.example.data.ManuscriptAnalyzer
import com.example.data.ReviewResult
import com.example.data.StackAssets
import com.example.data.StackConfig
import com.example.data.StylometricReport
import com.example.data.UploadedDocument
import com.example.data.ZoteroCitationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
  DRAFT,
  DETECT,
  CITE,
  STACK,
}

data class UiState(
  val activeTab: AppTab = AppTab.DRAFT,
  val config: StackConfig = StackConfig(),
  val healthReport: HealthReport? = null,
  val isPinging: Boolean = false,
  // Draft
  val draftPrompt: String = "",
  val draftOutput: String = "",
  val injectedReferences: List<ZoteroCitationItem> = emptyList(),
  val isDrafting: Boolean = false,
  val draftError: String? = null,
  // Detect & Deep Peer Review
  val detectInput: String = "",
  val detectMode: String = "fast_detect",
  val attachedDocument: UploadedDocument? = null,
  val localReport: StylometricReport? = null,
  val reviewVenue: String = "Journal Article",
  val isDetecting: Boolean = false,
  val detectResult: DetectionResult? = null,
  val detectError: String? = null,
  val isReviewing: Boolean = false,
  val reviewResult: ReviewResult? = null,
  val reviewError: String? = null,
  val showRawJson: Boolean = false,
  // Cite
  val citeQuery: String = "",
  val citeFormat: String = "bibtex",
  val isSearchingCite: Boolean = false,
  val citeResults: List<ZoteroCitationItem> = emptyList(),
  val citeError: String? = null,
  // Stack bundle
  val deliverables: List<DeliverableFile> = emptyList(),
  val selectedDeliverableId: String = "F1",
  val stackSubTab: Int = 0, // 0=Bundle, 1=Tiers, 2=Config
  val snackMessage: String? = null,
)

class ScholarStackViewModel(application: Application) : AndroidViewModel(application) {
  private val configStore = ConfigStore(application.applicationContext)
  private val client = AcademicStackClient()

  private val _uiState = MutableStateFlow(
    UiState(deliverables = StackAssets.loadDeliverables(application.applicationContext))
  )
  val uiState: StateFlow<UiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      configStore.configFlow.collect { cfg ->
        _uiState.update { it.copy(config = cfg, detectMode = cfg.detectorMode) }
      }
    }
  }

  fun selectTab(tab: AppTab) {
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun selectStackSubTab(index: Int) {
    _uiState.update { it.copy(stackSubTab = index) }
  }

  fun openConfig() {
    _uiState.update { it.copy(activeTab = AppTab.STACK, stackSubTab = 2) }
  }

  fun selectDeliverable(id: String) {
    _uiState.update { it.copy(selectedDeliverableId = id) }
  }

  fun consumeSnack() {
    _uiState.update { it.copy(snackMessage = null) }
  }

  fun showSnack(msg: String) {
    _uiState.update { it.copy(snackMessage = msg) }
  }

  // Config
  fun saveConfig(updated: StackConfig) {
    viewModelScope.launch {
      configStore.save(updated)
      _uiState.update { it.copy(config = updated, detectMode = updated.detectorMode, snackMessage = "Configuration saved") }
    }
  }

  fun pingEndpoints() {
    viewModelScope.launch {
      _uiState.update { it.copy(isPinging = true) }
      val report = client.checkHealth(_uiState.value.config)
      _uiState.update { it.copy(isPinging = false, healthReport = report) }
    }
  }

  // Draft
  fun updateDraftPrompt(text: String) {
    _uiState.update { it.copy(draftPrompt = text, draftError = null) }
  }

  fun updateDraftOutput(text: String) {
    _uiState.update { it.copy(draftOutput = text) }
  }

  fun clearDraft() {
    _uiState.update { it.copy(draftPrompt = "", draftOutput = "", injectedReferences = emptyList(), draftError = null) }
  }

  fun runDraft() {
    val prompt = _uiState.value.draftPrompt.trim()
    if (prompt.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isDrafting = true, draftError = null) }
      val res = client.generateDraft(_uiState.value.config, prompt, _uiState.value.draftOutput)
      res.onSuccess { generated ->
        _uiState.update { state ->
          val combined = if (state.draftOutput.isBlank()) generated else "${state.draftOutput}\n\n$generated"
          state.copy(isDrafting = false, draftOutput = combined, draftPrompt = "")
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isDrafting = false, draftError = err.message ?: "Draft request failed") }
      }
    }
  }

  fun sendDraftToDetect() {
    val text = _uiState.value.draftOutput.ifBlank { _uiState.value.draftPrompt }
    _uiState.update {
      it.copy(
        detectInput = text,
        localReport = ManuscriptAnalyzer.analyzeLocal(text),
        attachedDocument = null,
        activeTab = AppTab.DETECT,
      )
    }
    if (text.isNotBlank() && _uiState.value.config.detectorUrl.isNotBlank()) {
      runDetect()
    }
  }

  // Detect & Upload & Deep Mock Peer Review
  fun updateDetectInput(text: String) {
    _uiState.update {
      it.copy(
        detectInput = text,
        localReport = ManuscriptAnalyzer.analyzeLocal(text),
        detectError = null,
        reviewError = null,
      )
    }
  }

  fun attachDocument(uri: Uri) {
    val appCtx = getApplication<Application>().applicationContext
    viewModelScope.launch {
      ManuscriptAnalyzer.readUri(appCtx, uri)
        .onSuccess { doc ->
          val extracted = doc.extractedText
          _uiState.update { state ->
            val updatedText = extracted ?: state.detectInput
            state.copy(
              attachedDocument = doc,
              detectInput = updatedText,
              localReport = extracted?.let { ManuscriptAnalyzer.analyzeLocal(it) } ?: state.localReport,
              detectError = null,
              reviewError = null,
              snackMessage = if (extracted != null) {
                "Loaded ${doc.fileName} (${doc.sizeLabel})"
              } else {
                "Attached ${doc.fileName} (${doc.sizeLabel}) — PDF parsed on server"
              },
            )
          }
        }
        .onFailure { err ->
          _uiState.update { it.copy(detectError = err.message ?: "Failed to read file.") }
        }
    }
  }

  fun clearAttachedDocument() {
    _uiState.update { it.copy(attachedDocument = null) }
  }

  fun setDetectMode(mode: String) {
    _uiState.update { it.copy(detectMode = mode) }
  }

  fun setReviewVenue(venue: String) {
    _uiState.update { it.copy(reviewVenue = venue) }
  }

  fun toggleRawJson() {
    _uiState.update { it.copy(showRawJson = !it.showRawJson) }
  }

  fun runDetect() {
    val doc = _uiState.value.attachedDocument
    val text = _uiState.value.detectInput.trim()
    if (text.isEmpty() && doc == null) return
    val mode = _uiState.value.detectMode
    viewModelScope.launch {
      _uiState.update { it.copy(isDetecting = true, detectError = null) }
      val res = if (doc != null && doc.extractedText == null) {
        // Binary PDF -> send multipart directly to FastAPI pypdf endpoint
        client.uploadFileForDetect(_uiState.value.config, doc, mode)
      } else {
        client.runDetect(_uiState.value.config, text, mode)
      }
      res.onSuccess { result ->
        _uiState.update { it.copy(isDetecting = false, detectResult = result) }
      }.onFailure { err ->
        _uiState.update { it.copy(isDetecting = false, detectError = err.message ?: "Detection failed") }
      }
    }
  }

  fun runPeerReview() {
    val doc = _uiState.value.attachedDocument
    val text = _uiState.value.detectInput.trim()
    if (text.isEmpty() && doc == null) return
    val mode = _uiState.value.detectMode
    val venue = _uiState.value.reviewVenue
    viewModelScope.launch {
      _uiState.update { it.copy(isReviewing = true, reviewError = null) }
      val res = client.runPeerReview(_uiState.value.config, text, venue, mode, doc)
      res.onSuccess { review ->
        _uiState.update {
          it.copy(
            isReviewing = false,
            reviewResult = review,
            detectResult = review.aiDetection ?: it.detectResult,
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isReviewing = false, reviewError = err.message ?: "Peer review failed") }
      }
    }
  }

  // Cite
  fun updateCiteQuery(query: String) {
    _uiState.update { it.copy(citeQuery = query, citeError = null) }
  }

  fun setCiteFormat(format: String) {
    _uiState.update { it.copy(citeFormat = format) }
  }

  fun searchZotero() {
    val query = _uiState.value.citeQuery.trim()
    if (query.isEmpty()) return
    val fmt = _uiState.value.citeFormat
    viewModelScope.launch {
      _uiState.update { it.copy(isSearchingCite = true, citeError = null) }
      val res = client.searchZotero(_uiState.value.config, query, fmt)
      res.onSuccess { items ->
        _uiState.update { it.copy(isSearchingCite = false, citeResults = items) }
      }.onFailure { err ->
        _uiState.update { it.copy(isSearchingCite = false, citeError = err.message ?: "Zotero query failed") }
      }
    }
  }

  fun insertCitationIntoDraft(item: ZoteroCitationItem) {
    _uiState.update { state ->
      val updatedDraft = if (state.draftOutput.isBlank()) {
        item.inlineCite
      } else {
        "${state.draftOutput.trimEnd()} ${item.inlineCite}"
      }
      val refs = if (state.injectedReferences.any { it.key == item.key }) {
        state.injectedReferences
      } else {
        state.injectedReferences + item
      }
      state.copy(
        draftOutput = updatedDraft,
        injectedReferences = refs,
        snackMessage = "Inserted ${item.inlineCite}",
      )
    }
  }
}
