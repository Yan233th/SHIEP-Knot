import json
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
    payload = (json.dumps(data, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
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
