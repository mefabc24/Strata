package com.mefabc24.strata.benchmark

import com.mefabc24.strata.terrain.TerrainId
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldEntity
import kotlin.random.Random

internal enum class BenchmarkTerrain : TerrainId { GROUND }

internal object GroundTile : Tile

internal class SmallBuilding : Placeable {
    override val footprint = FOOTPRINT

    private companion object {
        val FOOTPRINT = Footprint.square(1)
    }
}

internal class MediumBuilding : Placeable {
    override val footprint = FOOTPRINT

    private companion object {
        val FOOTPRINT = Footprint.square(2)
    }
}

internal class LargeBuilding : Placeable {
    override val footprint = FOOTPRINT

    private companion object {
        val FOOTPRINT = Footprint.square(3)
    }
}

internal class Walker(val speed: Float) : Entity

/** Reproducible contents of one benchmark world. */
internal data class SceneSpec(
    val mapSize: Int,
    val objects: Int,
    val entities: Int,
    val seed: Int = 1
)

/**
 * A seeded world with randomly placed buildings and walkers that never stop.
 *
 * Every random decision comes from [SceneSpec.seed], so the same spec always
 * replays the same placements and routes for the same sequence of calls.
 */
internal class BenchmarkScene(val spec: SceneSpec) {
    private val random = Random(spec.seed)

    val world = World(spec.mapSize, spec.mapSize) { _, _ -> GroundTile }
    val center = TilePosition(spec.mapSize / 2, spec.mapSize / 2)

    init {
        repeat(spec.objects) {
            place(center, radius = spec.mapSize / 2)
        }
        repeat(spec.entities) {
            world.addEntity(
                entity = Walker(speed = 1f + random.nextFloat() * 2f),
                position = EntityPosition.centerOf(randomFreeTile())
            )
        }
        keepWalkersMoving()
    }

    /** Places a random building on a free site at most [radius] tiles away. */
    fun place(around: TilePosition, radius: Int): PlacedObject {
        val building = when (random.nextInt(10)) {
            in 0..3 -> SmallBuilding()
            in 4..8 -> MediumBuilding()
            else -> LargeBuilding()
        }
        return world.place(building, freeSite(building, around, radius))
            ?: error("A validated site must accept the building.")
    }

    /** Finds another valid site for an existing building. */
    fun relocate(placed: PlacedObject, around: TilePosition, radius: Int) {
        check(world.relocate(placed, freeSite(placed.placeable, around, radius)))
    }

    /** Assigns a new route to every walker that reached its destination. */
    fun keepWalkersMoving() {
        for (entity in world.getEntities()) {
            if (!entity.isMoving) {
                entity.followPath(
                    path = randomRoute(entity),
                    speed = (entity.entity as Walker).speed
                )
            }
        }
    }

    private fun freeSite(
        building: Placeable,
        around: TilePosition,
        radius: Int
    ): TilePosition {
        repeat(MAX_PLACEMENT_ATTEMPTS) {
            val site = TilePosition(
                around.x + random.nextInt(-radius, radius),
                around.y + random.nextInt(-radius, radius)
            )
            if (world.canPlace(building, site)) return site
        }
        error("No free building site found around $around.")
    }

    private fun randomFreeTile(): TilePosition {
        while (true) {
            val tile = TilePosition(
                random.nextInt(spec.mapSize),
                random.nextInt(spec.mapSize)
            )
            if (freeNeighbors(tile).isNotEmpty() && isFree(tile)) return tile
        }
    }

    /** A four-connected random walk that prefers to continue straight ahead. */
    private fun randomRoute(entity: WorldEntity): List<TilePosition> {
        val route = ArrayList<TilePosition>(ROUTE_LENGTH)
        var tile = entity.currentTile
        var stepX = 0
        var stepY = 0

        while (route.size < ROUTE_LENGTH) {
            val ahead = TilePosition(tile.x + stepX, tile.y + stepY)
            val next = if (ahead != tile && isFree(ahead) && random.nextInt(8) != 0) {
                ahead
            } else {
                freeNeighbors(tile).randomOrNull(random) ?: tile
            }
            stepX = next.x - tile.x
            stepY = next.y - tile.y
            tile = next
            route += tile
        }
        return route
    }

    private fun freeNeighbors(tile: TilePosition): List<TilePosition> = listOf(
        TilePosition(tile.x + 1, tile.y),
        TilePosition(tile.x - 1, tile.y),
        TilePosition(tile.x, tile.y + 1),
        TilePosition(tile.x, tile.y - 1)
    ).filter(::isFree)

    private fun isFree(tile: TilePosition): Boolean =
        world.getTile(tile) != null && world.getObjectAt(tile) == null

    private companion object {
        const val MAX_PLACEMENT_ATTEMPTS = 100_000
        const val ROUTE_LENGTH = 64
    }
}
