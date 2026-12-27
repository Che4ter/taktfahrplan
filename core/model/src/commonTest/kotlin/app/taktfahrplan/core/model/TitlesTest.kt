package app.taktfahrplan.core.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitlesTest {
    @Test
    fun isAnotherTitle_onlySpelling_isFalse() {
        val same = listOf(
            "Help Desk" to "Helpdesk",
            "Emacs helpdesk" to " EMACS  Helpdesk",
            "Meet & Greet!" to "Meet + Greet",
            "Freifunk: Meetup" to "Freifunk Meetup",
            "Introdution to Rust" to "Introduction to Rust",
            "Kryptografie für alle" to "Kryptographie für alle",
        )
        for ((old, new) in same) {
            assertFalse(isAnotherTitle(old, new), "$old, $new")
            assertFalse(isAnotherTitle(new, old), "$new, $old")
        }
    }

    @Test
    fun isAnotherTitle_otherWords_isTrue() {
        val others = listOf(
            "Ukraine solidarity - Input & auction" to "Input and fundraising auction for antifascists and anarchists in Ukraine",
            "How Megacorps Work" to "How Megacorps Work (FULL)",
            "Lightning Talks Day 1" to "Lightning Talks Day 2",
            "Intro to 39C3" to "Intro to 40C3",
            "How to go" to "How to do",
            "Ruby on Rails" to "Rust on Rails",
            "TBA" to "Emacs helpdesk",
        )
        for ((old, new) in others) assertTrue(isAnotherTitle(old, new), "$old, $new")
    }
}
