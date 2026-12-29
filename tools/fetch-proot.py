#!/usr/bin/env python3
"""Downloads proot (GPL-2.0) and its libraries from the official Termux repository into jniLibs."""
import hashlib, io, lzma, os, shutil, subprocess, tarfile, tempfile, urllib.request

BASE = "https://packages.termux.dev/apt/termux-main/"
ABIS = {"arm64-v8a": "aarch64", "armeabi-v7a": "arm", "x86_64": "x86_64"}
USR = "data/data/com.termux/files/usr/"

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "TermuxX-build"})
    return urllib.request.urlopen(req, timeout=120).read()

def index(arch):
    out = {}
    for block in get(BASE + f"dists/stable/main/binary-{arch}/Packages").decode().split("\n\n"):
        f = dict(l.split(": ", 1) for l in block.splitlines() if ": " in l and not l.startswith(" "))
        if "Package" in f:
            out[f["Package"]] = f
    return out

def members(deb):
    assert deb[:8] == b"!<arch>\n"
    i = 8
    while i + 60 <= len(deb):
        name = deb[i:i + 16].decode().strip().rstrip("/")
        size = int(deb[i + 48:i + 58])
        yield name, deb[i + 60:i + 60 + size]
        i += 60 + size + (size % 2)

for abi, arch in ABIS.items():
    pk = index(arch)
    todo, done = ["proot"], set()
    work = tempfile.mkdtemp()
    while todo:
        name = todo.pop()
        if name in done:
            continue
        done.add(name)
        meta = pk[name]
        deb = get(BASE + meta["Filename"])
        assert hashlib.sha256(deb).hexdigest() == meta["SHA256"], name
        for m, data in members(deb):
            if m.startswith("data.tar"):
                tarfile.open(fileobj=io.BytesIO(data)).extractall(work)
        for dep in meta.get("Depends", "").split(","):
            dep = dep.split("|")[0].split("(")[0].strip()
            if dep:
                todo.append(dep)
        print(abi, name, meta["Version"])
    out = f"app/src/main/jniLibs/{abi}"
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    u = os.path.join(work, USR)
    shutil.copy(u + "bin/proot", f"{out}/libproot.so")
    shutil.copy(u + "libexec/proot/loader", f"{out}/libproot-loader.so")
    if os.path.exists(u + "libexec/proot/loader32"):
        shutil.copy(u + "libexec/proot/loader32", f"{out}/libproot-loader32.so")
    needed = subprocess.check_output(["patchelf", "--print-needed", f"{out}/libproot.so"], text=True).split()
    for lib in needed:
        src = os.path.realpath(u + "lib/" + lib)
        if not os.path.exists(src):
            continue  # provided by Android itself
        new = lib.split(".so")[0] + ".so"  # Android only packages names ending in .so
        shutil.copy(src, f"{out}/{new}")
        if new != lib:
            subprocess.check_call(["patchelf", "--replace-needed", lib, new, f"{out}/libproot.so"])
    subprocess.check_call(["patchelf", "--set-rpath", "$ORIGIN", f"{out}/libproot.so"])
    print(abi, sorted(os.listdir(out)))
