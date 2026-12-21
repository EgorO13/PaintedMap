package com.paintedmap

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.paintedmap.ui.screens.profile.ProfileAction
import com.paintedmap.ui.screens.profile.ProfileScreen
import com.paintedmap.ui.screens.profile.ProfileUiState
import com.paintedmap.ui.theme.PaintedMapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileScreenSubscriptionUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun clickSubscribe() {
        val actions = mutableListOf<ProfileAction>()
        val state = ProfileUiState(
            userId = 2,
            userName = "Chris Columbus",
            userNickName = "columbus",
            isOwnProfile = false,
            isSubscribed = false
        )

        composeRule.setContent {
            PaintedMapTheme {
                ProfileScreen(PaddingValues(0.dp), state) { actions.add(it) }
            }
        }

        val btn = composeRule.onNodeWithText("Подписаться")
        btn.assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        btn.performClick()
        assertEquals(listOf(ProfileAction.ToggleSubscriptionClicked), actions)
    }

    @Test
    fun clickUnsubscribe() {
        val actions = mutableListOf<ProfileAction>()
        val state = ProfileUiState(
            userId = 2,
            userName = "Chris Columbus",
            userNickName = "columbus",
            isOwnProfile = false,
            isSubscribed = true
        )

        composeRule.setContent {
            PaintedMapTheme {
                ProfileScreen(PaddingValues(0.dp), state) { actions.add(it) }
            }
        }

        val btn = composeRule.onNodeWithText("Отписаться")
        btn.assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        btn.performClick()
        assertEquals(listOf(ProfileAction.ToggleSubscriptionClicked), actions)
    }

    @Test
    fun buttonDisabledOnLoading() {
        val state = ProfileUiState(
            userId = 2,
            userName = "Chris Columbus",
            userNickName = "columbus",
            isOwnProfile = false,
            isSubscribed = false,
            isSubscriptionLoading = true
        )

        composeRule.setContent {
            PaintedMapTheme {
                ProfileScreen(PaddingValues(0.dp), state) {}
            }
        }

        composeRule.onNodeWithText("Подписаться")
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }
}