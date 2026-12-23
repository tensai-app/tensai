package io.github.tensaiapp.runtime

import io.github.tensaiapp.engine.KvCacheType
import io.github.tensaiapp.engine.LoadedModelInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InferenceNotificationTest {

    private val info = LoadedModelInfo(name = "m", nCtxEffective = 4096, backend = "CPU", kvCacheType = KvCacheType.F16, modelId = "m")

    /** A tool or a card between two generations: the queue reads ready, the turn is still in progress. */
    @Test
    fun stopIsOfferedForAsLongAsATurnIsOpen() {
        assertTrue(offersStop(QueueState.ModelReady(info), turnOpen = true))
        assertTrue(offersStop(QueueState.Generating(info), turnOpen = false))
        assertFalse(offersStop(QueueState.ModelReady(info), turnOpen = false))
        assertFalse(offersStop(QueueState.Idle, turnOpen = true))
    }
}
