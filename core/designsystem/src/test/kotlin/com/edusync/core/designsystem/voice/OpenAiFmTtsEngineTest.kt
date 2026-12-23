package com.edusync.core.designsystem.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OpenAiFmTtsEngineTest {

    @Test
    fun sanitizeForSpeech_stripsMarkdownUrlsBulletsAndCollapsesSpaces() {
        val raw = """
            ## Heading **Bold** *Italic* `code`
            - Bullet one https://example.com/docs
            * Bullet two www.openai.fm
              •   Bullet   three
        """.trimIndent()

        val cleaned = OpenAiFmTtsEngine.sanitizeForSpeech(raw)
        assertFalse(cleaned.contains("https://"))
        assertFalse(cleaned.contains("www."))
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("*"))
        assertFalse(cleaned.contains("`"))
        assertFalse(cleaned.contains("#"))
        assertFalse(cleaned.contains("  "))
        assertEquals("Heading Bold Italic code Bullet one Bullet two Bullet three", cleaned)
    }

    @Test
    fun sanitizeForSpeech_truncatesToMax950Chars() {
        val longText = "a".repeat(1200)
        val cleaned = OpenAiFmTtsEngine.sanitizeForSpeech(longText)
        assertEquals(OpenAiFmTtsEngine.MAX_SPEECH_CHARS, cleaned.length)
    }

    @Test
    fun resolveVoice_supportsAll13VoicesAndFallbacksToMarin() {
        assertEquals(13, OpenAiFmTtsEngine.SUPPORTED_VOICES.size)
        for (voice in OpenAiFmTtsEngine.SUPPORTED_VOICES) {
            assertEquals(voice, OpenAiFmTtsEngine.resolveVoice(voice))
            assertEquals(voice, OpenAiFmTtsEngine.resolveVoice("  ${voice.uppercase()}  "))
        }
        assertEquals("marin", OpenAiFmTtsEngine.resolveVoice(null))
        assertEquals("marin", OpenAiFmTtsEngine.resolveVoice(""))
        assertEquals("marin", OpenAiFmTtsEngine.resolveVoice("unknown-voice"))
    }

    @Test
    fun buildFormParams_containsRequiredKeysAndEmptyVibe() {
        val params = OpenAiFmTtsEngine.buildFormParams(
            input = "Hello student",
            prompt = "Warm assistant",
            voice = "INVALID",
            generation = "gen-123"
        )
        assertEquals(setOf("input", "prompt", "voice", "vibe", "generation"), params.keys)
        assertEquals("Hello student", params["input"])
        assertEquals("Warm assistant", params["prompt"])
        assertEquals("marin", params["voice"])
        assertEquals("", params["vibe"])
        assertEquals("gen-123", params["generation"])
    }

    @Test
    fun buildVoicePrompt_detectsTamilUnicodeAndTaInLocale() {
        val tamilPrompt = OpenAiFmTtsEngine.buildVoicePrompt("வணக்கம் நண்பா", "en-US")
        assertTrue(tamilPrompt.contains("Tamil", ignoreCase = true))
        assertTrue(tamilPrompt.contains("Tanglish", ignoreCase = true))

        val localePrompt = OpenAiFmTtsEngine.buildVoicePrompt("Hello bro", "ta-IN")
        assertTrue(localePrompt.contains("Tamil", ignoreCase = true))

        val englishPrompt = OpenAiFmTtsEngine.buildVoicePrompt("Hello student", "en-US")
        assertTrue(englishPrompt.contains("conversational", ignoreCase = true))
        assertFalse(englishPrompt.contains("Tanglish", ignoreCase = true))
    }

    @Test
    fun isValidWav_validatesRiffWaveAndMinLength() {
        assertFalse(OpenAiFmTtsEngine.isValidWav(ByteArray(10)))
        assertFalse(OpenAiFmTtsEngine.isValidWav("NOT_A_WAV_FILE_AT_ALL_123456789012345678901234".toByteArray()))
        val wav = buildSyntheticWav(channels = 1, sampleRate = 24000, pcmPayload = ByteArray(16))
        assertTrue(OpenAiFmTtsEngine.isValidWav(wav))
    }

    @Test
    fun parseWavHeader_parsesLittleEndianFieldsAndSkipsOddPadding() {
        val wav = buildSyntheticWav(
            channels = 2,
            sampleRate = 24000,
            pcmPayload = ByteArray(32),
            includeOddJunkChunk = true
        )
        val info = OpenAiFmTtsEngine.parseWavHeader(wav)
        assertNotNull(info)
        assertEquals(2, info!!.channels)
        assertEquals(24000, info.sampleRate)
        assertEquals(32, info.dataLength)
        assertEquals(wav.size - 32, info.dataOffset)

        val broken = ByteArray(44)
        assertNull(OpenAiFmTtsEngine.parseWavHeader(broken))
    }

    private fun buildSyntheticWav(
        channels: Int,
        sampleRate: Int,
        pcmPayload: ByteArray,
        includeOddJunkChunk: Boolean = false
    ): ByteArray {
        val junkBytes = if (includeOddJunkChunk) 8 + 3 + 1 else 0 // header + 3 bytes + 1 pad byte
        val totalSize = 12 + (8 + 16) + junkBytes + 8 + pcmPayload.size
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF header
        buf.put('R'.code.toByte()).put('I'.code.toByte()).put('F'.code.toByte()).put('F'.code.toByte())
        buf.putInt(totalSize - 8)
        buf.put('W'.code.toByte()).put('A'.code.toByte()).put('V'.code.toByte()).put('E'.code.toByte())

        // fmt chunk (16 bytes)
        buf.put('f'.code.toByte()).put('m'.code.toByte()).put('t'.code.toByte()).put(' '.code.toByte())
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * channels * 2)
        buf.putShort((channels * 2).toShort())
        buf.putShort(16)

        // Optional odd-length JUNK chunk to verify padding skip
        if (includeOddJunkChunk) {
            buf.put('J'.code.toByte()).put('U'.code.toByte()).put('N'.code.toByte()).put('K'.code.toByte())
            buf.putInt(3)
            buf.put(1).put(2).put(3).put(0)
        }

        // data chunk
        buf.put('d'.code.toByte()).put('a'.code.toByte()).put('t'.code.toByte()).put('a'.code.toByte())
        buf.putInt(pcmPayload.size)
        buf.put(pcmPayload)
        return buf.array()
    }
}
