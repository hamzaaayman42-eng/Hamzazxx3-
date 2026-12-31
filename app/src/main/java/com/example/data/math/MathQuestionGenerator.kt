package com.example.data.math

import kotlin.random.Random

enum class MathOp(val symbol: String) {
    ADD("+"),
    SUBTRACT("-"),
}

data class MathQuestion(
    val left: Int,
    val right: Int,
    val op: MathOp,
    val correctAnswer: Int,
    val options: List<Int>,
) {
    val expressionText: String get() = "$left ${op.symbol} $right = ?"
}

/**
 * Generates strictly addition (+) and subtraction (-) math questions one at a time.
 * Multiplication and division are strictly prohibited.
 */
object MathQuestionGenerator {
    fun generateNext(
        streak: Int = 0,
        random: Random = Random.Default,
    ): MathQuestion {
        val maxVal = when {
            streak < 3 -> 25
            streak < 7 -> 60
            else -> 120
        }
        val op = if (random.nextBoolean()) MathOp.ADD else MathOp.SUBTRACT
        val a = random.nextInt(2, maxVal)
        val b = random.nextInt(1, maxVal)
        val (left, right, answer) = when (op) {
            MathOp.ADD -> Triple(a, b, a + b)
            MathOp.SUBTRACT -> {
                val hi = maxOf(a, b)
                val lo = minOf(a, b)
                Triple(hi, lo, hi - lo)
            }
        }
        val distractors = mutableSetOf<Int>()
        while (distractors.size < 3) {
            val delta = random.nextInt(1, 10) * if (random.nextBoolean()) 1 else -1
            val candidate = answer + delta
            if (candidate >= 0 && candidate != answer) {
                distractors.add(candidate)
            }
        }
        val options = (distractors + answer).shuffled(random)
        return MathQuestion(
            left = left,
            right = right,
            op = op,
            correctAnswer = answer,
            options = options,
        )
    }
}
