package app.taktfahrplan.core.data.network

/** The feed of 26 December 2026, made by `tools/make_fixture.py`. */
internal val realFeed: String by lazy { fixture("/feed-2026-12-26.json") }

/** All rooms of the feed some hours later, when it had grown, and a few of its events. */
internal val laterFeed: String by lazy { fixture("/feed-2026-12-26-late.json") }

private fun fixture(path: String): String =
    checkNotNull(object {}.javaClass.getResource(path)) { "The fixture $path is missing" }.readText()

/** A feed with [events] in one listed room, `room-1`, that is recorded by default. */
internal fun feedWith(
    vararg events: String,
    rooms: String = """[{ "guid": "room-1", "name": "Saal 1", "features": { "recording": "RECORD_BY_DEFAULT" } }]""",
): String =
    """
    {
      "schedule": {
        "conference": {
          "rooms": $rooms
        },
        "events": [${events.joinToString()}]
      }
    }
    """

/** An event with the fields every event needs, plus [fields]. */
internal fun event(guid: String, vararg fields: String): String {
    val required = listOf(
        """"guid": "$guid"""",
        """"title": "Title of $guid"""",
        """"start": "2026-12-27T11:00:00+01:00"""",
        """"end": "2026-12-27T11:30:00+01:00"""",
        """"url": "https://example.org/$guid"""",
    )
    return (required + fields).joinToString(prefix = "{", postfix = "}")
}
