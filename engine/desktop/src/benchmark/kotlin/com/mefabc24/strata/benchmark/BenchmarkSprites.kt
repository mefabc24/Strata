package com.mefabc24.strata.benchmark

import com.badlogic.gdx.Files
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.LifecycleListener
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO

/**
 * Draws the benchmark sprites on startup, so no image assets are required.
 *
 * Strata loads sprites and their alpha masks through the classpath lookup of
 * [Gdx.files]. The installed wrapper answers those lookups from a temporary
 * directory and forwards everything else to the backend.
 */
internal object BenchmarkSprites {
    const val DIRECTORY = "strata-benchmark"
    const val TILE_WIDTH = 128
    const val TILE_HEIGHT = 64

    fun install() {
        val directory = FileHandle.tempDirectory(DIRECTORY)
        Gdx.app.addLifecycleListener(object : LifecycleListener {
            override fun pause() = Unit
            override fun resume() = Unit
            override fun dispose() {
                directory.deleteDirectory()
            }
        })

        write(directory, "ground.png", building(size = 1, wall = 0, Color.OLIVE))
        write(directory, "small.png", building(size = 1, wall = 56, Color.SALMON))
        write(directory, "medium.png", building(size = 2, wall = 104, Color.SKY))
        write(directory, "large.png", building(size = 3, wall = 152, Color.GOLD))
        write(directory, "walker.png", walker())

        Gdx.files = GeneratedFiles(Gdx.files, directory)
    }

    private fun write(directory: FileHandle, name: String, pixmap: Pixmap) {
        try {
            PixmapIO.writePNG(directory.child(name), pixmap)
        } finally {
            pixmap.dispose()
        }
    }

    /** An isometric box over a square footprint; a flat box is a ground tile. */
    private fun building(size: Int, wall: Int, color: Color): Pixmap {
        val width = TILE_WIDTH * size
        val roof = TILE_HEIGHT * size
        val pixmap = transparentPixmap(width, roof + wall)
        val right = width - 1
        val middle = width / 2

        pixmap.setColor(color.cpy().mul(0.55f, 0.55f, 0.55f, 1f))
        pixmap.fillTriangle(0, roof / 2, middle, roof, 0, roof / 2 + wall)
        pixmap.fillTriangle(middle, roof, 0, roof / 2 + wall, middle, roof + wall)
        pixmap.setColor(color.cpy().mul(0.75f, 0.75f, 0.75f, 1f))
        pixmap.fillTriangle(right, roof / 2, middle, roof, right, roof / 2 + wall)
        pixmap.fillTriangle(middle, roof, right, roof / 2 + wall, middle, roof + wall)
        pixmap.setColor(color)
        pixmap.fillTriangle(0, roof / 2, middle, 0, right, roof / 2)
        pixmap.fillTriangle(0, roof / 2, middle, roof, right, roof / 2)

        pixmap.setColor(Color.DARK_GRAY)
        pixmap.drawLine(0, roof / 2, middle, 0)
        pixmap.drawLine(middle, 0, right, roof / 2)
        pixmap.drawLine(0, roof / 2, middle, roof - 1)
        pixmap.drawLine(middle, roof - 1, right, roof / 2)
        return pixmap
    }

    private fun walker(): Pixmap {
        val pixmap = transparentPixmap(24, 48)
        pixmap.setColor(Color.FIREBRICK)
        pixmap.fillRectangle(4, 16, 16, 32)
        pixmap.setColor(Color.TAN)
        pixmap.fillCircle(12, 9, 8)
        return pixmap
    }

    private fun transparentPixmap(width: Int, height: Int) =
        Pixmap(width, height, Pixmap.Format.RGBA8888).apply {
            blending = Pixmap.Blending.None
            setColor(Color.CLEAR)
            fill()
        }

    private class GeneratedFiles(
        private val backend: Files,
        private val directory: FileHandle
    ) : Files by backend {
        override fun classpath(path: String): FileHandle {
            if (!path.startsWith("$DIRECTORY/")) return backend.classpath(path)
            return directory.child(path.substringAfter('/'))
        }
    }
}
