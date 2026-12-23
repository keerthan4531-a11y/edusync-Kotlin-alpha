package com.edusync.mobile.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentIntentParserTest {

    @Test
    fun parsesTanglishAndEnglishMailCheck() {
        assertEquals(
            AgentIntent.CheckMail,
            AgentIntentParser.parse("mail box la ethavathu mail vanthu irukka nu check panni sollu")
        )
        assertEquals(AgentIntent.CheckMail, AgentIntentParser.parse("Check my inbox for new mail"))
    }

    @Test
    fun parsesMailReplyWithAndWithoutBody() {
        val withBody = AgentIntentParser.parse("athuku reply panniru ok mam I will attend")
        assertTrue(withBody is AgentIntent.ReplyMail)
        assertEquals("ok mam I will attend", (withBody as AgentIntent.ReplyMail).body)

        val replayTypo = AgentIntentParser.parse("replay pannu thanks sir")
        assertTrue(replayTypo is AgentIntent.ReplyMail)
        assertEquals("thanks sir", (replayTypo as AgentIntent.ReplyMail).body)

        val bare = AgentIntentParser.parse("reply panniru")
        assertTrue(bare is AgentIntent.ReplyMail)
        assertNull((bare as AgentIntent.ReplyMail).body)
    }

    @Test
    fun parsesClassroomInviteAcceptAndDecline() {
        assertEquals(
            AgentIntent.RespondClassroomInvite(accept = true),
            AgentIntentParser.parse("classroom rq accept panniru")
        )
        assertEquals(
            AgentIntent.RespondClassroomInvite(accept = false),
            AgentIntentParser.parse("decline classroom invite")
        )
        assertEquals(
            AgentIntent.CheckClassroomInvites,
            AgentIntentParser.parse("any pending classroom invite irukka")
        )
    }

    @Test
    fun parsesJoinVoiceAndNavigationCommands() {
        assertEquals(AgentIntent.JoinClassroom("CS101A"), AgentIntentParser.parse("join class cs101a"))
        assertEquals(AgentIntent.SwitchVoice("coral"), AgentIntentParser.parse("change voice to coral"))
        assertEquals(AgentIntent.OpenScreen("mail"), AgentIntentParser.parse("open mail"))
        assertEquals(AgentIntent.OpenScreen("notifications"), AgentIntentParser.parse("open notifications"))
        assertEquals(AgentIntent.MarkAllNotificationsRead, AgentIntentParser.parse("mark all notifications read"))
        assertEquals(AgentIntent.CheckProgress, AgentIntentParser.parse("check my xp"))
    }

    @Test
    fun leavesGeneralStudyQuestionsToLlm() {
        assertNull(AgentIntentParser.parse("Explain binary search with an example"))
        assertNull(AgentIntentParser.parse("What is polymorphism in Kotlin?"))
    }
}
