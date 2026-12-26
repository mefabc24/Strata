package com.mefabc24.strata.world

/**
 * Game-owned data of one ground or overlay tile.
 *
 * Strata reads only the terrain type that the game derives from it when a world
 * is registered. All other properties belong to the game.
 */
interface Tile