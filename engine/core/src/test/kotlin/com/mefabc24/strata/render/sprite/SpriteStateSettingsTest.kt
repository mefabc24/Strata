package com.mefabc24.strata.render.sprite

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.mefabc24.strata.render.entity.EntityRegistry
import com.mefabc24.strata.render.entity.EntityVisual
import com.mefabc24.strata.render.`object`.ObjectRegistry
import com.mefabc24.strata.render.`object`.ObjectVisual
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityDirection
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.WorldEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

class SpriteStateSettingsTest {
    private enum class Stage : VisualStateId { PLAIN, TOWER, ANNEX }

    private class Building(var stage: Stage) : Placeable {
        override val footprint = Footprint.square(2)
    }

    private class Walker(var stage: Stage) : Entity

    @Test
    fun `unset properties inherit the object settings`() {
        val registry = objects()
        registry.registerStateful<Building>(
            stateFor = { _, building -> building.stage },
            configure = {
                offsetX = 1f
                offsetY = 2f
                width = 40f
                height = 60f
                scale = 1.5f
            }
        ) {
            state(Stage.PLAIN) { sprite("plain.png") }
            state(Stage.TOWER, settings = { offsetY = -8f; width = 90f }) {
                sprite("tower.png")
            }
            state(Stage.ANNEX, settings = { offsetX += 10f; scale *= 2f }) {
                sprite("annex.png")
            }
        }
        registry.prepare()

        registry.visual(Stage.PLAIN).assertLayout(1f, 2f, 40f, 60f, 1.5f)
        registry.visual(Stage.TOWER).assertLayout(1f, -8f, 90f, 60f, 1.5f)
        registry.visual(Stage.ANNEX).assertLayout(11f, 2f, 40f, 60f, 3f)
    }

    @Test
    fun `a state can return to automatic sizing`() {
        val registry = objects()
        registry.registerStateful<Building>(
            stateFor = { _, building -> building.stage },
            configure = { width = 40f; height = 60f }
        ) {
            state(Stage.PLAIN) { sprite("plain.png") }
            state(Stage.TOWER, settings = { width = null; height = null }) {
                sprite("tower.png")
            }
        }
        registry.prepare()

        assertNull(registry.visual(Stage.TOWER).width)
        assertNull(registry.visual(Stage.TOWER).height)
        assertEquals(40f, registry.visual(Stage.PLAIN).width)
    }

    @Test
    fun `states sharing one sprite keep separate settings but one texture`() {
        val registry = objects()
        registry.registerStateful<Building>(
            stateFor = { _, building -> building.stage },
            factory = { Building(Stage.PLAIN) },
            selection = { sprite("building.png") }
        ) {
            state(Stage.PLAIN) { sprite("building.png") }
            state(Stage.TOWER, settings = { scale = 2f }) { sprite("building.png") }
        }
        registry.prepare()

        val plain = registry.visual(Stage.PLAIN)
        val tower = registry.visual(Stage.TOWER)
        assertNotSame(plain, tower)
        assertEquals(1f, plain.scale)
        assertEquals(2f, tower.scale)
        assertSame(plain.sprite, tower.sprite)
        assertEquals(1f, registry.entries.single().selectionVisual.scale)
    }

    @Test
    fun `builder functions for the shared state builder remain usable`() {
        val shared: StatefulSpriteBuilder.() -> Unit = {
            state(Stage.PLAIN) { sprite("plain.png") }
        }
        val registry = objects()

        registry.registerStateful<Building>(
            stateFor = { _, building -> building.stage },
            states = shared
        )
        registry.prepare()

        registry.visual(Stage.PLAIN).assertLayout(0f, 0f, null, null, 1f)
    }

    @Test
    fun `invalid state settings are rejected during registration`() {
        val invalid = listOf<SpriteStateSettings.() -> Unit>(
            { offsetX = Float.NaN },
            { offsetY = Float.POSITIVE_INFINITY },
            { width = 0f },
            { height = -1f },
            { scale = 0f }
        )
        for (settings in invalid) {
            val registry = objects()
            val failure = assertFailsWith<IllegalArgumentException> {
                registry.registerStateful<Building>(
                    stateFor = { _, building -> building.stage }
                ) {
                    state(Stage.TOWER, settings = settings) { sprite("tower.png") }
                }
            }
            assertEquals(true, failure.message?.contains("TOWER"))
            assertEquals(emptyList(), registry.entries)
        }
    }

    @Test
    fun `entity states override settings for all of their directions`() {
        val registry = EntityRegistry("", {}, { TextureRegion() }, { null })
        registry.registerStateful<Walker>(
            stateFor = { _, walker -> walker.stage },
            configure = { offsetY = -4f; width = 16f }
        ) {
            state(Stage.PLAIN) { sprite("plain.png") }
            state(Stage.TOWER, settings = { width = 32f }) {
                direction(EntityDirection.NORTH_EAST) { sprite("ne.png") }
                direction(EntityDirection.SOUTH_EAST) { sprite("se.png") }
                direction(EntityDirection.SOUTH_WEST) { sprite("sw.png") }
                direction(EntityDirection.NORTH_WEST) { sprite("nw.png") }
            }
            representativeState(Stage.TOWER)
        }
        registry.prepare()

        fun visual(stage: Stage, direction: EntityDirection): EntityVisual {
            val entity = WorldEntity(Walker(stage), EntityPosition(0f, 0f), direction)
            return registry.resolve(entity, 0f)!!.visual
        }

        assertEquals(16f, visual(Stage.PLAIN, EntityDirection.NORTH).width)
        for (direction in EntityDirection.entries) {
            assertEquals(32f, visual(Stage.TOWER, direction).width)
            assertEquals(-4f, visual(Stage.TOWER, direction).offsetY)
        }
        assertEquals(32f, registry.entries.single().selectionVisual.width)
    }

    private fun objects() = ObjectRegistry(
        directory = "",
        queueTexture = {},
        regionFor = { TextureRegion() },
        loadAlphaMask = { null }
    )

    private fun ObjectRegistry.visual(stage: Stage): ObjectVisual =
        resolve(PlacedObject(Building(stage), 0, 0), 0f)!!.visual

    private fun ObjectVisual.assertLayout(
        offsetX: Float,
        offsetY: Float,
        width: Float?,
        height: Float?,
        scale: Float
    ) = assertEquals(
        listOf(offsetX, offsetY, width, height, scale),
        listOf(this.offsetX, this.offsetY, this.width, this.height, this.scale)
    )
}
