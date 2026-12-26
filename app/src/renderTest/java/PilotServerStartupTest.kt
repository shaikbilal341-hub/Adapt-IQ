package com.example.adaptiq

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.adaptiq.sync.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PilotServerStartupTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val recent = "https://notification-relationships-rpm-roman.trycloudflare.com/"
    private val earlier = "https://vegetables-lows-hostels-rewards.trycloudflare.com/"
    private fun preferences(): android.content.SharedPreferences {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure)
            WorkManager.initialize(context, Configuration.Builder().build())
        return context.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE)
    }

    @Test fun freshInstallOpensParticipantFormWithItsConfiguredServer() {
        preferences().edit().clear().commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("Your details").assertIsDisplayed()
            ui.onNodeWithText("Show activities").assertExists()
            assertEquals(getDefaultBaseUrl(), AdaptIqHttpClient.baseUrl)
            if (getDefaultBaseUrl() == PILOT_STUDY_SERVER) ui.onNodeWithText("Server settings").assertDoesNotExist()
        }
    }

    @Test fun savedPilotAddressIsMigratedAcrossRecreationInTheConfiguredBuild() {
        val prefs = preferences()
        prefs.edit().clear().putString("address", recent).putString("device", "test-device").commit()
        val expected = if (getDefaultBaseUrl() == PILOT_STUDY_SERVER) PILOT_STUDY_SERVER else recent
        ActivityScenario.launch(MainActivity::class.java).use {
            it.recreate()
            assertEquals(expected, prefs.getString("address", null))
            assertEquals(expected, AdaptIqHttpClient.baseUrl)
            assertEquals("test-device", prefs.getString("device", null))
        }
    }

    @Test fun onlyKnownPilotOriginsMoveToThisParticularReleaseServer() {
        val separateStudy = "https://independent.example/"
        for (address in listOf(null, recent, earlier, "https://research.example.invalid/"))
            assertEquals(PILOT_STUDY_SERVER, participantServer(address, PILOT_STUDY_SERVER))
        assertEquals(separateStudy, participantServer(separateStudy, PILOT_STUDY_SERVER))
        assertEquals(recent, participantServer(recent, separateStudy))
    }

    @Test fun uploadingAnExistingSessionRequiresPositiveVerificationBeforeSwitching() = runBlocking {
        val verifiedAt = mutableListOf<String>()
        assertThrows(IOException::class.java) {
            runBlocking { verifiedStudyOrigin(recent, PILOT_STUDY_SERVER) { verifiedAt += it; false } }
        }
        assertEquals(PILOT_STUDY_SERVER, verifiedStudyOrigin(recent, PILOT_STUDY_SERVER) { verifiedAt += it; true })
        assertEquals(listOf(PILOT_STUDY_SERVER, PILOT_STUDY_SERVER), verifiedAt)
        val other = "https://independent.example/"
        assertEquals(other, verifiedStudyOrigin(other, PILOT_STUDY_SERVER) { error("Unexpected verification") })
    }
}
