package com.wealthvault.app.domain.invest

/**
 * Trial Invest tab: a short risk-profile quiz. The mix it shows for each profile is a common
 * textbook split between direct stocks, mutual funds and fixed deposits, given as general
 * information only. It is not investment advice and names no particular stock or fund.
 */
object RiskQuiz {

    data class Option(val text: String, val points: Int)
    data class Question(val text: String, val options: List<Option>)

    val questions: List<Question> = listOf(
        Question(
            "How long until you'd need most of this money?",
            listOf(Option("Within a year", 1), Option("1 to 3 years", 2), Option("3 to 7 years", 3), Option("More than 7 years", 4)),
        ),
        Question(
            "If your investments fell 20% in a month, what would you most likely do?",
            listOf(Option("Sell everything", 1), Option("Sell some", 2), Option("Wait it out", 3), Option("Add more", 4)),
        ),
        Question(
            "How steady is your income?",
            listOf(Option("Irregular", 1), Option("Mostly steady", 2), Option("Steady salary", 3), Option("Steady, with other income too", 4)),
        ),
        Question(
            "How many months of expenses do you have set aside for emergencies?",
            listOf(Option("Less than 1", 1), Option("1 to 3", 2), Option("3 to 6", 3), Option("More than 6", 4)),
        ),
        Question(
            "How much have you invested in shares or equity funds before?",
            listOf(Option("Never", 1), Option("A little", 2), Option("A few years' worth", 3), Option("Many years, through ups and downs", 4)),
        ),
        Question(
            "Which matters more to you?",
            listOf(
                Option("Not losing money", 1), Option("Mostly safety, some growth", 2),
                Option("Mostly growth, some safety", 3), Option("Highest growth, even with big swings", 4),
            ),
        ),
    )

    enum class Profile(val label: String, val stocksPct: Int, val fundsPct: Int, val fdPct: Int, val about: String) {
        CONSERVATIVE("Conservative", 10, 30, 60, "You put keeping your money safe first."),
        MODERATE_CONSERVATIVE("Moderately conservative", 15, 40, 45, "You want mostly safety with a little growth."),
        BALANCED("Balanced", 25, 45, 30, "You're comfortable with some ups and downs for steadier growth."),
        GROWTH("Growth", 35, 50, 15, "You can sit through falls for higher long-term growth."),
        AGGRESSIVE("Aggressive", 45, 45, 10, "You accept big swings for the chance of the highest growth."),
    }

    const val DISCLAIMER = "General information only, not investment advice. Speak to a SEBI-registered adviser before acting on it."

    /** [answers] holds the chosen option index for each question (null = unanswered). */
    fun score(answers: List<Int?>): Int? {
        if (answers.size != questions.size || answers.any { it == null }) return null
        return answers.mapIndexed { i, a -> questions[i].options[a!!].points }.sum()
    }

    fun profile(score: Int): Profile {
        val min = questions.size
        val max = questions.size * 4
        val f = (score - min).toDouble() / (max - min)
        return when {
            f < 0.2 -> Profile.CONSERVATIVE
            f < 0.4 -> Profile.MODERATE_CONSERVATIVE
            f < 0.6 -> Profile.BALANCED
            f < 0.8 -> Profile.GROWTH
            else -> Profile.AGGRESSIVE
        }
    }

    /** How a monthly amount would split by the profile's percentages (stocks, funds, FD). */
    fun split(profile: Profile, monthly: Double): Triple<Double, Double, Double> {
        val m = monthly.coerceAtLeast(0.0)
        return Triple(m * profile.stocksPct / 100, m * profile.fundsPct / 100, m * profile.fdPct / 100)
    }
}
