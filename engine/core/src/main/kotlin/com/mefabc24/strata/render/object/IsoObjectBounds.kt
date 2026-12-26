package com.mefabc24.strata.render.`object`

import com.badlogic.gdx.math.Rectangle
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.world.PlacedObject

/**
 * Calculates the world-space rectangle used to draw an object.
 */
object IsoObjectBounds {

    fun calculate(
        projection: IsoProjection,
        placed: PlacedObject,
        visual: ObjectVisual,
        result: Rectangle,
        objectSettings: ObjectRenderingSettings = ObjectRenderingSettings()
    ): Rectangle {
        return calculate(
            projection,
            placed,
            visual,
            visual.texture,
            result,
            objectSettings
        )
    }

    fun calculate(
        projection: IsoProjection,
        placed: PlacedObject,
        visual: ResolvedObjectVisual,
        result: Rectangle,
        objectSettings: ObjectRenderingSettings = ObjectRenderingSettings()
    ): Rectangle {
        return calculate(
            projection,
            placed,
            visual.visual,
            visual.frame.texture,
            result,
            objectSettings
        )
    }

    private fun calculate(
        projection: IsoProjection,
        placed: PlacedObject,
        visual: ObjectVisual,
        texture: com.badlogic.gdx.graphics.g2d.TextureRegion,
        result: Rectangle,
        objectSettings: ObjectRenderingSettings
    ): Rectangle {
        val footprint = placed.placeable.footprint

        val minX = placed.x + footprint.minX
        val maxX = placed.x + footprint.maxX
        val minY = placed.y + footprint.minY
        val maxY = placed.y + footprint.maxY

        val widthInTiles = maxX - minX + 1
        val heightInTiles = maxY - minY + 1

        val footprintWidth =
            (widthInTiles + heightInTiles) * projection.tileWidth / 2f

        val baseWidth = visual.width ?: footprintWidth

        val baseHeight = visual.height
            ?: (baseWidth * texture.regionHeight / texture.regionWidth)

        val spriteWidth = baseWidth * visual.scale
        val spriteHeight = baseHeight * visual.scale

        val left = projection.tileToWorld(minX, maxY).x -
                projection.tileWidth / 2f

        val surfaceAnchor = projection.surfaceAnchor(maxX, maxY)

        return result.set(
            left + (footprintWidth - spriteWidth) / 2f +
                    objectSettings.offsetX + visual.offsetX,
            surfaceAnchor.y + objectSettings.offsetY + visual.offsetY,
            spriteWidth,
            spriteHeight
        )
    }
}
