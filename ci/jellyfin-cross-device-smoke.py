"""Two independent synthetic device sessions on the disposable loopback Jellyfin server.
This verifies server-side user-data semantics, not the Android client sync scheduler.
"""
import json
import os
import time
import urllib.parse
import urllib.request

assert os.environ.get("CI") == "true"
BASE = "http://127.0.0.1:8096"

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())

class Client:
    def __init__(self, username, device):
        self.device = device
        self.token = None
        result = self.request("POST", "/Users/AuthenticateByName", {"Username": username, "Pw": ""})
        self.token = result["AccessToken"]
        self.uid = result["User"]["Id"]
        assert result["User"]["Name"] == username
        assert result["User"]["Policy"]["IsAdministrator"] is False
        assert result["SessionInfo"]["DeviceId"] == device
        assert self.token and self.uid

    def request(self, method, path, body=None):
        assert path.startswith("/") and not path.startswith("//")
        auth = f'MediaBrowser Client="eRKVISION synthetic sync probe", Device="CI", DeviceId="{self.device}", Version="1"'
        if self.token:
            auth += f', Token="{self.token}"'
        headers = {"Authorization": auth, "Accept": "application/json"}
        data = None
        if body is not None:
            data = json.dumps(body).encode()
            headers["Content-Type"] = "application/json"
        with opener.open(urllib.request.Request(BASE + path, method=method, data=data, headers=headers), timeout=15) as response:
            raw = response.read()
        return json.loads(raw) if raw else None

    def catalog(self):
        query = urllib.parse.urlencode({"userId": self.uid, "recursive": "true",
                                       "includeItemTypes": "Movie", "searchTerm": "Long Movie"})
        items = self.request("GET", "/Items?" + query)["Items"]
        matches = [item for item in items if item["Name"] == "Long Movie (2016)"]
        assert len(matches) == 1
        return matches[0]

    def state(self, item):
        query = urllib.parse.urlencode({"userId": self.uid, "ids": item, "enableUserData": "true"})
        items = self.request("GET", "/Items?" + query)["Items"]
        assert len(items) == 1 and items[0]["Id"] == item
        data = items[0]["UserData"]
        return (data["PlaybackPositionTicks"], data["IsFavorite"], data["Played"])

    def write(self, item, **changes):
        query = urllib.parse.urlencode({"userId": self.uid})
        self.request("POST", "/UserItems/" + item + "/UserData?" + query, changes)

def await_state(client, item, expected):
    for _ in range(15):
        if client.state(item) == expected:
            return
        time.sleep(1)
    raise AssertionError("Expected user-data state not observed on " + client.device)

def run():
    phone = Client("contract", "erkvision-sync-phone-ci")
    tv = Client("contract", "erkvision-sync-tv-ci")
    other = Client("sync-isolated", "erkvision-sync-other-ci")
    assert phone.uid == tv.uid and phone.uid != other.uid
    assert len({phone.token, tv.token, other.token}) == 3
    movie = phone.catalog()
    item = movie["Id"]
    assert movie["RunTimeTicks"] > 2_400_000_000
    assert tv.catalog()["Id"] == other.catalog()["Id"] == item
    for client in (phone, tv, other):
        await_state(client, item, (0, False, False))
    # Same fields and endpoints as JellyfinUserDataSync; no direct DB writes.
    phone.write(item, PlaybackPositionTicks=1_200_000_000, IsFavorite=True, Played=False)
    await_state(tv, item, (1_200_000_000, True, False))
    await_state(other, item, (0, False, False))
    print("PASS phone session -> TV session resume and favorite; separate user unchanged", flush=True)
    tv.write(item, PlaybackPositionTicks=1_800_000_000, IsFavorite=True, Played=False)
    await_state(phone, item, (1_800_000_000, True, False))
    phone.write(item, IsFavorite=False)
    await_state(tv, item, (1_800_000_000, False, False))
    await_state(other, item, (0, False, False))
    print("PASS TV session -> phone session resume; favorite-only update preserves progress", flush=True)
    other.write(item, PlaybackPositionTicks=600_000_000, IsFavorite=True, Played=False)
    await_state(other, item, (600_000_000, True, False))
    await_state(phone, item, (1_800_000_000, False, False))
    await_state(tv, item, (1_800_000_000, False, False))
    tv.write(item, PlaybackPositionTicks=0, Played=True, IsFavorite=False)
    await_state(phone, item, (0, False, True))
    await_state(other, item, (600_000_000, True, False))
    print("PASS independent second user and watched-state propagation", flush=True)
    # A new phone-side login checks server persistence across client recreation.
    restarted = Client("contract", "erkvision-sync-phone-restarted-ci")
    assert restarted.uid == phone.uid and restarted.token != tv.token
    await_state(restarted, item, (0, False, True))
    print("PASS same user state after independent new session", flush=True)

if __name__ == "__main__":
    run()
