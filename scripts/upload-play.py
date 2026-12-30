#!/usr/bin/env python3
"""Uploads a signed app bundle to one of Google Play's testing tracks.

Usage: PLAY_SERVICE_ACCOUNT_JSON=<key file contents> upload-play.py <bundle.aab> <version code> <internal|closed|open> <completed|draft>
Set RELEASE_NOTES to show testers what changed (US English, at most 500 characters).

Nothing changes on Play until the last step (commit), so a failure part way leaves Play as it was.
Production is never touched: promote a tested release by hand in Play Console.
"""
import json
import os
import sys
from urllib.parse import quote

from google.auth.transport.requests import AuthorizedSession
from google.oauth2 import service_account

PACKAGE = "dev.harkirat.hindsight"
# Closed testing uses our own track, so this must match its name in Play Console. The API still calls open testing beta.
TRACKS = {"internal": "internal", "closed": "Closed test", "open": "beta"}
STATUSES = ("completed", "draft")
ROOT = os.environ.get("PLAY_API_ROOT", "https://androidpublisher.googleapis.com")  # Overridden by tests.
APP = f"androidpublisher/v3/applications/{PACKAGE}/edits"
TIMEOUT_SECONDS = 300


def call(session, method, path, **kwargs):
    response = session.request(method, f"{ROOT}/{path}", timeout=TIMEOUT_SECONDS, **kwargs)
    if not response.ok:
        raise SystemExit(f"Google Play refused {method} {path} ({response.status_code}):\n{response.text}")
    return response.json() if response.content else {}


def upload(session, bundle_path, version_code, testing, status, notes=""):
    track = TRACKS[testing]
    edit = call(session, "POST", APP, json={})["id"]
    try:
        with open(bundle_path, "rb") as bundle:
            uploaded = call(
                session, "POST", f"upload/{APP}/{edit}/bundles", params={"uploadType": "media"},
                headers={"Content-Type": "application/octet-stream"}, data=bundle,
            )["versionCode"]
        if uploaded != version_code:
            raise SystemExit(f"The bundle has version code {uploaded}, expected {version_code}.")
        release = {"status": status, "versionCodes": [str(uploaded)]}
        if notes:
            release["releaseNotes"] = [{"language": "en-US", "text": notes}]
        call(session, "PUT", f"{APP}/{edit}/tracks/{quote(track)}", json={"track": track, "releases": [release]})
        call(session, "POST", f"{APP}/{edit}:commit")
    except BaseException:
        session.request("DELETE", f"{ROOT}/{APP}/{edit}", timeout=TIMEOUT_SECONDS)
        raise
    print(f"Version code {uploaded} is in {testing} testing ({status}).")


def main():
    if len(sys.argv) != 5 or sys.argv[3] not in TRACKS or sys.argv[4] not in STATUSES:
        raise SystemExit(__doc__)
    bundle_path, version_code, testing, status = sys.argv[1:]
    credentials = service_account.Credentials.from_service_account_info(
        json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]),
        scopes=["https://www.googleapis.com/auth/androidpublisher"],
    )
    notes = os.environ.get("RELEASE_NOTES", "").strip()
    upload(AuthorizedSession(credentials), bundle_path, int(version_code), testing, status, notes)


if __name__ == "__main__":
    main()
