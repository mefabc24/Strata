package com.mefabc24.strata.testing

import com.badlogic.gdx.graphics.OrthographicCamera
import com.mefabc24.strata.iso.IsoProjection
import kotlin.random.Random

/**
 * Returns a camera with any viewport size, position and zoom that is suitable
 * for a [RandomWorld] of default size, including views past its edge.
 */
fun randomCamera(random: Random, projection: IsoProjection): OrthographicCamera {
    val target = projection.tileToWorld(
        x = random.nextFloat() * 18f - 2f,
        y = random.nextFloat() * 18f - 2f
    )
    return OrthographicCamera(
        random.nextInt(20, 600).toFloat(),
        random.nextInt(20, 400).toFloat()
    ).apply {
        position.set(target, 0f)
        zoom = 0.2f + random.nextFloat() * 1.8f
        update()
    }
}
