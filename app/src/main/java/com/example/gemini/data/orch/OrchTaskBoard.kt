package com.example.gemini.data.orch

import org.json.JSONArray
import org.json.JSONObject

data class OrchTaskRow(
    val id: String,
    val state: String,
    val goal: String,
    val owner: String,
    val lane: String,
    val ageSeconds: Int,
    val budgetLeftSeconds: Int,
    val reportPath: String,
    val ciRunId: String,
    val verdict: String
)

data class OrchTaskBoard(
    val generatedAt: String,
    val tasks: List<OrchTaskRow>
)

object OrchTaskBoardParser {
    fun parse(json: String): OrchTaskBoard {
        val obj = JSONObject(json)
        val arr: JSONArray = obj.optJSONArray("tasks") ?: JSONArray()
        val rows = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            OrchTaskRow(
                id = o.optString("id"),
                state = o.optString("state"),
                goal = o.optString("goal"),
                owner = o.optString("owner"),
                lane = o.optString("lane"),
                ageSeconds = o.optInt("ageSeconds"),
                budgetLeftSeconds = o.optInt("budgetLeftSeconds"),
                reportPath = o.optString("reportPath"),
                ciRunId = o.optString("ciRunId"),
                verdict = o.optString("verdict")
            )
        }
        return OrchTaskBoard(obj.optString("generatedAt"), rows)
    }
}