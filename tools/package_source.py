#!/usr/bin/env python3
"""Package portable project sources using the repository's ignore rules."""
import hashlib
import json
import subprocess
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def main():
    listing = subprocess.check_output(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z"], cwd=ROOT
    )
    names = sorted(set(name.decode() for name in listing.split(b"\0") if name))
    output = ROOT / "docs/glow-links-source.zip"
    count = 0
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        for name in names:
            path = ROOT / name
            if path.is_file() and not path.is_symlink() and path != output and name != "docs/source-package.json":
                archive.write(path, "pico-glow-links/" + name)
                count += 1
    receipt = {"file": str(output.relative_to(ROOT)), "files": count,
               "sha256": hashlib.sha256(output.read_bytes()).hexdigest(),
               "scope": "Project source, authored runtime bundle, design and documentation; local tooling and ignored evidence excluded"}
    (ROOT / "docs/source-package.json").write_text(json.dumps(receipt, indent=2) + "\n")
    print(json.dumps(receipt))


if __name__ == "__main__":
    main()
