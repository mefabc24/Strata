package com.mefabc24.strata.testing

import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.WorldEntity
import kotlin.random.Random

/** Assigns every object and entity its own random render priority. */
class RandomPriorities(seed: Int) {
    private val random = Random(seed)
    private val priorities = HashMap<Any, Int>()

    fun of(placed: PlacedObject): Int =
        priorities.getOrPut(placed) { random.nextInt(-1, 2) }

    /** Includes one priority that no object has. */
    fun of(entity: WorldEntity): Int =
        priorities.getOrPut(entity) { random.nextInt(-1, 3) }

    fun change(placed: PlacedObject) {
        priorities[placed] = of(placed) + 1
    }
}
