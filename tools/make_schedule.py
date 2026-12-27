#!/usr/bin/env python3
"""Writes the schedule that comes with the app, for the first start before the server has answered.

Usage: python3 -I tools/make_schedule.py FEED OUTPUT

FEED    schedule.v2.json, loaded right before the release
OUTPUT  core/data/src/commonMain/resources/app/taktfahrplan/core/data/schedule.txt
"""
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

# What EventDto reads. The rest is a quarter of the size.
EVENT_FIELDS = (
    "guid", "title", "start", "end", "url", "type", "languages", "abstract", "description", "participants", "room", "location",
    "track", "interpretations", "links", "flags", "meta",
)


def slim(event: dict) -> dict:
    event = {name: event[name] for name in EVENT_FIELDS if event.get(name) not in (None, [], "", {})}
    if "participants" in event:
        event["participants"] = [{"name": person.get("name")} for person in event["participants"]]
    if "links" in event:
        event["links"] = [{name: link.get(name) for name in ("type", "languages")} for link in event["links"]]
    return event


def main() -> None:
    feed, output = map(Path, sys.argv[1:])
    schedule = json.loads(feed.read_text(encoding="utf-8"))["schedule"]
    # The version ends with the time at which the server wrote the feed.
    written = datetime.fromisoformat(schedule["version"].rsplit("; ", 1)[1]).astimezone(timezone.utc)
    slimmed = {
        "schedule": {
            "conference": {"rooms": schedule["conference"]["rooms"]},
            "events": [slim(event) for event in schedule["events"]],
        },
    }
    text = json.dumps(slimmed, ensure_ascii=False, separators=(",", ":"))
    output.write_text(f"{written:%Y-%m-%dT%H:%M:%SZ}\n{text}\n", encoding="utf-8")


main()
