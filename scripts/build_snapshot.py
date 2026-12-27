#!/usr/bin/env python3
"""Build the compact ATAC/Roma Mobilita snapshot used by the Android app.

The official GTFS feed is ~70 MB zipped and contains millions of stop_times rows,
which is too heavy to download and parse on a phone every day. This script keeps
the network topology (stops, lines, canonical directions, simplified shapes) and a
compact timetable summary (headway, first/last departure) per route direction.

Usage:
    python3 scripts/build_snapshot.py --zip rome_static_gtfs.zip --out dist/gtfs_snapshot.json.gz
    python3 scripts/build_snapshot.py --download --out dist/gtfs_snapshot.json.gz

Data source: Roma Mobilita / ATAC open data (GTFS), see README for attribution.
"""
from __future__ import annotations

import argparse
import csv
import gzip
import hashlib
import io
import json
import math
import os
import statistics
import sys
import time
import urllib.request
import zipfile

GTFS_URL = "https://romamobilita.it/sites/default/files/rome_static_gtfs.zip"
GTFS_MD5_URL = "https://romamobilita.it/sites/default/files/rome_static_gtfs.zip.md5"
USER_AGENT = "ATAC-merda-data-pipeline/1.0 (open source Android app)"


def log(msg: str) -> None:
    print(f"[snapshot] {msg}", file=sys.stderr, flush=True)


def parse_time(value: str) -> int:
    h, m, s = value.strip().split(":")
    return int(h) * 3600 + int(m) * 60 + int(s)


def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371000.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(a)))


def open_csv(z: zipfile.ZipFile, name: str):
    return csv.DictReader(io.TextIOWrapper(z.open(name), encoding="utf-8-sig", newline=""))


def download(url: str, dest: str) -> None:
    log(f"downloading {url}")
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=180) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(1024 * 256)
            if not chunk:
                break
            out.write(chunk)


def simplify_shape(points: list[tuple[float, float, float]], min_dist_m: float) -> list[list[float]]:
    if not points:
        return []
    kept = [points[0]]
    for pt in points[1:-1]:
        last = kept[-1]
        if haversine_m(last[0], last[1], pt[0], pt[1]) >= min_dist_m:
            kept.append(pt)
    if len(points) > 1:
        last = kept[-1]
        end = points[-1]
        if last is not end and (len(kept) == 1 or haversine_m(last[0], last[1], end[0], end[1]) >= 1.0):
            kept.append(end)
    return [[round(p[0], 5), round(p[1], 5)] for p in kept]


def route_mode(route_type: str) -> str:
    t = route_type.strip()
    if t == "1":
        return "METRO"
    if t == "0":
        return "TRAM"
    return "BUS"


def display_code(route_id: str, short_name: str, mode: str) -> str:
    code = (short_name or route_id).strip()
    if mode == "METRO":
        if code.upper().startswith("ME"):
            return code[2:] or code
    return code


def build(zip_path: str, out_path: str, min_shape_m: float) -> dict:
    started = time.time()
    z = zipfile.ZipFile(zip_path)

    # ------------------------------------------------------------------ routes
    routes = {}
    for row in open_csv(z, "routes.txt"):
        rid = row["route_id"].strip()
        mode = route_mode(row["route_type"])
        code = display_code(rid, row.get("route_short_name", ""), mode)
        if mode == "METRO":
            name = f"Metro {code}"
        elif mode == "TRAM":
            name = f"Tram {code}"
        else:
            name = f"Bus {code}"
        routes[rid] = {
            "id": rid,
            "code": code,
            "name": name,
            "mode": mode,
            "agency": row.get("agency_id", "").strip(),
        }
    log(f"routes: {len(routes)}")

    # ------------------------------------------------------------------ stops
    stops = {}
    for row in open_csv(z, "stops.txt"):
        sid = row["stop_id"].strip()
        try:
            lat = float(row["stop_lat"])
            lon = float(row["stop_lon"])
        except (TypeError, ValueError):
            continue
        stops[sid] = {
            "id": sid,
            "name": row["stop_name"].strip(),
            "lat": round(lat, 6),
            "lon": round(lon, 6),
            "lines": set(),
        }
    log(f"stops: {len(stops)}")

    # ------------------------------------------------------------------ calendar
    dates = {}
    for row in open_csv(z, "calendar_dates.txt"):
        d = row["date"].strip()
        if row["exception_type"].strip() == "1":
            dates.setdefault(d, set()).add(row["service_id"].strip())
    valid_dates = sorted(dates.keys())

    # ------------------------------------------------------------------ trips
    trips = {}
    for row in open_csv(z, "trips.txt"):
        tid = row["trip_id"].strip()
        trips[tid] = (
            row["route_id"].strip(),
            int(row["direction_id"].strip() or "0"),
            row.get("trip_headsign", "").strip(),
            row.get("shape_id", "").strip(),
            row["service_id"].strip(),
        )
    log(f"trips: {len(trips)}")

    # ------------------------------------------------------------------ stop_times (streamed)
    # pattern key -> info. A pattern is a unique sequence of stop_ids for a route/direction.
    patterns: dict[tuple, dict] = {}
    current_trip = None
    cur_stops: list[str] = []
    cur_times: list[int] = []
    processed = 0
    missing_trips = 0

    def finalize_trip():
        nonlocal processed, missing_trips
        if current_trip is None or len(cur_stops) < 2:
            return
        meta = trips.get(current_trip)
        if meta is None:
            missing_trips += 1
            return
        route_id, direction, headsign, shape_id, service_id = meta
        if route_id not in routes:
            return
        key = (route_id, direction, tuple(cur_stops))
        info = patterns.get(key)
        dep = cur_times[0]
        if info is None:
            patterns[key] = {
                "count": 1,
                "times": cur_times.copy(),
                "departures": {service_id: [dep]},
                "headsigns": {headsign: 1} if headsign else {},
                "shapes": {shape_id: 1} if shape_id else {},
                "services": {service_id},
            }
        else:
            info["count"] += 1
            info["departures"].setdefault(service_id, []).append(dep)
            if headsign:
                info["headsigns"][headsign] = info["headsigns"].get(headsign, 0) + 1
            if shape_id:
                info["shapes"][shape_id] = info["shapes"].get(shape_id, 0) + 1
            info["services"].add(service_id)
        processed += 1

    with z.open("stop_times.txt") as raw:
        reader = csv.reader(io.TextIOWrapper(raw, encoding="utf-8-sig", newline=""))
        header = next(reader)
        idx = {name: header.index(name) for name in ("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence")}
        # Some feeds are not grouped by trip: detect and fall back to buffering.
        ordered = True
        last_seq = None
        for row in reader:
            tid = row[idx["trip_id"]].strip()
            if tid != current_trip:
                if current_trip is not None:
                    finalize_trip()
                # If this trip was already seen, the file is not grouped: abort streaming mode.
                if tid in processed_trips:
                    ordered = False
                    break
                current_trip = tid
                processed_trips.add(tid)
                cur_stops = []
                cur_times = []
                last_seq = -1
            seq = int(row[idx["stop_sequence"]])
            if seq <= last_seq:
                continue
            last_seq = seq
            t = row[idx["departure_time"]].strip() or row[idx["arrival_time"]].strip()
            cur_stops.append(row[idx["stop_id"]].strip())
            cur_times.append(parse_time(t))
        if ordered:
            finalize_trip()

    if not ordered:
        log("stop_times not grouped by trip, switching to buffered mode")
        with z.open("stop_times.txt") as raw:
            reader = csv.reader(io.TextIOWrapper(raw, encoding="utf-8-sig", newline=""))
            header = next(reader)
            idx = {name: header.index(name) for name in ("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence")}
            rows_by_trip: dict[str, list[tuple[int, str, int]]] = {}
            for row in reader:
                tid = row[idx["trip_id"]].strip()
                t = row[idx["departure_time"]].strip() or row[idx["arrival_time"]].strip()
                rows_by_trip.setdefault(tid, []).append((int(row[idx["stop_sequence"]]), row[idx["stop_id"]].strip(), parse_time(t)))
        processed = 0
        missing_trips = 0
        current_trip = None
        for tid, items in rows_by_trip.items():
            items.sort()
            cur_stops = [x[1] for x in items]
            cur_times = [x[2] for x in items]
            current_trip = tid
            finalize_trip()

    log(f"patterns: {len(patterns)}, trips processed: {processed}")

    # ------------------------------------------------------------------ shapes (only used ones)
    used_shapes: set[str] = set()
    # We first choose the canonical pattern per route+direction, then load only its shapes.
    canonical: dict[tuple, tuple] = {}
    by_route_dir: dict[tuple, list] = {}
    for key, info in patterns.items():
        by_route_dir.setdefault((key[0], key[1]), []).append((key, info))

    # Prefer patterns that run on the most recent service date, then by trip count.
    latest_date = valid_dates[-1] if valid_dates else None
    latest_services = dates.get(latest_date, set()) if latest_date else set()
    for rd, items in by_route_dir.items():
        def score(item):
            key, info = item
            active = 1 if info["services"] & latest_services else 0
            return (info["count"], active)
        key, info = max(items, key=score)
        canonical[rd] = (key, info)
        shapes = info["shapes"]
        if shapes:
            used_shapes.add(max(shapes, key=shapes.get))

    log(f"canonical directions: {len(canonical)}, shapes to load: {len(used_shapes)}")

    shapes_raw: dict[str, list[tuple[int, float, float]]] = {sid: [] for sid in used_shapes}
    if used_shapes:
        for row in open_csv(z, "shapes.txt"):
            sid = row["shape_id"].strip()
            if sid in shapes_raw:
                try:
                    shapes_raw[sid].append((
                        int(row["shape_pt_sequence"]),
                        float(row["shape_pt_lat"]),
                        float(row["shape_pt_lon"]),
                    ))
                except ValueError:
                    continue
    shapes: dict[str, list[list[float]]] = {}
    for sid, pts in shapes_raw.items():
        pts.sort(key=lambda p: p[0])
        shapes[sid] = simplify_shape([(p[1], p[2], 0.0) for p in pts], min_shape_m)
    log(f"shapes loaded: {len(shapes)}, total points: {sum(len(v) for v in shapes.values())}")

    # ------------------------------------------------------------------ assemble lines
    out_lines = []
    for rid in sorted(routes.keys()):
        route = routes[rid]
        dirs = []
        for direction in (0, 1):
            entry = canonical.get((rid, direction))
            if entry is None:
                continue
            key, info = entry
            stop_ids = list(key[2])
            if any(s not in stops for s in stop_ids):
                continue
            # Pick one representative service (the one with the most departures,
            # preferring services active on the latest date in the feed) so that
            # different day types are not mixed into the same headway.
            by_service = info["departures"]
            def service_score(item):
                sid, values = item
                return (len(values), 1 if sid in latest_services else 0)
            best_service = max(by_service.items(), key=service_score)[0]
            deps = sorted(by_service[best_service])
            if len(deps) >= 3:
                diffs = [b - a for a, b in zip(deps, deps[1:]) if 30 <= (b - a) <= 3600]
                headway = int(statistics.median(diffs)) if diffs else 900
            elif len(deps) == 2:
                headway = max(120, min(3600, deps[1] - deps[0]))
            else:
                headway = 1800
            headway = max(120, min(3600, headway))
            first_dep = deps[0] if deps else 5 * 3600
            last_dep = deps[-1] if deps else 23 * 3600
            headsign = ""
            if info["headsigns"]:
                headsign = max(info["headsigns"], key=info["headsigns"].get)
            if not headsign:
                headsign = stops[stop_ids[-1]]["name"]
            shape_id = ""
            if info["shapes"]:
                shape_id = max(info["shapes"], key=info["shapes"].get)
            shape = shapes.get(shape_id, [])
            if len(shape) < 2:
                shape = [[stops[s]["lat"], stops[s]["lon"]] for s in stop_ids]
            times = info["times"]
            times = [max(0, t - times[0]) for t in times]
            # Cap absurd waiting times caused by malformed rows.
            for i in range(1, len(times)):
                if times[i] <= times[i - 1]:
                    times[i] = times[i - 1] + 30
            dirs.append({
                "id": f"{rid}-{direction}",
                "headsign": headsign,
                "stops": stop_ids,
                "times": times,
                "shape": shape,
                "headway": headway,
                "offset": first_dep,
                "start": first_dep + times[0],
                "end": last_dep + times[-1],
                "shapeId": shape_id,
            })
            for s in stop_ids:
                stops[s]["lines"].add(rid)
        if dirs:
            out_lines.append({
                "id": rid,
                "code": route["code"],
                "name": route["name"],
                "mode": route["mode"],
                "agency": route["agency"],
                "directions": dirs,
            })

    used_stop_ids = set()
    for line in out_lines:
        for d in line["directions"]:
            used_stop_ids.update(d["stops"])
    out_stops = []
    for sid in sorted(used_stop_ids):
        s = stops[sid]
        out_stops.append({
            "id": s["id"],
            "name": s["name"],
            "lat": s["lat"],
            "lon": s["lon"],
            "lines": sorted(s["lines"]),
        })

    snapshot = {
        "format": 1,
        "generatedAt": int(time.time() * 1000),
        "validFrom": valid_dates[0] if valid_dates else None,
        "validUntil": valid_dates[-1] if valid_dates else None,
        "source": "Roma Mobilita / ATAC GTFS (demo non ufficiale)",
        "lines": out_lines,
        "stops": out_stops,
    }
    raw = json.dumps(snapshot, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    digest = hashlib.md5(raw).hexdigest()
    snapshot["md5"] = digest
    raw = json.dumps(snapshot, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    # The app hashes the final JSON bytes; meta files advertise that same digest so a cached
    # snapshot can be compared with GitHub Pages before downloading it.
    file_digest = hashlib.md5(raw).hexdigest()

    os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
    if out_path.endswith(".gz"):
        with gzip.open(out_path, "wb", compresslevel=9) as f:
            f.write(raw)
    else:
        with open(out_path, "wb") as f:
            f.write(raw)

    # Version file for cheap change detection by the app and pipelines.
    meta_path = os.path.join(os.path.dirname(os.path.abspath(out_path)), "gtfs_snapshot.meta.json")
    with open(meta_path, "w", encoding="utf-8") as f:
        json.dump({"md5": file_digest, "generatedAt": snapshot["generatedAt"], "validUntil": snapshot["validUntil"]}, f)

    log(f"lines: {len(out_lines)}, stops: {len(out_stops)}, raw: {len(raw) / 1e6:.2f} MB, file: {os.path.getsize(out_path) / 1e6:.2f} MB, md5: {file_digest}, elapsed: {time.time() - started:.1f}s")
    return snapshot


processed_trips: set[str] = set()

def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--zip", default="rome_static_gtfs.zip")
    parser.add_argument("--out", default="dist/gtfs_snapshot.json.gz")
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--min-shape-m", type=float, default=25.0)
    args = parser.parse_args()
    if args.download:
        if not os.path.exists(args.zip):
            os.makedirs(os.path.dirname(os.path.abspath(args.zip)), exist_ok=True)
            download(GTFS_URL, args.zip)
    build(args.zip, args.out, args.min_shape_m)


if __name__ == "__main__":
    main()
