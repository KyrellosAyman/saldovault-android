package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class CategoryIconsTest {
    @Test fun namedEmojiOptionsKeepTheirExistingValuesAndIconIdentity() {
        val expected=linkedMapOf(
            "🍽" to "lucide:utensils",
            "☕" to "lucide:coffee",
            "🛒" to "lucide:shopping-cart",
            "🚗" to "lucide:car",
            "✈" to "lucide:plane",
            "⌂" to "lucide:house",
            "♥" to "lucide:heart",
            "🎓" to "lucide:graduation-cap",
            "🎁" to "lucide:gift",
            "🐾" to "lucide:paw-print",
            "🏋" to "lucide:dumbbell",
            "💼" to "lucide:briefcase",
            "🏦" to "lucide:landmark",
            "💎" to "lucide:gem",
            "🤝" to "lucide:handshake",
            "👶" to "lucide:baby",
            "⛽" to "lucide:fuel",
            "👕" to "lucide:shirt",
            "💻" to "lucide:laptop",
            "🌳" to "lucide:trees"
        )
        assertEquals(45,categoryIcons.size)
        assertEquals(45,categoryIcons.map { it.key }.toSet().size)
        assertEquals(45,categoryIcons.map { it.resource }.toSet().size)
        assertTrue(categoryIcons.all { it.english.isNotBlank()&&it.arabic.isNotBlank() })
        val named=categoryIcons.filter { it.emoji.isNotEmpty() }
        assertEquals(expected.keys.toList(),named.map { it.emoji })
        assertEquals(expected,named.associate { it.emoji to it.key })
    }
}
