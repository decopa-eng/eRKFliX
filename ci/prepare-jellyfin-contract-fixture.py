"""Prepare a disposable, loopback-only copy of the pinned upstream test server setup."""
import os
from pathlib import Path
import sys

assert os.environ.get("CI") == "true"
root = Path(sys.argv[1]).resolve()
assert root.is_relative_to(Path.cwd().resolve())
setup = root / "setup.sh"
configure = root / "configure.py"
s = setup.read_text()
# Only the two fixture sections needed by ContractLibrary: basic movies/series and long items.
meta = s.index("# --- real titles, test-pattern video:")
long_items = s.index("# --- long items:", meta)
extra = s.index("# --- HDR10 and an audio track", long_items)
container = s.index("# --- container ", extra)
s = s[:meta] + s[long_items:extra] + s[container:]
old = 'docker run -d --name "$NAME" --restart unless-stopped -p "$PORT:8096"'
assert s.count(old) == 1
s = s.replace(old, 'docker run -d --name "$NAME" -p "127.0.0.1:$PORT:8096"')
assert '127.0.0.1:$PORT:8096' in s
setup.write_text(s)

s = configure.read_text()
# No metadata-provider libraries, bulk catalog, home video or music fixtures.
removed = ("Real Movies", "Real Shows", "Big Movies", "Home Videos", "Music Videos")
lines = s.splitlines(keepends=True)
for name in removed:
    matches = [line for line in lines if f'add_library(existing, "{name}",' in line]
    assert len(matches) == 1, name
    lines.remove(matches[0])
s = "".join(lines)
assert 'add_library(existing, "Movies",' in s and 'add_library(existing, "Shows",' in s
assert '"EnableAutomaticPortMapping": False' in s
configure.write_text(s)
print("Prepared only synthetic Movies/Shows and long items; loopback host port; no remote metadata libraries.")
