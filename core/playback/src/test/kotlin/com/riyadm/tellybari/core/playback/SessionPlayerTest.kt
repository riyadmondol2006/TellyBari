package com.riyadm.tellybari.core.playback

import androidx.media3.common.Player
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class SessionPlayerTest {
    /**
     * The command-augmenting listener must forward every Player.Listener callback explicitly (Kotlin delegation
     * does not forward Java default methods). Fails if a Media3 upgrade adds a callback we do not forward.
     */
    @Test
    fun `listener wrapper overrides every Player Listener method`() {
        val wrapper = Class.forName("com.riyadm.tellybari.core.playback.SessionPlayer\$CommandAugmentingListener")
        val missing = Player.Listener::class.java.methods
            .filter { !Modifier.isStatic(it.modifiers) }
            .filter { method ->
                runCatching { wrapper.getDeclaredMethod(method.name, *method.parameterTypes) }.isFailure
            }
            .map { "${it.name}(${it.parameterTypes.joinToString { p -> p.simpleName }})" }
        assertTrue("not forwarded: $missing", missing.isEmpty())
    }
}
