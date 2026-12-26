package com.mefabc24.strata.testing

import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TileOffset
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldEntity
import kotlin.random.Random

/**
 * Reproducible world contents for ordering, culling and picking tests.
 *
 * The same [seed] and sequence of calls always produce the same world.
 */
class RandomWorld(
    seed: Int,
    width: Int = 14,
    height: Int = 14,
    private val footprints: List<Footprint> = RECTANGLES
) {
    val random = Random(seed)
    val world = World(width, height) { _, _ -> Ground }

    data object Ground : Tile
    data object Walker : Entity
    class Building(override val footprint: Footprint) : Placeable

    /** Places up to [count] buildings; crowded worlds may accept fewer. */
    fun placeBuildings(count: Int): List<PlacedObject> =
        (0 until count).mapNotNull { placeBuilding() }

    fun placeBuilding(): PlacedObject? =
        world.place(Building(footprints.random(random)), randomTile())

    fun addWalkers(count: Int): List<WorldEntity> =
        (0 until count).map { world.addEntity(Walker, randomPosition()) }

    fun randomTile() = TilePosition(
        random.nextInt(world.width),
        random.nextInt(world.height)
    )

    /**
     * Positions fall on tile borders, tile centers and arbitrary fractions, so
     * equal depths and shared positions occur regularly.
     */
    fun randomPosition(): EntityPosition {
        val steps = listOf(1, 2, 4, 1_000).random(random)
        return EntityPosition(
            random.nextInt(world.width * steps) / steps.toFloat(),
            random.nextInt(world.height * steps) / steps.toFloat()
        )
    }

    companion object {
        /** Everything from single tiles to long walls and large halls. */
        val RECTANGLES: List<Footprint> = listOf(
            Footprint.square(1),
            Footprint.square(1),
            Footprint.square(1),
            Footprint.square(2),
            Footprint.square(3),
            Footprint.square(5),
            Footprint.rectangle(1, 4),
            Footprint.rectangle(4, 1),
            Footprint.rectangle(2, 3),
            Footprint.rectangle(6, 2)
        )

        /** Shapes whose bounding boxes may overlap other objects. */
        val IRREGULAR: List<Footprint> = listOf(
            Footprint.square(1),
            Footprint.square(2),
            // L-shapes with a notch at each corner of the bounding box.
            shape("##", "#."),
            shape("##", ".#"),
            shape("#.", "##"),
            shape("###", "#..", "#.."),
            shape("..#", "..#", "###"),
            // A courtyard that is open towards the viewer.
            shape("###", "#.#", "#.#"),
            // Separate parts belonging to one object.
            shape("#..", "...", "..#")
        )

        /** Rows of `#` run along x, consecutive rows along y. */
        private fun shape(vararg rows: String): Footprint {
            val offsets = rows.flatMapIndexed { y, row ->
                row.indices.filter { row[it] == '#' }.map { x -> TileOffset(x, y) }
            }
            return Footprint.custom(
                offsets = offsets.toTypedArray(),
                origin = offsets.first()
            )
        }
    }
}
