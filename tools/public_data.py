import json
import re
import subprocess
import tempfile
from pathlib import Path


def check(condition, message):
    if not condition:
        raise ValueError(message)


def fetch(url):
    return subprocess.run(
        ["curl", "--fail", "--silent", "--show-error", "--max-time", "40", url],
        check=True, stdout=subprocess.PIPE,
    ).stdout


def write_json(path, data):
    text = json.dumps(data, ensure_ascii=False, indent=2)
    # Keep lists of week numbers on one line within the indented document.
    text = re.sub(r'("weeks": )\[\n((?: *[0-9]+,?\n)+) *\]',
                  lambda m: m[1] + "[" + " ".join(m[2].split()) + "]", text)
    payload = (text + "\n").encode("utf-8")
    if path.exists() and path.read_bytes() == payload:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    stream = tempfile.NamedTemporaryFile(dir=path.parent, delete=False)
    temp = Path(stream.name)
    try:
        with stream:
            stream.write(payload)
        temp.chmod(0o644)
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)
