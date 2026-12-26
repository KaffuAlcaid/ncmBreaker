from __future__ import annotations

import json
import os
import re
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import quote
from urllib.request import Request, urlopen


def build_manifest(release: dict) -> dict:
    tag = release.get("tag_name") or ""
    if release.get("draft") or release.get("prerelease") or not re.fullmatch(r"v\d+\.\d+\.\d+", tag):
        raise ValueError("Update manifests require a stable vX.Y.Z release tag")
    assets = [
        {
            key: asset[key]
            for key in ("name", "state", "size", "browser_download_url")
            if key in asset
        }
        for asset in release.get("assets", [])
        if isinstance(asset, dict) and asset.get("state") == "uploaded" and asset.get("size", 0) > 0
    ]
    if not assets:
        raise ValueError("No uploaded release assets are available")
    return {
        "schema_version": 1,
        "tag_name": tag,
        "published_at": release.get("published_at") or "",
        "draft": False,
        "prerelease": False,
        "assets": assets,
    }


def main() -> None:
    repository = os.environ["GITHUB_REPOSITORY"]
    token = os.environ["GH_TOKEN"]
    tag = sys.argv[1]

    def api(path: str, data: dict | None = None, method: str | None = None, *, missing_ok: bool = False):
        request = Request(
            f"https://api.github.com/repos/{repository}{path}",
            data=None if data is None else json.dumps(data).encode("utf-8"),
            method=method,
            headers={
                "Authorization": f"Bearer {token}",
                "Accept": "application/vnd.github+json",
                "Content-Type": "application/json",
                "User-Agent": "NCM-Breaker-release",
            },
        )
        try:
            with urlopen(request, timeout=30) as response:
                return json.load(response)
        except HTTPError as error:
            if missing_ok and error.code == 404:
                return None
            raise RuntimeError(f"GitHub request failed: HTTP {error.code}") from None

    release = api(f"/releases/tags/{quote(tag, safe='')}")
    latest = api("/releases/latest")
    if release["id"] != latest["id"]:
        print("The target is not the latest stable release; update manifest unchanged.")
        return

    content = json.dumps(build_manifest(release), ensure_ascii=False, indent=2) + "\n"
    ref = api("/git/ref/heads/updates", missing_ok=True)
    head = ref["object"]["sha"] if ref else None
    tree_data = {"tree": [{"path": "latest.json", "mode": "100644", "type": "blob", "content": content}]}
    if head:
        tree_data["base_tree"] = api(f"/git/commits/{head}")["tree"]["sha"]
    tree = api("/git/trees", tree_data)
    if tree["sha"] != tree_data.get("base_tree"):
        commit = api(
            "/git/commits",
            {
                "message": f"Update manifest for {tag}",
                "tree": tree["sha"],
                "parents": [head] if head else [],
            },
        )
        if head:
            api("/git/refs/heads/updates", {"sha": commit["sha"], "force": False}, "PATCH")
        else:
            api("/git/refs", {"ref": "refs/heads/updates", "sha": commit["sha"]})
    print(f"Published updates/latest.json for {tag}")

    cache_key = os.environ.get("JSDMIRROR_API_KEY")
    if not cache_key:
        print("::notice::JSDMIRROR_API_KEY is not configured; CDN cache expiry controls manifest freshness.")
        return
    for host in ("cdn.jsdmirror.cn", "cdn.jsdmirror.com"):
        url = f"https://{host}/gh/{repository}@updates/latest.json"
        purge = Request(
            "https://cache.jsdmirror.com/api/v1/purge",
            data=json.dumps({"url": url, "method": "invalidate"}).encode("utf-8"),
            headers={"Content-Type": "application/json", "X-API-Key": cache_key},
        )
        try:
            with urlopen(purge, timeout=30) as response:
                result = json.load(response)
            if not isinstance(result, dict) or not result.get("success"):
                print(f"::warning::JSDMirror did not accept the cache refresh request for {host}.")
        except (URLError, OSError, ValueError):
            print(f"::warning::JSDMirror cache refresh failed for {host}; the manifest remains published.")


if __name__ == "__main__":
    main()
