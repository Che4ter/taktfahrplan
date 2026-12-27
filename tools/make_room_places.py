#!/usr/bin/env python3
"""Precomputes hall, map point, slug and walking minutes for every room of the schedule feed, and the names of all places.

The feed names no hall for most rooms and a wrong one for some, so the places come from c3nav.
Usage: python3 -I tools/make_room_places.py FEED LOCATIONS NAV OUTPUT PLACES

FEED       schedule.v2.json
LOCATIONS  answer of the c3nav endpoint /api/v2/map/locations/
NAV        walking graph with `nodes` {id: [level, x, y]} and `edges` [[from, to, metres, way type]]
OUTPUT     core/data/src/commonMain/resources/app/taktfahrplan/core/data/room-places.json
PLACES     map-places.json beside it, with the c3nav slug for every name an event can state as its place
"""
import argparse
import heapq
import json
import math
import re
from collections import defaultdict
from pathlib import Path

# Rooms that c3nav knows by another name: the slug or the id of the location.
KNOWN_LOCATIONS = {
    "Späti x Komona": "komona",
    "komonin": "komona",
    "Sendezentrum Bühne": 2362,
    "Wikipaka-Workshopraum": 2361,
    "House of Tea workshop space": 1084,
    "Hexenhaus": "haecksen",
    "B4/1_Workshop Space 1": 1034,
    "B4/1_Workshop Space 2": 1033,
    "B4/1_Workshop Space 2_round table": 1032,
    "NapLab": "naplab",
    "Alles wird gut (Ausstellungsfläche)": 2848,
    "Hackertours": 1678,
    "Workshop Room 1 + 2": 2368,
    "Workshop Room 1": 2368,
    "Workshop Room 2": 2368,
    # c3nav knows one Lounge. The point of Chill Floor, Synth Space and Open Source Floor is assumed to be the Lounge's.
    "c3lounge": "c3lounge",
    "Chill Floor": "c3lounge",
    "Synth Space": "c3lounge",
    "Open Source Floor": "c3lounge",
}
HALLS = {"A1", "A2", "A4", "B1", "B2", "B3", "B4", "B7", "A4Upper", "FoyerEast", "Entrance", "Unknown"}

GUID = re.compile(r"[0-9a-f-]{36}$")
METRES_PER_SECOND = 1.05
# Extra metres for a way type of the walking graph, such as stairs and lifts.
WAY_TYPE_PENALTY = {0: 0, 1: 6, 2: 6, 3: 45, 34: 120}
# A room joins the graph at its nearest nodes. The straight line there is a little too short.
NEAREST_NODES = 4
DETOUR_FACTOR = 1.3


class Locations:
    def __init__(self, locations):
        placed = [x for x in locations if x.get("point")]
        self.by_id = {x["id"]: x for x in placed}
        self.by_slug = {x["slug"]: x for x in placed if x.get("slug")}
        self.by_title = {x["title"].lower(): x for x in placed}
        self.by_guid = {x["add_search"]: x for x in placed if GUID.match(x.get("add_search") or "")}

    def of_room(self, room):
        known = KNOWN_LOCATIONS.get(room["name"])
        parent = room.get("parent") or {}
        return (
            self.by_id.get(known)
            or self.by_slug.get(known)
            or self.by_title.get(room["name"].lower())
            or self.by_guid.get(parent.get("guid"))
            or self.by_slug.get(parent.get("slug"))
        )


def hall_of(room, location):
    if room["name"] == "modify":
        return "A4Upper"
    if location:
        text = f"{location.get('subtitle') or ''} {location['title']}"
        if match := re.search(r"Hall ([AB]\d)", text):
            return match.group(1)
        if match := re.search(r"Corridor (?:Foyer East|B\d)/(B\d)", text):
            return match.group(1)
        if "SoS P" in text or "SoS S" in text:
            return "A4Upper"
        if "Foyer East" in text:
            return "FoyerEast"
        if "Entrance" in text:
            return "Entrance"
    description = (room.get("description") or {}).get("en") or ""
    match = re.search(r"\b([AB]\d)\b", f"{description} {room['name']}")
    return match.group(1) if match else "Unknown"


class WalkingGraph:
    def __init__(self, nav):
        self.nodes = {int(node): place for node, place in nav["nodes"].items()}
        self.ways = defaultdict(list)
        for start, end, metres, way_type in nav["edges"]:
            self.ways[start].append((end, metres + WAY_TYPE_PENALTY.get(way_type, 0)))

    def entries(self, point):
        level, x, y = point
        near = sorted(
            (math.hypot(node_x - x, node_y - y), node)
            for node, (node_level, node_x, node_y, *_) in self.nodes.items()
            if node_level == level
        )
        return [(metres * DETOUR_FACTOR, node) for metres, node in near[:NEAREST_NODES]]

    def distances(self, point):
        distances = {}
        queue = self.entries(point)
        heapq.heapify(queue)
        while queue:
            metres, node = heapq.heappop(queue)
            if node in distances:
                continue
            distances[node] = metres
            for following, length in self.ways[node]:
                if following not in distances:
                    heapq.heappush(queue, (metres + length, following))
        return distances

    def minutes(self, distances, point):
        reachable = [distances[node] + metres for metres, node in self.entries(point) if node in distances]
        return max(1, math.ceil(min(reachable) / METRES_PER_SECOND / 60)) if reachable else None


def key_of(name):
    """What is left of a name to compare it, the same as in RoomPlaces.kt."""
    return "".join(char for char in name.lower().replace("assembly", "") if char.isalnum())


def slugs_by_name(rooms, locations):
    """The slug for each key of a name. Rooms go before titles and titles before slugs. A name of two places is none."""
    named = [(room["name"], (locations.of_room(room) or {}).get("slug")) for room in rooms]
    titles = [(location["title"], slug) for slug, location in locations.by_slug.items()]
    slugs = [(slug, slug) for slug in locations.by_slug]
    places = {}
    for names in (named, titles, slugs):
        found = defaultdict(set)
        for name, slug in names:
            found[key_of(name)].add(slug)
        for key, candidates in found.items():
            if key and key not in places:
                places[key] = candidates.pop() if len(candidates) == 1 else None
    return {key: slug for key, slug in sorted(places.items()) if slug}


def room_places(feed, locations, nav):
    rooms = feed["schedule"]["conference"]["rooms"]
    found = {room["guid"]: Locations.of_room(locations, room) for room in rooms}
    graph = WalkingGraph(nav)
    places = []
    for room in rooms:
        location = found[room["guid"]]
        hall = hall_of(room, location)
        if hall not in HALLS:
            raise SystemExit(f"{room['name']}: hall {hall} is missing in the enum Hall")
        distances = graph.distances(location["point"]) if location else {}
        minutes = [
            None
            if other is room or not found[other["guid"]]
            else graph.minutes(distances, found[other["guid"]]["point"])
            for other in rooms
        ]
        places.append(
            {
                "id": room["guid"],
                "name": room["name"],
                "hall": hall,
                "point": location["point"] if location else None,
                "slug": location.get("slug") if location else None,
                "minutes": minutes,
            }
        )
    return places


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for name in ("feed", "locations", "nav", "output", "places"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    feed, locations, nav = (json.loads(path.read_text("utf-8")) for path in (args.feed, args.locations, args.nav))

    locations = Locations(locations)
    places = room_places(feed, locations, nav)
    lines = ",\n".join(json.dumps(place, ensure_ascii=False, separators=(",", ":")) for place in places)
    args.output.write_text(f"[\n{lines}\n]\n", "utf-8")
    slugs = slugs_by_name(feed["schedule"]["conference"]["rooms"], locations)
    args.places.write_text(json.dumps(slugs, ensure_ascii=False, indent=0, separators=(",", ":")) + "\n", "utf-8")
    print(f"{len(places)} rooms, without a point: {[p['name'] for p in places if not p['point']]}")


if __name__ == "__main__":
    main()
