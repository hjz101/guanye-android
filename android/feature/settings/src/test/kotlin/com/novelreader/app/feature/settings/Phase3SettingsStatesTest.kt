package com.novelreader.app.feature.settings

import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRuleStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3SettingsStatesTest {

    @Test
    fun ttsSettingsSwitchesEngineVoiceRatePitchAndToggles() {
        val holder = TtsSettingsStateHolder()
        assertEquals(TtsEngineOption.SYSTEM, holder.uiState.value.engine)

        holder.selectEngine(TtsEngineOption.EDGE_TTS)
        assertEquals(TtsEngineOption.EDGE_TTS, holder.uiState.value.engine)
        assertTrue(holder.uiState.value.selectedVoiceId.startsWith("zh-CN-"))

        holder.setSpeechRate(3.5f)
        assertEquals(2.5f, holder.uiState.value.speechRate, 1e-5f)

        holder.setPitch(0.2f)
        assertEquals(0.5f, holder.uiState.value.pitch, 1e-5f)

        holder.setMultiVoiceDialogue(true)
        holder.setSmartSpeedSilenceSkip(false)
        holder.setDefaultSleepTimerMinutes(-1)
        assertTrue(holder.uiState.value.multiVoiceDialogueEnabled)
        assertFalse(holder.uiState.value.smartSpeedSilenceSkip)
        assertEquals(-1, holder.uiState.value.defaultSleepTimerMinutes)
    }

    @Test
    fun rulesManagerSupportsCrudAndLegadoJsonImportExport() {
        val holder = RulesManagerStateHolder()
        val r1 = holder.createNewReplaceRule("去广告", "求月票", "", isRegex = false, scope = "")
        holder.upsertReplaceRule(r1)
        assertEquals(1, holder.uiState.value.replaceRules.size)

        holder.toggleReplaceRule(r1.id)
        assertFalse(holder.uiState.value.replaceRules.first().isEnabled)

        val imported = holder.importLegadoReplaceRulesJson(
            """[{"name":"净空格","pattern":"\\s{2,}","replacement":" ","isRegex":true,"isEnabled":true}]"""
        )
        assertTrue(imported.isSuccess)
        assertEquals(2, holder.uiState.value.replaceRules.size)

        val exported = holder.exportLegadoReplaceRulesJson()
        assertTrue(exported.contains("去广告"))
        assertTrue(exported.contains("净空格"))

        val h1 = holder.createNewHighlightRule(
            name = "书名号",
            pattern = "《[^》]+》",
            isRegex = true,
            color = HighlightInkColor.CINNABAR,
            style = HighlightRuleStyle.UNDERLINE,
            scope = ""
        )
        holder.upsertHighlightRule(h1)
        assertEquals(1, holder.uiState.value.highlightRules.size)
        holder.deleteHighlightRule(h1.id)
        assertTrue(holder.uiState.value.highlightRules.isEmpty())
    }

    @Test
    fun translationAndOcrSettingsStaysGmsFreeAndTracksOcrMode() {
        val holder = TranslationAndOcrStateHolder()
        assertTrue(holder.uiState.value.isGmsFree)
        assertFalse(holder.uiState.value.isTranslationConfigured)

        holder.updateApiEndpoint("https://api.example.com/v1/chat/completions")
        holder.updateApiKey("sk-test")
        holder.selectTargetLanguage("English")
        holder.selectOcrMode(OcrProviderMode.LOCAL_ONNX)
        holder.updateLocalOnnxModelPath("/sdcard/Guanye/ocr/")

        val state = holder.uiState.value
        assertTrue(state.isTranslationConfigured)
        assertEquals("English", state.targetLanguage)
        assertEquals(OcrProviderMode.LOCAL_ONNX, state.ocrMode)
        assertEquals("/sdcard/Guanye/ocr/", state.localOnnxModelPath)
    }
}
