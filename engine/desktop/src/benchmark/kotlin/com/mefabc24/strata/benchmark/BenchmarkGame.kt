package com.mefabc24.strata.benchmark

import com.mefabc24.strata.Strata
import com.mefabc24.strata.StrataGame
import com.mefabc24.strata.camera.ZoomMode
import com.mefabc24.strata.iso.IsoWorldView
import com.mefabc24.strata.world.WorldId

/** Minimal game that displays one [BenchmarkScene] at a time. */
internal class BenchmarkGame : StrataGame() {
    public override val strata = Strata().configure {
        scene(
            terrainDirectory = BenchmarkSprites.DIRECTORY,
            objectDirectory = BenchmarkSprites.DIRECTORY
        ) {
            registrations {
                terrain {
                    register(BenchmarkTerrain.GROUND, "ground.png")
                }
                objects {
                    register<SmallBuilding>("small.png")
                    register<MediumBuilding>("medium.png")
                    register<LargeBuilding>("large.png")
                }
                entities {
                    register<Walker>("walker.png")
                }
            }
            rendering {
                tileGeometry {
                    width = BenchmarkSprites.TILE_WIDTH.toFloat()
                    height = BenchmarkSprites.TILE_HEIGHT.toFloat()
                }
            }
            camera {
                zoomMode = ZoomMode.FIXED
            }
        }
    }

    /** Replaces the displayed world and returns its newly created view. */
    fun show(scene: BenchmarkScene): IsoWorldView {
        strata.worlds.remove(WORLD)
        strata.worlds.register(WORLD, scene.world) { BenchmarkTerrain.GROUND }
        strata.worlds.activate(WORLD)
        return strata.view
    }

    private companion object {
        val WORLD = WorldId("benchmark")
    }
}
