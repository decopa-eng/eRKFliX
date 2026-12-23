#!/usr/bin/env python3
"""Ask the test server's API something as one of the test users. Passwords are never printed.

api.py [--as <user>] [--pick <Field,Field>] <path>

  --as     the user to sign in as (default: admin); a name from `user.py list`
  --pick   print only these fields of each item of a list answer ("Items"), one line per item
  <path>   an API path with its query; {userId} becomes the user's id

Only GET: changing the server goes through configure.py and user.py, so the setup stays
repeatable. Examples:

  api.py --as tester --pick Name,CanDownload '/Users/{userId}/Items?Recursive=true&IncludeItemTypes=MusicVideo&Fields=CanDownload'
  api.py '/Library/VirtualFolders'
"""
import hashlib
import json
import sys

import jf
from jf import CREDS, call


def credentials(name):
    for key, value in CREDS.items():
        if key.endswith("_USER") and value == name:
            return value, CREDS.get(key[: -len("_USER")] + "_PASS", "")
    sys.exit(f"no user {name} in {jf.CREDS_PATH}: see `user.py list`")


def main():
    args = sys.argv[1:]
    user, pick = CREDS["JF_ADMIN_USER"], None
    while args and args[0].startswith("--"):
        flag = args.pop(0)
        if flag not in ("--as", "--pick") or not args:
            sys.exit(__doc__)
        if flag == "--as":
            user = args.pop(0)
        else:
            pick = args.pop(0).split(",")
    if len(args) != 1:
        sys.exit(__doc__)
    path = args[0]

    name, password = credentials(user)
    # A DeviceId of its own per user: signing in again with the DeviceId of another client
    # (an emulator, configure.py) would end that client's session. A digest, not the name: a
    # header is Latin-1, and a user name need not be.
    device = hashlib.sha1(name.encode("utf-8")).hexdigest()[:12]
    jf.AUTH = jf.AUTH.replace('DeviceId="ephyra-test-setup"', f'DeviceId="ephyra-test-api-{device}"')
    login = call("POST", "/Users/AuthenticateByName", {"Username": name, "Pw": password})
    jf.token = login["AccessToken"]

    answer = call("GET", path.replace("{userId}", login["User"]["Id"]))
    if pick and isinstance(answer, dict) and "Items" in answer:
        for item in answer["Items"]:
            print("\t".join(str(item.get(field)) for field in pick))
    else:
        print(json.dumps(answer, indent=2))


if __name__ == "__main__":
    main()
