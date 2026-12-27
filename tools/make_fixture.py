#!/usr/bin/env python3
"""Makes the two test fixtures from a schedule feed.

Usage: python3 -I tools/make_fixture.py FEED ROOM_PLACES MAP_PLACES FEED_FIXTURE SESSIONS_FIXTURE

FEED              schedule.v2.json as served
ROOM_PLACES       core/data/src/commonMain/resources/app/taktfahrplan/core/data/room-places.json
MAP_PLACES        map-places.json beside it
FEED_FIXTURE      core/data/src/jvmTest/resources/feed-2026-12-26.json, the feed with less text and personal data
SESSIONS_FIXTURE  core/testing/src/commonMain/resources/app/taktfahrplan/core/testing/sessions-2026-12-26.json

The sessions are translated here on purpose, not by the app: the test that compares both then checks the
rules twice. A change of the rules belongs in SessionMapper and here.
"""
import argparse
import json
import re
import unicodedata
from pathlib import Path

DESCRIPTION_LENGTH = 200
MAIL_ADDRESS = re.compile(r"[\w.+-]+@[\w-]+(\.[\w-]+)+")

MAIN_STAGES = {"access", "distribute", "fork", "inspect", "modify"}
TRACKS = {
    "security-hacking": "Security",
    "hardware": "Hardware",
    "science": "Science",
    "ethics-society-politics": "Society",
    "chaos-community-creations": "Community",
    "art-culture-beauty": "Art",
    "entertainment": "Entertainment",
}
PLACEHOLDER = re.compile(r"t\.?b\.?[acd]\.?", re.IGNORECASE)


def is_unwanted(char):
    if unicodedata.category(char) == "Cf":
        return char not in "\u200c\u200d"
    if unicodedata.category(char) == "Cc":
        return char not in "\n\r\t"
    return 0xE0000 <= ord(char) < 0xF0000 or char in "\u034f\u115f\u1160\u17b4\u17b5\u3164\uffa0"


def clean_line(text):
    """What belongs in one line, without invisible characters. No text of the feed needs to be cut."""
    return "".join(" " if char in "\n\r\t\u2028\u2029" else char for char in text if not is_unwanted(char))


def clean_text(text):
    return "".join("\n" if char in "\u2028\u2029" else char for char in text if not is_unwanted(char))


def without_addresses(value):
    if isinstance(value, str):
        return MAIL_ADDRESS.sub("name@example.org", value)
    if isinstance(value, list):
        return [without_addresses(item) for item in value]
    if isinstance(value, dict):
        return {key: without_addresses(item) for key, item in value.items()}
    return value


def interpretation_links(event):
    return [link for link in event.get("links") or [] if link.get("type") == "INTERPRETATION"]


def shortened(feed):
    feed = without_addresses(feed)
    schedule = feed["schedule"]
    del schedule["persons"]
    for event in schedule["events"]:
        event["participants"] = [{"name": person["name"]} for person in event["participants"]]
        # The other links, images and attachments can lead to personal contacts, and the app reads none of them.
        event["links"] = interpretation_links(event)
        event.pop("image", None)
        event.pop("attachments", None)
        if event.get("description"):
            event["description"] = {
                language: text[:DESCRIPTION_LENGTH] for language, text in event["description"].items()
            }
    return feed


def kind_of(event):
    meta = event["meta"]
    known_track = (event.get("track") or {}).get("slug") in TRACKS
    if meta["kind"] == "official" and (known_track or (event.get("room") or {}).get("name") in MAIN_STAGES):
        return "MainStage"
    if meta["assembly"] == "hackertours":
        return "Tour"
    if meta["kind"] == "sos":
        return "SelfOrganized"
    return "Workshop" if event["type"] == "WORKSHOP" else "Community"


def plain_languages(codes):
    """The code without its region, such as `de` for `de-DE`, and each language once."""
    plain = (code.split("-")[0].strip().lower() for code in codes)
    return list(dict.fromkeys(code for code in plain if code))


def interpretation_of(event):
    linked = [language for link in interpretation_links(event) for language in link.get("languages") or []]
    return plain_languages((event.get("interpretations") or []) + linked)


def map_slug_of(event, location, map_places):
    """The assembly only counts if the event states no place, because that can be somewhere else."""
    if event.get("room"):
        return None
    name = location or event["meta"].get("assembly") or ""
    return map_places.get("".join(char for char in name.lower().replace("assembly", "") if char.isalnum()))


def session_of(event, recorded_rooms, map_places):
    room = (event.get("room") or {}).get("guid")
    location = (event.get("location") or {}).get("name") or ""
    location = None if not location.strip() or PLACEHOLDER.fullmatch(location.strip()) else clean_line(location)
    languages = plain_languages(event.get("languages") or [])
    abstract_language = "de" if languages and languages[0] == "de" else "en"
    abstract = clean_text(event["abstract"]) if event["abstract"].strip() else None
    return {
        "id": event["guid"],
        "title": clean_line(event["title"]),
        "speakers": [clean_line(person["name"]) for person in event["participants"]],
        "start": event["start"],
        "end": event["end"],
        "roomId": room,
        "locationText": location,
        "mapSlug": map_slug_of(event, location, map_places),
        "kind": kind_of(event),
        "track": TRACKS.get((event.get("track") or {}).get("slug")),
        "languages": languages,
        "interpretation": interpretation_of(event),
        "abstract": {abstract_language: abstract} if abstract else {},
        "description": {language: clean_text(text) for language, text in (event.get("description") or {}).items()},
        "recordingPlanned": room in recorded_rooms and "DO_NOT_RECORD" not in (event.get("flags") or []),
        "hubUrl": event["url"],
    }


def translated(feed, places, map_places):
    rooms = feed["schedule"]["conference"]["rooms"]
    recorded = {
        room["guid"] for room in rooms if (room.get("features") or {}).get("recording") == "RECORD_BY_DEFAULT"
    }
    place_of = {place["id"]: place for place in places}
    return {
        "rooms": [
            {
                "id": room["guid"],
                "name": clean_line(room["name"]),
                "hall": place_of[room["guid"]]["hall"],
                "point": place_of[room["guid"]]["point"],
                "slug": place_of[room["guid"]]["slug"],
            }
            for room in rooms
        ],
        "sessions": [session_of(event, recorded, map_places) for event in feed["schedule"]["events"]],
    }


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def one_item_per_line(items):
    return "[\n" + ",\n".join(compact(item) for item in items) + "\n]"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ("feed", "room_places", "map_places", "feed_fixture", "sessions_fixture"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()

    feed = shortened(json.loads(args.feed.read_text("utf-8")))
    places, map_places = (json.loads(path.read_text("utf-8")) for path in (args.room_places, args.map_places))
    sessions = translated(feed, places, map_places)

    schedule = feed["schedule"]
    head = compact({**feed, "schedule": {key: value for key, value in schedule.items() if key != "events"}})
    events = one_item_per_line(schedule["events"])
    # `schedule` is the last key of the feed, so its events can follow before the two closing braces.
    if not head.endswith("}}") or list(feed)[-1] != "schedule":
        raise SystemExit("the feed no longer ends with the schedule")
    args.feed_fixture.write_text(f'{head[:-2]},"events":{events}}}}}\n', "utf-8")
    args.sessions_fixture.write_text(
        f'{{"rooms":{one_item_per_line(sessions["rooms"])},"sessions":{one_item_per_line(sessions["sessions"])}}}\n',
        "utf-8",
    )
    print(f"{len(sessions['sessions'])} sessions, {len(sessions['rooms'])} rooms")


if __name__ == "__main__":
    main()
