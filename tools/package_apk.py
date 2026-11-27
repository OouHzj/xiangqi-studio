#!/usr/bin/env python3
"""把 aapt2 产出的 base.apk、d8 产出的 classes*.dex、assets/ 与可选 lib/ 合成未签名 APK。

用法:
  python package_apk.py <base.apk> <dex-dir> <assets-dir> <out.apk> [lib-dir]

- dex-dir 下所有 classes*.dex 都会被加入（通常只有 classes.dex）。
- assets-dir 递归加入，arcname 前缀 assets/。
- lib-dir 递归加入，arcname 前缀 lib/（用于 libpikafish.so）。
- assets 中的 pikafish-armv8 / *.nnue / *.so 采用 STORED，避免启动时解压大文件。
"""
import os
import sys
import zipfile


def add(z, name, data, stored=False):
    zi = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
    zi.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
    zi.external_attr = (0o644 << 16)
    z.writestr(zi, data)


def main():
    if len(sys.argv) < 5:
        print(__doc__)
        return 2
    base, dex_dir, assets_dir, out = sys.argv[1:5]
    lib_dir = sys.argv[5] if len(sys.argv) > 5 else None

    seen = set()
    if os.path.exists(out):
        os.chmod(out, 0o644)
        os.remove(out)

    with zipfile.ZipFile(base) as src, zipfile.ZipFile(out, "w") as z:
        for item in src.infolist():
            add(z, item.filename, src.read(item.filename),
                stored=(item.compress_type == zipfile.ZIP_STORED))
            seen.add(item.filename)

        dex_files = sorted(
            f for f in os.listdir(dex_dir) if f.startswith("classes") and f.endswith(".dex")
        )
        if not dex_files:
            raise SystemExit("no classes*.dex in " + dex_dir)
        for f in dex_files:
            with open(os.path.join(dex_dir, f), "rb") as fh:
                add(z, f, fh.read())
            seen.add(f)

        n_assets = 0
        for root, _, files in os.walk(assets_dir):
            for f in sorted(files):
                p = os.path.join(root, f)
                rel = os.path.relpath(p, assets_dir).replace("\\", "/")
                arc = "assets/" + rel
                if arc in seen:
                    continue
                big = rel.endswith(("armv8", "armv8-dotprod", ".nnue", ".so"))
                with open(p, "rb") as fh:
                    add(z, arc, fh.read(), stored=big)
                seen.add(arc)
                n_assets += 1

        n_libs = 0
        if lib_dir and os.path.isdir(lib_dir):
            for root, _, files in os.walk(lib_dir):
                for f in sorted(files):
                    p = os.path.join(root, f)
                    rel = os.path.relpath(p, lib_dir).replace("\\", "/")
                    arc = "lib/" + rel
                    if arc in seen:
                        continue
                    with open(p, "rb") as fh:
                        add(z, arc, fh.read(), stored=True)
                    seen.add(arc)
                    n_libs += 1

    print("apk: %s" % out)
    print("assets: %d, libs: %d, entries: %d, bytes: %d"
          % (n_assets, n_libs, len(seen), os.path.getsize(out)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
