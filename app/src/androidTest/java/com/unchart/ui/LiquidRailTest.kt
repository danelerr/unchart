package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * The finger always gets the choice under it, also right after the rail changes size. On December 13 the gesture kept
 * the old measurements: a touch followed another token, and past the end the app closed.
 */
class LiquidRailTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aTouchLandsOnWhatIsUnderItWhenTheRailChangesSize() {
        var items by mutableStateOf(listOf("a", "b", "c", "d", "e", "f"))
        var chosen by mutableStateOf("a")
        compose.setContent {
            val backdrop = rememberLayerBackdrop()
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop))
            // As on the main screen: one list per composition, shared by everything the rail asks.
            val shown = items
            LiquidRail(shown.size, shown.indexOf(chosen), { chosen = shown[it] }, backdrop, dark = true, height = 56.dp,
                label = { shown[it] }, modifier = Modifier.width(300.dp)) { Text(shown[it]) }
        }
        fun tap(item: String) {
            compose.onNodeWithContentDescription(item).performTouchInput { click() }
            compose.waitForIdle()
            assertEquals(item, chosen)
        }
        tap("f")
        for (next in listOf(listOf("a", "b", "c", "d", "e"), listOf("a", "b"), listOf("e", "d", "c", "b", "a"), listOf("a", "b", "c", "d", "e", "g", "h"))) {
            compose.runOnIdle { chosen = next.first(); items = next }
            compose.waitForIdle()
            next.reversed().forEach(::tap)
        }
    }
}
