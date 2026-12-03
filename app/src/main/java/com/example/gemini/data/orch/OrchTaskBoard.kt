package com.example.gemini.data.orch

import org.json.JSONArray
import org.json.JSONObject

/**
 * One row of the orchestrator board, exactly the ten fields `bin/orch-mobile.mjs board` prints.
 *
 * `ageSeconds` and `budgetLeftSeconds` are non-negative integers there, so they never go through a nullable or a
 * string on the way in: a row that cannot be read is skipped by [OrchTaskBoardParser] instead.
 */
data class OrchTaskRow(
    val id: String,
    val state: String,
    val goal: String,
    val owner: String,
    val lane: String,
    val ageSeconds: Long,
    val budgetLeftSeconds: Long,
    val reportPath: String,
    val ciRunId: String,
    val verdict: String,
    val ciConclusion: String = "",
    val retryCount: Int = 0,
    val autoMerge: Boolean = false,
    val mergeCommit: String = ""
) {
    /** The row's short id, the same prefix the board table shows. */
    val shortId: String get() = if (id.length > 8) id.take(8) else id

    /**
     * PASS is only allowed on a `review` row with a recorded CI run that concluded successfully.
     * The CLI refuses `PASS` on a run id alone; enabling the button on a run id alone made the
     * panel offer an action the protocol then rejected (exit 4).
     */
    val canPass: Boolean get() = state == "review" && ciRunId.isNotBlank() && ciConclusion == "success"

    /** FAIL is only legal on a `review` row; `orch verdict` refuses it everywhere else. */
    val canFail: Boolean get() = state == "review"
}

/** The board document: `generatedAt` plus the live rows. */
data class OrchTaskBoard(val generatedAt: String, val tasks: List<OrchTaskRow>)

/** Reads the documented board shape; nothing is inferred and a row missing its id is dropped, not invented. */
object OrchTaskBoardParser {
    fun parse(json: JSONObject): OrchTaskBoard {
        val rows = mutableListOf<OrchTaskRow>()
        val array: JSONArray = json.optJSONArray("tasks") ?: JSONArray()
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            // The id is what every action needs (report, verdict); a row without one would render a card
            // whose buttons can only be refused, so it is dropped here instead of being shown.
            if (row.optString("id").isBlank()) continue
            rows.add(
                OrchTaskRow(
                    id = row.optString("id"),
                    state = row.optString("state"),
                    goal = row.optString("goal"),
                    owner = row.optString("owner"),
                    lane = row.optString("lane"),
                    ageSeconds = row.optLong("ageSeconds", 0L).coerceAtLeast(0L),
                    budgetLeftSeconds = row.optLong("budgetLeftSeconds", 0L).coerceAtLeast(0L),
                    reportPath = row.optString("reportPath"),
                    ciRunId = row.optString("ciRunId"),
                    verdict = row.optString("verdict"),
                    ciConclusion = row.optString("ciConclusion"),
                    retryCount = row.optInt("retryCount", 0),
                    autoMerge = row.optBoolean("autoMerge", false),
                    mergeCommit = row.optString("mergeCommit")
                )
            )
        }
        return OrchTaskBoard(json.optString("generatedAt"), rows)
    }

    /** The same read from a whole document, for a caller that already has clean output. */
    fun parse(document: String): OrchTaskBoard = parse(JSONObject(document))
}
