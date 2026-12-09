package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.SkillSprint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillSprintCompletionRulesTest {
    private fun sprint(completed: Int, tasks: List<String> = listOf("Build", "Test"), claimed: Boolean = false) = SkillSprint(
        id = "sprint-1",
        sprintTitle = "Reliable API Sprint",
        targetSkill = "Backend",
        description = "Practice a backend skill.",
        milestoneTasks = tasks,
        completedMilestones = completed,
        badgeName = "API Builder",
        isClaimed = claimed
    )

    @Test
    fun sprintIdsAreStablePerUserAndIsolatedAcrossAccounts() {
        val first = skillSprintIdForUser("user-a", "sprint_1")
        val second = skillSprintIdForUser("user-b", "sprint_1")
        assertEquals(first, skillSprintIdForUser("user-a", "sprint_1"))
        assertNotEquals(first, second)
    }

    @Test
    fun sprintCannotBeClaimedUntilEveryMilestoneIsComplete() {
        assertFalse(isSprintReadyToClaim(sprint(completed = 0)))
        assertFalse(isSprintReadyToClaim(sprint(completed = 1)))
        assertTrue(isSprintReadyToClaim(sprint(completed = 2)))
    }

    @Test
    fun milestonesCannotBeSkippedAndEarlierMilestonesCanBeReopened() {
        assertEquals(1, nextSprintCompletedMilestones(currentCompleted = 0, totalMilestones = 4, selectedIndex = 0))
        assertEquals(2, nextSprintCompletedMilestones(currentCompleted = 1, totalMilestones = 4, selectedIndex = 1))
        assertEquals(1, nextSprintCompletedMilestones(currentCompleted = 2, totalMilestones = 4, selectedIndex = 1))
        assertNull(nextSprintCompletedMilestones(currentCompleted = 0, totalMilestones = 4, selectedIndex = 3))
        assertNull(nextSprintCompletedMilestones(currentCompleted = 2, totalMilestones = 4, selectedIndex = 4))
    }
    @Test
    fun emptyOrAlreadyClaimedSprintCannotBeClaimedAgain() {
        assertFalse(isSprintReadyToClaim(sprint(completed = 0, tasks = emptyList())))
        assertFalse(isSprintReadyToClaim(sprint(completed = 2, claimed = true)))
    }
}
