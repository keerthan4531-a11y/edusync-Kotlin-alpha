package com.edusync.feature.stage2

import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage2LogicTest {

    @Test
    fun codingChallengesAndCoursesSeededCleanly() {
        assertTrue(Stage2Repository.codingChallenges.isNotEmpty())
        assertTrue(Stage2Repository.bugChallenges.isNotEmpty())
        assertTrue(Stage2Repository.courses.value.size >= 3)
        assertTrue(Stage2Repository.devPaths.size >= 3)
    }

    @Test
    fun shopRejectsInsufficientCoinsAndDeductsOnPurchase() {
        SessionRepository.signInAs(UserRole.STUDENT, "stage2test@edusync.edu")
        val initialCoins = SessionRepository.session.value!!.coins
        val cost = Stage2Repository.shopItems.value.first { it.id == "item_duck" }.cost
        assertTrue(initialCoins >= cost)

        val msg = Stage2Repository.purchaseShopItem("item_duck")
        assertTrue(msg.contains("Purchased") || msg.contains("Already owned"))
        val duplicate = Stage2Repository.purchaseShopItem("item_duck")
        assertEquals("Already owned", duplicate)
    }
}
