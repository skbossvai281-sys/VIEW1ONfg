package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.theme.DarkBlackBg
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GradientButton
import com.example.ui.theme.NeonBadge
import com.example.ui.theme.PremiumDarkBackdrop
import com.example.ui.theme.View1onTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class PremiumDesignSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun view1onTheme_defaultsToDarkCosmicPurpleAndElectricBlue() {
        var capturedPrimary = DeepPurple
        var capturedSecondary = ElectricCyan
        var capturedBackground = DarkBlackBg

        composeRule.setContent {
            View1onTheme {
                capturedPrimary = MaterialTheme.colorScheme.primary
                capturedSecondary = MaterialTheme.colorScheme.secondary
                capturedBackground = MaterialTheme.colorScheme.background
            }
        }

        assertEquals(DeepPurple, capturedPrimary)
        assertEquals(ElectricCyan, capturedSecondary)
        assertEquals(DarkBlackBg, capturedBackground)
    }

    @Test
    fun stage1Components_renderGlassCardNeonBadgeAndTriggerGradientButton() {
        var clicked = false

        composeRule.setContent {
            View1onTheme {
                PremiumDarkBackdrop {
                    GlassCard(modifier = Modifier.testTag("stage1_glass_card")) {
                        NeonBadge(text = "Stage 1 Active")
                        Text("Glassmorphism Surface")
                        GradientButton(
                            onClick = { clicked = true },
                            modifier = Modifier.testTag("stage1_gradient_btn")
                        ) {
                            Text("Explore Feed")
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("stage1_glass_card").assertIsDisplayed()
        composeRule.onNodeWithText("Stage 1 Active").assertIsDisplayed()
        composeRule.onNodeWithText("Glassmorphism Surface").assertIsDisplayed()
        composeRule.onNodeWithTag("stage1_gradient_btn").performClick()
        assertTrue(clicked)
    }
}
