package com.example.dopasense.ml

object ScoringEngine {

    fun calculateDopamineScore(durationMinutes: Long, notifications: Int, category: String): Int {
        val categoryWeight = when (category) {
            "Social", "Gaming" -> 1.5
            "Entertainment" -> 1.2
            else -> 0.8
        }

        // Formula: (Duration * 0.5) + (Notifs * 0.2) * Weight

        val rawScore = ((durationMinutes * 0.5) + (notifications * 0.2)) * categoryWeight
        return rawScore.toInt()
    }

    fun calculateAddictionRisk(currentDuration: Long, historicalAverage: Long): Int {
        if (historicalAverage == 0L) return 50 // Default neutral risk

        val ratio = currentDuration.toDouble() / historicalAverage.toDouble()
        return when {
            ratio > 1.5 -> 85 // High risk (50% more than usual)
            ratio > 1.2 -> 70
            ratio < 0.8 -> 30 // Low risk
            else -> 50
        }
    }
}