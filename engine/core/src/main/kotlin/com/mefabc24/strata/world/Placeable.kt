package com.mefabc24.strata.world

/**
 * An object that can occupy one or more tiles in a world.
 *
 * Implementations are game types and may hold any game state. Use a separate
 * instance for every placed object.
 */
interface Placeable {
    /**
     * Tiles occupied relative to the placement origin.
     *
     * Return the same instance on every access. The footprint must not change
     * while the object is placed. It is independent of the size of the sprite.
     */
    val footprint: Footprint
}