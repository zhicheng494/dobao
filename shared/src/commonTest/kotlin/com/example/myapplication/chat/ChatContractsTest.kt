package com.example.myapplication.chat

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatContractsTest {
    @Test
    fun newMessageDefaultsToNoReaction() {
        val message = ChatMessage(
            id = "m1",
            role = ChatRole.ASSISTANT,
            content = "hello",
            createdAtMillis = 1L,
        )

        assertEquals(Reaction.NONE, message.reaction)
    }

    @Test
    fun selectingSameReactionClearsIt() {
        val message = assistantMessage(reaction = Reaction.LIKED)

        val updated = message.withReaction(Reaction.LIKED)

        assertEquals(Reaction.NONE, updated.reaction)
    }

    @Test
    fun selectingOppositeReactionReplacesPreviousReaction() {
        val message = assistantMessage(reaction = Reaction.LIKED)

        val updated = message.withReaction(Reaction.DISLIKED)

        assertEquals(Reaction.DISLIKED, updated.reaction)
    }

    @Test
    fun updatingReactionKeepsMessageContent() {
        val message = assistantMessage()

        val updated = message.withReaction(Reaction.LIKED)

        assertEquals(message.id, updated.id)
        assertEquals(message.role, updated.role)
        assertEquals(message.content, updated.content)
        assertEquals(message.status, updated.status)
        assertEquals(message.createdAtMillis, updated.createdAtMillis)
    }

    @Test
    fun handPreferenceHeuristicDetectsLeftAfterRepeatedLeftTouches() {
        val detector = HandPreferenceHeuristic()
            .recordTouch(x = 10f, width = 100f)
            .recordTouch(x = 20f, width = 100f)

        assertEquals(HandPreference.LEFT, detector.detect())
    }

    @Test
    fun handPreferenceHeuristicDetectsRightAfterRepeatedRightTouches() {
        val detector = HandPreferenceHeuristic()
            .recordTouch(x = 90f, width = 100f)
            .recordTouch(x = 80f, width = 100f)

        assertEquals(HandPreference.RIGHT, detector.detect())
    }

    @Test
    fun handPreferenceHeuristicKeepsUnknownForCenterTouches() {
        val detector = HandPreferenceHeuristic()
            .recordTouch(x = 50f, width = 100f)
            .recordTouch(x = 52f, width = 100f)

        assertEquals(HandPreference.UNKNOWN, detector.detect())
    }

    @Test
    fun handPreferenceHeuristicRequiresRepeatedDirectionalTouches() {
        val detector = HandPreferenceHeuristic()
            .recordTouch(x = 10f, width = 100f)

        assertEquals(HandPreference.UNKNOWN, detector.detect())
    }

    @Test
    fun handPreferenceStabilizerRequiresThreeMatchingResultsBeforeSwitching() {
        var stabilizer = HandPreferenceStabilizer()
        var preference = HandPreference.RIGHT

        repeat(2) {
            val stabilization = stabilizer.record(
                result = HandPreference.LEFT,
                current = preference,
            )
            stabilizer = stabilization.stabilizer
            preference = stabilization.preference
        }

        assertEquals(HandPreference.RIGHT, preference)

        val stabilization = stabilizer.record(
            result = HandPreference.LEFT,
            current = preference,
        )

        assertEquals(HandPreference.LEFT, stabilization.preference)
    }

    @Test
    fun handPreferenceStabilizerResetsWhenResultMatchesCurrentPreference() {
        var stabilizer = HandPreferenceStabilizer()
        var preference = HandPreference.LEFT

        repeat(2) {
            val stabilization = stabilizer.record(
                result = HandPreference.RIGHT,
                current = preference,
            )
            stabilizer = stabilization.stabilizer
            preference = stabilization.preference
        }

        val reset = stabilizer.record(
            result = HandPreference.LEFT,
            current = preference,
        )
        val next = reset.stabilizer.record(
            result = HandPreference.RIGHT,
            current = reset.preference,
        )

        assertEquals(HandPreference.LEFT, next.preference)
    }

    private fun assistantMessage(reaction: Reaction = Reaction.NONE): ChatMessage {
        return ChatMessage(
            id = "a1",
            role = ChatRole.ASSISTANT,
            content = "test reply",
            reaction = reaction,
            createdAtMillis = 1L,
        )
    }
}
