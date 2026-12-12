package com.saldovault.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import org.junit.Test

class AdaptiveInterfaceTest {
    @get:Rule val ui=createEmptyComposeRule()

    @Test fun largeAmountsAndSearchInEnglishAndArabic() {
        for(arabic in listOf(false,true)) {
            val label=if(arabic)"الحساب" else "Account"
            val unit=if(arabic)"بنك" else "Bank"
            val options=(1..36).map { it.toString() to "$unit $it" }
            val amount="1,000,000.32 EGP"
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        var choice by remember { mutableStateOf("1") }
                        val density=LocalDensity.current.density
                        CompositionLocalProvider(LocalArabic provides arabic,
                            LocalDensity provides Density(density,1.55f),
                            LocalLayoutDirection provides if(arabic) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            MaterialTheme(colorScheme=vaultColorScheme(arabic),typography=compactTypography(arabic)) {
                                Column(Modifier.safeDrawingPadding().width(300.dp).verticalScroll(rememberScrollState())) {
                                    SurfaceCard {
                                        ValueLine(label,amount,valueModifier=Modifier.testTag("large-value"))
                                        Choice(label,choice,options) { choice=it }
                                    }
                                }
                            }
                        }
                    }
                }
                ui.onNodeWithTag("large-value",useUnmergedTree=true).assertTextEquals(amount).assertIsDisplayed()
                ui.onNodeWithContentDescription(label).performScrollTo().performClick()
                ui.onNode(hasSetTextAction()).performTextInput("٣٦")
                ui.onNode(hasText("$unit 36") and hasClickAction()).performScrollTo().performClick()
                ui.onNodeWithContentDescription(label).assert(hasText("$unit 36"))
            }
        }
    }
}
