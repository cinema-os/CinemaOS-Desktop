#!/usr/bin/env python3
"""Match libmpv's libplacebo ABI using the pinned Homebrew Monterey bottles."""

import argparse
import hashlib
import io
import json
from pathlib import Path
import subprocess
import tarfile
import urllib.request


BOTTLE_SHA256 = {
    "arm64": "bfba0779b291723de7012b77cfc04e2d2909764012580e002808658697768ef2",
    "x86_64": "be243d1baa8e092186e1f6a7d8be0964e243bcb77fe2372dbc3736c3a3f8d910",
}
PLACEBO_OLD = "libplacebo.338.dylib"
PLACEBO_NEW = "libplacebo.349.dylib"
BOTTLE_DEPS = {
    "shaderc": "libshaderc_shared.1.dylib",
    "vulkan-loader": "libvulkan.1.dylib",
    "little-cms2": "liblcms2.2.dylib",
}


def read_bottle(arch):
    registry = "https://ghcr.io"
    repository = "homebrew/core/libplacebo"
    with urllib.request.urlopen(
        f"{registry}/token?service=ghcr.io&scope=repository:{repository}:pull",
        timeout=30,
    ) as response:
        token = json.load(response)["token"]
    digest = BOTTLE_SHA256[arch]
    request = urllib.request.Request(
        f"{registry}/v2/{repository}/blobs/sha256:{digest}",
        headers={"Authorization": f"Bearer {token}"},
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        compressed = response.read()
    if hashlib.sha256(compressed).hexdigest() != digest:
        raise RuntimeError(f"libplacebo bottle checksum mismatch for {arch}")
    with tarfile.open(fileobj=io.BytesIO(compressed), mode="r:gz") as bottle:
        member = bottle.getmember(f"libplacebo/7.349.0/lib/{PLACEBO_NEW}")
        if not member.isfile():
            raise RuntimeError("libplacebo bottle library must be a regular file")
        with bottle.extractfile(member) as dylib:
            return dylib.read()


def repair(runtime, arch):
    mpv = runtime / "libmpv.2.dylib"
    dependencies = subprocess.check_output(["otool", "-L", mpv], text=True)
    imports = subprocess.check_output(["nm", "-u", mpv], text=True)
    if f"@rpath/{PLACEBO_OLD}" not in dependencies or "_pl_log_create_349" not in imports:
        print(f"{arch} libmpv does not require the libplacebo ABI repair")
        return

    placebo = runtime / PLACEBO_NEW
    placebo.write_bytes(read_bottle(arch))
    changes = ["install_name_tool", "-id", f"@rpath/{PLACEBO_NEW}"]
    for formula, filename in BOTTLE_DEPS.items():
        if not (runtime / filename).is_file():
            raise RuntimeError(f"Missing bundled dependency: {filename}")
        changes.extend([
            "-change", f"@@HOMEBREW_PREFIX@@/opt/{formula}/lib/{filename}", f"@loader_path/{filename}",
        ])
    subprocess.run([*changes, placebo], check=True)
    subprocess.run(
        ["install_name_tool", "-change", f"@rpath/{PLACEBO_OLD}", f"@rpath/{PLACEBO_NEW}", mpv],
        check=True,
    )
    subprocess.run(["codesign", "--force", "--sign", "-", placebo, mpv], check=True)
    print(f"{arch} libmpv uses the bundled libplacebo 349 runtime")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runtime", type=Path)
    parser.add_argument("arch", choices=BOTTLE_SHA256)
    args = parser.parse_args()
    repair(args.runtime, args.arch)
