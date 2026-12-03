package com.example.gemini.data.orch

import org.junit.Assert.assertEquals
import org.junit.Test

class OrchTaskBoardTest {
    @Test
    fun parsesBoardJsonIntoRows() {
        val json = """
            {
              "generatedAt": "2026-12-02T03:00:00.000Z",
              "tasks": [
                {
                  "id": "0a4f7c2e-7d1b-4f7a-9d2e-4b9a1c3f5e60",
                  "state": "review",
                  "goal": "Ship the onboarding copy",
                  "owner": "specialist:i18n",
                  "lane": "specialist-i18n",
                  "ageSeconds": 1830,
                  "budgetLeftSeconds": 1800,
                  "reportPath": "/tmp/report.md",
                  "ciRunId": "12345678",
                  "ciConclusion": "success",
                  "retryCount": 1,
                  "autoMerge": true,
                  "mergeCommit": "abc1234",
                  "verdict": ""
                }
              ]
            }
        """.trimIndent()
        val board = OrchTaskBoardParser.parse(json)
        assertEquals("2026-12-02T03:00:00.000Z", board.generatedAt)
        assertEquals(1, board.tasks.size)
        val row = board.tasks[0]
        assertEquals("0a4f7c2e-7d1b-4f7a-9d2e-4b9a1c3f5e60", row.id)
        assertEquals("review", row.state)
        assertEquals("specialist-i18n", row.lane)
        assertEquals(1830, row.ageSeconds)
        assertEquals(1800, row.budgetLeftSeconds)
        assertEquals("12345678", row.ciRunId)
        assertEquals("success", row.ciConclusion)
        assertEquals(1, row.retryCount)
        assertEquals(true, row.autoMerge)
        assertEquals("abc1234", row.mergeCommit)
        assertEquals(true, row.canPass)
    }

    @Test
    fun passNeedsASuccessfulConclusionNotJustARunId() {
        val json = """
            {"tasks":[{"id":"abc","state":"review","ciRunId":"12345678","ciConclusion":""}]}
        """.trimIndent()
        val row = OrchTaskBoardParser.parse(json).tasks.single()
        assertEquals(false, row.canPass)
    }
}