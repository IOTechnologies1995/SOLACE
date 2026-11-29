package com.example

import com.example.speech.SolaceSpeechEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun solaceNameIsPhoneticizedAsSoleLiss() {
        assertEquals(
            "Hi, I am Sole liss and Sole liss's voice is ready.",
            SolaceSpeechEngine.sanitizeForSpeech("Hi, I am **Solace** and SOLACE's voice is ready.")
        )
    }

    @Test
    fun markdownIsStrippedCleanlyForSpeech() {
        assertEquals(
            "Hello there, welcome to Sole liss.",
            SolaceSpeechEngine.sanitizeForSpeech("### Hello *there*, welcome to [Solace](https://example.com).")
        )
    }
}
