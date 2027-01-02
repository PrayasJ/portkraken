package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.wand.TrainerStep
import kotlin.test.Test
import kotlin.test.assertEquals

class TrainerStepTest {
    @Test
    fun followsTheHelpersLogs() {
        assertEquals(TrainerStep.STARTING, TrainerStep.of("", ""))
        assertEquals(TrainerStep.NO_GAME, TrainerStep.of("game started\n", ""))
        assertEquals(TrainerStep.ENTERED, TrainerStep.of("game started\nentered\n", ""))
        assertEquals(TrainerStep.NOT_ENTERED, TrainerStep.of("game started\ngame not opened 5\n", ""))
        assertEquals(TrainerStep.NOT_ENTERED, TrainerStep.of("game started\nlink not loaded\n", ""))
        assertEquals(TrainerStep.NO_ANSWER, TrainerStep.of("game started\nentered\n", "service started\n"))
        assertEquals(TrainerStep.NO_SERVICE, TrainerStep.of("entered\n", "service not loaded 126\n"))
        assertEquals(TrainerStep.NO_SERVICE, TrainerStep.of("entered\n", "service started\nservice refused 3\n"))
    }
}
