package com.novelreader.app.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4SettingsStatesTest {

    @Test
    fun aiCompanionSettingsValidatesEndpointTemperatureAndSpoilerGuard() {
        val holder = AiCompanionSettingsStateHolder()
        assertFalse(holder.uiState.value.isConfigured)
        assertTrue(holder.uiState.value.spoilerFreeGuardEnabled)

        holder.updateEndpointUrl("https://api.example.com/v1/chat/completions")
        holder.updateModelName("deepseek-chat")
        holder.updateApiKey("sk-secret")
        holder.setTemperature(2.0f)
        holder.setSpoilerFreeGuard(false)

        val state = holder.uiState.value
        assertTrue(state.isConfigured)
        assertEquals(1.5f, state.temperature, 1e-5f)
        assertFalse(state.spoilerFreeGuardEnabled)
    }

    @Test
    fun privacyLockSettingsTogglesBiometricFlagSecureAndGraceSeconds() {
        val holder = PrivacyLockStateHolder()
        assertFalse(holder.uiState.value.biometricLockEnabled)
        assertTrue(holder.uiState.value.flagSecureScreenshotShield)
        assertTrue(holder.uiState.value.abortRadarOnLock)

        holder.setBiometricLockEnabled(true)
        holder.setAutoLockGraceSeconds(60)
        holder.setFlagSecureEnabled(false)

        val state = holder.uiState.value
        assertTrue(state.biometricLockEnabled)
        assertEquals(60, state.autoLockGraceSeconds)
        assertFalse(state.flagSecureScreenshotShield)
    }

    @Test
    fun diagnosticLogsFiltersByCategoryKeywordAndClears() {
        val entries = listOf(
            DiagnosticLogEntryUi("1", "10:00:01", DiagnosticLogCategoryUi.SYNC, DiagnosticLogLevelUi.INFO, "WebDAV merged 3 books"),
            DiagnosticLogEntryUi("2", "10:00:02", DiagnosticLogCategoryUi.AI, DiagnosticLogLevelUi.ERROR, "SSE timeout on endpoint")
        )
        val holder = DiagnosticLogsStateHolder(entries)
        assertEquals(2, holder.uiState.value.filteredEntries.size)

        holder.selectCategory(DiagnosticLogCategoryUi.AI)
        assertEquals(listOf("2"), holder.uiState.value.filteredEntries.map { it.id })

        holder.selectCategory(null)
        holder.updateSearchQuery("webdav")
        assertEquals(listOf("1"), holder.uiState.value.filteredEntries.map { it.id })

        holder.clearLogs()
        assertTrue(holder.uiState.value.entries.isEmpty())
    }
}
