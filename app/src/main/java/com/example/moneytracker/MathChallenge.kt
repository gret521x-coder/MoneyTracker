// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker

import kotlin.random.Random

data class MathProblem(val text: String, val answer: Int)

/**
 * Easy 6th-grade MDAS alarm challenge: 2 operations, whole positive
 * answers only, division always exact. Solvable half-asleep, but not
 * button-mashable.
 */
fun generateEasyProblem(rng: Random = Random): MathProblem = when (rng.nextInt(4)) {
    // a + b × c
    0 -> {
        val a = rng.nextInt(2, 21)
        val b = rng.nextInt(2, 10)
        val c = rng.nextInt(2, 10)
        MathProblem("$a + $b × $c", a + b * c)
    }
    // a × b − c (kept positive)
    1 -> {
        val a = rng.nextInt(2, 10)
        val b = rng.nextInt(2, 10)
        val c = rng.nextInt(1, a * b)
        MathProblem("$a × $b − $c", a * b - c)
    }
    // a − b ÷ c (exact division, kept positive)
    2 -> {
        val c = rng.nextInt(2, 10)
        val q = rng.nextInt(2, 10)
        val b = c * q
        val a = rng.nextInt(b + 1, b + 31)
        MathProblem("$a − $b ÷ $c", a - q)
    }
    // b ÷ c + a (exact division)
    else -> {
        val c = rng.nextInt(2, 10)
        val q = rng.nextInt(2, 13)
        val b = c * q
        val a = rng.nextInt(1, 21)
        MathProblem("$b ÷ $c + $a", q + a)
    }
}

/**
 * Medium prank-round MDAS: parentheses or 3 operations, still 6th grade.
 * Whole positive answers only, division always exact.
 */
fun generateMediumProblem(rng: Random = Random): MathProblem = when (rng.nextInt(4)) {
    // (a + b) × c
    0 -> {
        val a = rng.nextInt(2, 13)
        val b = rng.nextInt(2, 13)
        val c = rng.nextInt(2, 10)
        MathProblem("($a + $b) × $c", (a + b) * c)
    }
    // a × (b − c)
    1 -> {
        val b = rng.nextInt(5, 16)
        val c = rng.nextInt(2, b)
        val a = rng.nextInt(2, 10)
        MathProblem("$a × ($b − $c)", a * (b - c))
    }
    // (a + b) ÷ c (exact division)
    2 -> {
        val c = rng.nextInt(2, 10)
        val q = rng.nextInt(2, 13)
        val s = c * q
        val a = rng.nextInt(1, s)
        MathProblem("($a + ${s - a}) ÷ $c", q)
    }
    // a + b × c − d (kept positive)
    else -> {
        val b = rng.nextInt(2, 10)
        val c = rng.nextInt(2, 10)
        val a = rng.nextInt(2, 21)
        val d = rng.nextInt(1, a + b * c)
        MathProblem("$a + $b × $c − $d", a + b * c - d)
    }
}
