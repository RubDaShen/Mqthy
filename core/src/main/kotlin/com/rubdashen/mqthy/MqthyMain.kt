package com.rubdashen.mqthy

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx

/** [com.badlogic.gdx.ApplicationListener] implementation shared by all platforms.  */
class MqthyMain : Game() {
    override fun create() {
        setScreen(MqthyScreen(Gdx.files.internal(PROGRAM), Script.requested()))
    }

    override fun dispose() {
        // Game only hides its screen on the way out; what the screen holds is ours to free.
        val screen = screen
        super.dispose()
        screen?.dispose()
    }

    private companion object {
        /** README §12 — the acceptance program: the four lines v0.1 exists to play, and what the editor opens with. */
        const val PROGRAM = "acceptance.mqthy"
    }
}
