package com.saldovault.app

import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.SemanticsMatcher

/** Compare rendered content while ignoring Unicode direction-isolation markers, never money digits. */
internal fun hasVisibleText(expected:String)=SemanticsMatcher("Visible text equals '$expected'") { node->
    node.config.getOrNull(SemanticsProperties.Text)?.any { value->
        value.text.filterNot { it in '\u2066'..'\u2069' || it=='\u200e' || it=='\u200f' }==expected
    }==true
}
