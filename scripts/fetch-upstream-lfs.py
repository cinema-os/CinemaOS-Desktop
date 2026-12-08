#!/usr/bin/env python3
"""Materialize Git LFS pointer files from a different repository's LFS store.

This fork has no LFS objects of its own; the libmpv runtimes are fetched from
the public upstream repository by oid via the LFS batch API (no auth needed
for a public repo). Usage: fetch-upstream-lfs.py <lfs-url> <glob-or-dir>...
"""
import hashlib, json, os, pathlib, sys, urllib.request

POINTER_HEAD = b"version https://git-lfs.github.com/spec/v1"


def parse_pointer(path):
    data = path.read_bytes()
    if not data.startswith(POINTER_HEAD) or len(data) > 1024:
        return None
    oid = size = None
    for line in data.decode().splitlines():
        if line.startswith("oid sha256:"):
            oid = line.split(":", 1)[1].strip()
        elif line.startswith("size "):
            size = int(line.split()[1])
    return (oid, size) if oid and size is not None else None


def main():
    base = sys.argv[1].rstrip("/")
    files = []
    for arg in sys.argv[2:]:
        p = pathlib.Path(arg)
        files += [f for f in (p.rglob("*") if p.is_dir() else [p]) if f.is_file()]
    todo = {}
    for f in files:
        ptr = parse_pointer(f)
        if ptr:
            todo[f] = ptr
    print(f"{len(todo)} LFS pointer files to fetch")
    if not todo:
        return
    objects = {}
    for oid, size in todo.values():
        objects[oid] = size
    req = urllib.request.Request(
        base + "/info/lfs/objects/batch",
        data=json.dumps({
            "operation": "download",
            "transfers": ["basic"],
            "objects": [{"oid": o, "size": s} for o, s in objects.items()],
        }).encode(),
        headers={
            "Accept": "application/vnd.git-lfs+json",
            "Content-Type": "application/vnd.git-lfs+json",
        },
    )
    with urllib.request.urlopen(req) as r:
        result = json.load(r)
    actions = {}
    for obj in result["objects"]:
        if "error" in obj:
            sys.exit(f"LFS error for {obj['oid']}: {obj['error']}")
        actions[obj["oid"]] = obj["actions"]["download"]
    cache = {}
    for f, (oid, size) in todo.items():
        if oid not in cache:
            dl = actions[oid]
            data = urllib.request.urlopen(
                urllib.request.Request(dl["href"], headers=dl.get("header", {}))
            ).read()
            if len(data) != size or hashlib.sha256(data).hexdigest() != oid:
                sys.exit(f"Checksum mismatch for {f} ({oid})")
            cache[oid] = data
        f.write_bytes(cache[oid])
        print(f"fetched {f} ({size} bytes)")


main()
