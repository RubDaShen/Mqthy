package com.rubdashen.mqthy.lwjgl3

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.rubdashen.mqthy.MqthyMain

/** Launches the desktop (LWJGL3) application.  */
object Lwjgl3Launcher {
    @JvmStatic
    fun main(args: Array<String>) {
        if (StartupHelper.startNewJvmIfRequired()) return  // This handles macOS support and helps on Windows.

        createApplication()
    }

    private fun createApplication(): Lwjgl3Application {
        return Lwjgl3Application(MqthyMain(), defaultConfiguration)
    }

    private val defaultConfiguration: Lwjgl3ApplicationConfiguration
        get() {
            val configuration = Lwjgl3ApplicationConfiguration()
            configuration.setTitle("mqthy")
            //// Vsync limits the frames per second to what your hardware can display, and helps eliminate
            //// screen tearing. This setting doesn't always work on Linux, so the line after is a safeguard.
            configuration.useVsync(true)
            //// Limits FPS to the refresh rate of the currently active monitor, plus 1 to try to match fractional
            //// refresh rates. The Vsync setting above should limit the actual FPS to match the monitor.
            configuration.setForegroundFPS(Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate + 1)

            //// If you remove the above line and set Vsync to false, you can get unlimited FPS, which can be
            //// useful for testing performance, but can also be very stressful to some hardware.
            //// You may also need to configure GPU drivers to fully disable Vsync; this can cause screen tearing.
            configuration.setWindowedMode(1280, 720)
            //// Any smaller than this and the world's half of the window has no room left for its stage.
            configuration.setWindowSizeLimits(720, 600, -1, -1)
            //// Four samples a pixel: a figure tips as it hops, and the rings and streaks a beat leaves are
            //// slanted lines. Without it the edges of all of them are steps.
            configuration.setBackBufferConfig(8, 8, 8, 8, 16, 0, 4)
            //// A script that is only after pictures (see Script in core) has no need of a window anyone can
            //// see, and one that comes up takes the keyboard from whoever is working: -Dmqthy.hidden keeps it away.
            if (System.getProperty("mqthy.hidden") != null) configuration.setInitialVisible(false)
            //// You can change these files; they are in lwjgl3/src/main/resources/ .
            //// They can also be loaded from the root of assets/ .
            configuration.setWindowIcon("libgdx128.png", "libgdx64.png", "libgdx32.png", "libgdx16.png")

            //// This could improve compatibility with Windows machines with buggy OpenGL drivers, Macs
            //// with Apple Silicon that have to emulate compatibility with OpenGL anyway, and more.
            //// This uses the dependency `com.badlogicgames.gdx:gdx-lwjgl3-angle` to function.
            //// You would need to add this line to lwjgl3/build.gradle , below the dependency on `gdx-backend-lwjgl3`:
            ////     implementation "com.badlogicgames.gdx:gdx-lwjgl3-angle:$gdxVersion"
            //// You can choose to add the following line and the mentioned dependency if you want; they
            //// are not intended for games that use GL30 (which is compatibility with OpenGL ES 3.0).
            //// Know that it might not work well in some cases.
//        configuration.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.ANGLE_GLES20, 0, 0);
            return configuration
        }
}
