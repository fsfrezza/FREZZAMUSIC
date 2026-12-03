"""Publish the public rankings snapshot to an existing Google Drive JSON file."""
import json
import os
import re
import time
from urllib.request import urlopen

from google.auth.transport.requests import AuthorizedSession
from google.oauth2.service_account import Credentials

URL = "https://frezzamusic-global-rankings.fondfield256.chatgpt.site/api/rankings"


def main():
    file_id = os.environ["FREZZAMUSIC_RANKINGS_DRIVE_ID"]
    if not re.fullmatch(r"[A-Za-z0-9_-]{20,100}", file_id):
        raise ValueError("Invalid Drive file ID")
    with urlopen(URL, timeout=20) as response:
        data = json.loads(response.read(512_001))
    if not all(scope in data["scopes"] for scope in ("general", "solasias", "thefrezza")):
        raise ValueError("Ranking snapshot is incomplete")
    data["generatedAtMs"] = time.time_ns() // 1_000_000
    credentials = Credentials.from_service_account_info(
        json.loads(os.environ["FREZZAMUSIC_RANKINGS_DRIVE_CREDENTIALS"]),
        scopes=["https://www.googleapis.com/auth/drive"],
    )
    with AuthorizedSession(credentials) as session:
        response = session.patch(
            f"https://www.googleapis.com/upload/drive/v3/files/{file_id}",
            params={"uploadType": "media", "supportsAllDrives": "true"},
            json=data,
            timeout=30,
        )
        response.raise_for_status()


if __name__ == "__main__":
    main()
