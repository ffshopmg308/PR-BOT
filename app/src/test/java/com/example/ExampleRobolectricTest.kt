package com.example

import android.content.Context
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.engine.browser.LocalDemoServer
import com.example.ui.navigation.PrBotApp
import com.example.ui.theme.PrBotTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name matches PR Bot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PR Bot", context.getString(R.string.app_name))
    }

    @Test
    fun `home screen renders controls and navigates across tabs`() {
        composeTestRule.setContent {
            PrBotTheme(darkTheme = true) {
                PrBotApp()
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("session_counter_value").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("start_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("stop_emergency_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_target_site_button").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_activity").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_current_state").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("task_cap_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `local demo server serves task page and profile variants`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = LocalDemoServer()
        try {
            val port = server.start(scope)
            assertTrue(port > 0)

            val tasksConn = URL("http://127.0.0.1:$port/tasks").openConnection() as HttpURLConnection
            val tasksBody = tasksConn.inputStream.bufferedReader().readText()
            assertTrue(tasksBody.contains("Commencer"))

            val profileConn = URL("http://127.0.0.1:$port/profile/camerndlaz?followed=1").openConnection() as HttpURLConnection
            val profileBody = profileConn.inputStream.bufferedReader().readText()
            assertTrue(profileBody.contains("Abonné"))
        } finally {
            server.stop()
            scope.cancel()
        }
    }
}
