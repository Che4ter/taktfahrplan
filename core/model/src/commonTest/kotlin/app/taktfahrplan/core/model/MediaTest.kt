package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class MediaTest {
    private val stage = RoomId("stage")
    private val url = "https://streaming.media.ccc.de/40c3/stage"
    private val talk = session("talk", "14:00", "15:00", room = "stage")
    private val unrecorded = talk.copy(recordingPlanned = false)

    private fun media(
        loaded: String? = null,
        onAir: SessionId? = null,
        vararg recordings: Pair<SessionId, String>,
        isStreaming: Boolean = true,
    ) = Media(mapOf(stage to StreamRoom(url, isStreaming, onAir)), loaded?.let(::at), mapOf(*recordings))

    @Test
    fun media_beforeSession_namesTheStart() {
        assertEquals(MediaState.StreamFrom(talk.start), media().stateOf(talk, at("13:49")))
    }

    @Test
    fun media_shortlyBeforeSession_alreadyHasTheStream() {
        val soon = MediaState.StreamFrom(talk.start, url)

        assertEquals(MediaState.StreamFrom(talk.start), media().stateOf(talk, talk.start - 10.minutes - 1.seconds))
        assertEquals(soon, media().stateOf(talk, talk.start - 10.minutes))
        assertEquals(soon, media(loaded = "13:55", onAir = SessionId("before")).stateOf(talk, at("13:59")))
    }

    @Test
    fun media_shortlyBeforeSessionButNoStreamIsOn_onlyNamesTheStart() {
        val media = media(loaded = "13:55", isStreaming = false)

        assertEquals(MediaState.StreamFrom(talk.start), media.stateOf(talk, at("13:59")))
    }

    @Test
    fun streamOf_room_isThereUnlessTheServerJustSaidOtherwise() {
        assertEquals(url, media().streamOf(stage, at("13:00")))
        assertEquals(url, media(loaded = "14:05", onAir = null).streamOf(stage, at("14:06")))
        assertEquals(null, media(loaded = "14:05", isStreaming = false).streamOf(stage, at("14:06")))
        assertEquals(url, media(loaded = "14:05", isStreaming = false).streamOf(stage, at("14:16")))
        assertEquals(null, media().streamOf(RoomId("attic"), at("14:06")))
    }

    @Test
    fun media_duringSession_isLive() {
        val media = media(loaded = "14:05", onAir = talk.id)

        assertEquals(MediaState.Live(url), media.stateOf(talk, at("14:05")))
        assertEquals(MediaState.Live(url), media.stateOf(talk, talk.end - 1.seconds))
    }

    @Test
    fun media_startAndEnd_boundTheStream() {
        assertEquals(MediaState.Live(url), media().stateOf(talk, talk.start))
        assertEquals(MediaState.RecordingPending, media().stateOf(talk, talk.end))
    }

    @Test
    fun media_serverJustSaidNothingIsOn_isNotLive() {
        val media = media(loaded = "14:05", onAir = null)

        assertEquals(MediaState.RecordingPending, media.stateOf(talk, at("14:15")))
        assertEquals(MediaState.Live(url), media.stateOf(talk, at("14:16")))
    }

    /** Until the server was asked again, which can take 7 minutes from the start. */
    @Test
    fun media_breakGoesOnAfterTheStart_staysLiveUntilTheNextAnswer() {
        val media = media(loaded = "14:01", onAir = null)

        assertEquals(MediaState.Live(url), media.stateOf(talk, at("14:07")))
        assertEquals(MediaState.RecordingPending, media.stateOf(talk, at("14:08")))
    }

    @Test
    fun media_loadedBeforeTheStart_doesNotCountForTheSession() {
        assertEquals(MediaState.Live(url), media(loaded = "13:59", onAir = null).stateOf(talk, at("14:01")))
    }

    @Test
    fun media_serverJustSaidNoStreamIsOn_isNotLiveEither() {
        val before = media(loaded = "13:59", isStreaming = false)
        val during = media(loaded = "14:05", isStreaming = false)

        assertEquals(MediaState.RecordingPending, before.stateOf(talk, at("14:01")))
        assertEquals(MediaState.RecordingPending, during.stateOf(talk, at("14:06")))
        assertEquals(MediaState.Live(url), before.stateOf(talk, at("14:10")))
    }

    @Test
    fun media_loadedAfterTheLastTickOfTheScreen_counts() {
        val media = media(loaded = "14:15", onAir = null)

        assertEquals(MediaState.RecordingPending, media.stateOf(talk, at("14:15") - 45.seconds))
        assertEquals(MediaState.RecordingPending, media.stateOf(talk, at("14:15") - 90.seconds))
        assertEquals(MediaState.Live(url), media.stateOf(talk, at("14:15") - 91.seconds))
    }

    @Test
    fun media_clockSetBack_doesNotTrustTheFeed() {
        assertEquals(MediaState.Live(url), media(loaded = "14:30", onAir = null).stateOf(talk, at("14:10")))
    }

    @Test
    fun media_otherSessionOnAir_isLiveOnlyAroundTheStart() {
        val overrun = SessionId("overrun")

        assertEquals(MediaState.Live(url), media("14:01", overrun).stateOf(talk, at("14:02")))
        assertEquals(MediaState.Live(url), media("14:05", overrun).stateOf(talk, at("14:09")))
        assertEquals(MediaState.RecordingPending, media("14:05", overrun).stateOf(talk, at("14:10")))
    }

    @Test
    fun media_notToBeRecorded_isNotAnnouncedAndNeedsTheServer() {
        assertEquals(MediaState.None, media().stateOf(unrecorded, at("13:59")))
        assertEquals(MediaState.None, media().stateOf(unrecorded, at("14:10")))
        assertEquals(MediaState.None, media("14:05", SessionId("other")).stateOf(unrecorded, at("14:10")))
        assertEquals(MediaState.Live(url), media("14:05", unrecorded.id).stateOf(unrecorded, at("14:10")))
        assertEquals(MediaState.None, media("14:05", unrecorded.id).stateOf(unrecorded, at("15:10")))
    }

    @Test
    fun media_roomWithoutStream_onlyHasTheRecording() {
        val elsewhere = talk.copy(roomId = RoomId("attic"))

        assertEquals(MediaState.None, media().stateOf(elsewhere, at("13:00")))
        assertEquals(MediaState.RecordingPending, media().stateOf(elsewhere, at("14:10")))
        assertEquals(MediaState.None, media().stateOf(elsewhere.copy(recordingPlanned = false), at("16:00")))
        assertEquals(MediaState.None, media().stateOf(talk.copy(roomId = null), at("13:00")))
    }

    @Test
    fun media_recordingIsOut_winsAtAnyTime() {
        val page = "https://media.ccc.de/v/40c3-talk"
        val media = media(null, null, talk.id to page)

        listOf("13:00", "14:10", "16:00").forEach { assertEquals(MediaState.Recorded(page), media.stateOf(talk, at(it))) }
        assertEquals(MediaState.Recorded(page), media.stateOf(unrecorded.copy(cancelled = true), at("16:00")))
    }

    @Test
    fun media_recordingThatNeverCame_isNoLongerAnnounced() {
        val end = Instant.parse("2027-01-16T06:00:00+01:00")

        assertEquals(MediaState.RecordingPending, media().stateOf(talk, end - 1.seconds))
        assertEquals(MediaState.None, media().stateOf(talk, end))
    }

    @Test
    fun media_cancelledSession_hasNothing() {
        listOf("13:00", "14:10", "16:00").forEach {
            assertEquals(MediaState.None, media().stateOf(talk.copy(cancelled = true), at(it)))
        }
    }

    @Test
    fun media_severalMinutesAfterLoading_stillCounts() {
        val media = media(loaded = "14:00", onAir = null)

        assertEquals(MediaState.RecordingPending, media.stateOf(talk, talk.start + 10.minutes))
        assertEquals(MediaState.Live(url), media.stateOf(talk, talk.start + 10.minutes + 1.seconds))
    }

    @Test
    fun canBeWatched_plannedToWatchLater_fromTheStartOn() {
        val pick = PlanFixtures.planned(talk, PickState.WatchLater)

        assertEquals(false, pick.canBeWatched(talk, MediaState.None, talk.start - 1.seconds))
        assertEquals(true, pick.canBeWatched(talk, MediaState.None, talk.start))
    }

    @Test
    fun canBeWatched_plannedToAttend_onlyWithARecording() {
        val pick = PlanFixtures.planned(talk, PickState.Going)

        assertEquals(false, pick.canBeWatched(talk, MediaState.RecordingPending, talk.end))
        assertEquals(true, pick.canBeWatched(talk, MediaState.Recorded(url), talk.end))
    }

    @Test
    fun canBeWatched_cancelled_onlyWithARecordingOrToTakeTheMarkOff() {
        val cancelled = talk.copy(cancelled = true)
        val pick = PlanFixtures.planned(talk, PickState.WatchLater)

        assertEquals(false, pick.canBeWatched(cancelled, MediaState.None, talk.end))
        assertEquals(true, pick.canBeWatched(cancelled, MediaState.Recorded(url), talk.end))
        assertEquals(true, pick.copy(isWatched = true).canBeWatched(cancelled, MediaState.None, talk.end))
    }
}
