package com.mefabc24.strata.testing

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.utils.Disposable
import com.mefabc24.strata.render.entity.EntityVisual
import com.mefabc24.strata.render.`object`.ObjectVisual
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.WorldEntity
import kotlin.random.Random

/**
 * Assigns every object and entity its own random sprite size and offset.
 *
 * Sprites range from smaller than their footprint to towers and signs that
 * reach far beyond it.
 */
class RandomVisuals(seed: Int) : Disposable {
    private val random = Random(seed)
    private val texture = Pixmap(8, 12, Pixmap.Format.RGBA8888).let { pixmap ->
        Texture(pixmap).also { pixmap.dispose() }
    }
    private val objects = HashMap<PlacedObject, ObjectVisual>()
    private val entities = HashMap<WorldEntity, EntityVisual>()

    /** Exactly as high as the logical terrain of a 32 x 24 tile. */
    val ground = TextureRegion(texture, 0, 0, 8, 6)

    /** Extends one full tile height above the logical terrain. */
    val tallOverlay = TextureRegion(texture, 0, 0, 8, 12)

    fun of(placed: PlacedObject): ObjectVisual = objects.getOrPut(placed) {
        ObjectVisual(
            texture = tallOverlay,
            offsetX = random.nextInt(-20, 21).toFloat(),
            offsetY = random.nextInt(-20, 21).toFloat(),
            width = 8f + random.nextFloat() * 120f,
            height = 8f + random.nextFloat() * 160f,
            scale = 0.5f + random.nextFloat()
        )
    }

    fun of(entity: WorldEntity): EntityVisual = entities.getOrPut(entity) {
        EntityVisual(
            texture = tallOverlay,
            offsetX = random.nextInt(-10, 11).toFloat(),
            offsetY = random.nextInt(-10, 11).toFloat(),
            width = 4f + random.nextFloat() * 40f,
            height = 8f + random.nextFloat() * 60f
        )
    }

    /** Gives [placed] another sprite, like a changed visual state. */
    fun change(placed: PlacedObject) {
        objects.remove(placed)
    }

    override fun dispose() = texture.dispose()
}
