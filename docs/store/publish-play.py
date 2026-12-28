#!/usr/bin/env python3
# /// script
# requires-python = ">=3.10"
# dependencies = [
#   "google-api-python-client>=2.140.0",
#   "google-auth>=2.30.0",
# ]
# ///
"""
Bulk-upload localized Google Play Store listings, feature graphics, phone screenshots,
and release notes for Agent Mesh across all 12 locales using the Google Play Android
Publisher API v3.

Single sources of truth:
  - docs/store/translations/play_store_listings.json
  - docs/store/out/<locale>/<locale>-feature-graphic.png
  - docs/store/out/<locale>/<locale>-phone-01..08.png
  - docs/store/out/icon-512.png (only when --icon is passed)

Credentials lookup order (all gitignored):
  1. --credentials /path/to/key.json
  2. GOOGLE_PLAY_SERVICE_ACCOUNT_FILE environment variable
  3. play-service-account.json (repository root)
  4. docs/store/play-service-account.json

Quick examples:
  uv run docs/store/publish-play.py --dry-run
  uv run docs/store/publish-play.py --feature-graphics --screenshots
  uv run docs/store/publish-play.py --listings --feature-graphics --screenshots
  uv run docs/store/publish-play.py --release-notes --track production
  uv run docs/store/publish-play.py --print-release-notes-xml
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys
from pathlib import Path
from typing import Any

STORE_DIR = Path(__file__).resolve().parent
REPO_ROOT = STORE_DIR.parents[1]
LISTINGS_JSON = STORE_DIR / "translations" / "play_store_listings.json"
OUT_DIR = STORE_DIR / "out"
DEFAULT_PACKAGE_NAME = "com.webjected.agentmesh"
DEFAULT_KEY_CANDIDATES = (
    REPO_ROOT / "play-service-account.json",
    STORE_DIR / "play-service-account.json",
)
PUBLISHER_SCOPE = "https://www.googleapis.com/auth/androidpublisher"

LOCALES = [
    "en-US",
    "es-419",
    "pt-BR",
    "de-DE",
    "fr-FR",
    "it-IT",
    "ja-JP",
    "ko-KR",
    "zh-CN",
    "ru-RU",
    "id",
    "hi-IN",
]

LIMITS = {
    "title": 30,
    "short_description": 80,
    "full_description": 4000,
    "release_notes": 500,
}


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def load_and_validate_listings(locales: list[str]) -> dict[str, dict[str, str]]:
    if not LISTINGS_JSON.is_file():
        raise SystemExit(f"ERROR: Listings JSON not found: {LISTINGS_JSON}")
    data = json.loads(LISTINGS_JSON.read_text(encoding="utf-8"))
    errors: list[str] = []
    for loc in locales:
        entry = data.get(loc)
        if not isinstance(entry, dict):
            errors.append(f"Missing locale '{loc}' in {LISTINGS_JSON.name}")
            continue
        for field, max_len in LIMITS.items():
            val = entry.get(field, "")
            if not isinstance(val, str) or not val.strip():
                errors.append(f"{loc}.{field}: empty or missing")
            elif len(val) > max_len:
                errors.append(f"{loc}.{field}: {len(val)} chars exceeds limit of {max_len}")
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        raise SystemExit(1)
    return data


def feature_graphic_path(locale: str) -> Path:
    return OUT_DIR / locale / f"{locale}-feature-graphic.png"


def screenshot_paths(locale: str) -> list[Path]:
    locale_dir = OUT_DIR / locale
    if not locale_dir.is_dir():
        return []
    return sorted(locale_dir.glob(f"{locale}-phone-*.png"))


def validate_local_assets(
    locales: list[str],
    do_feature: bool,
    do_screenshots: bool,
    do_icon: bool,
) -> None:
    missing: list[str] = []
    for loc in locales:
        if do_feature:
            fg = feature_graphic_path(loc)
            if not fg.is_file():
                missing.append(str(fg.relative_to(REPO_ROOT)))
        if do_screenshots:
            shots = screenshot_paths(loc)
            if not shots:
                missing.append(f"docs/store/out/{loc}/{loc}-phone-*.png")
            elif len(shots) > 8:
                raise SystemExit(
                    f"ERROR: {loc} has {len(shots)} phone screenshots (Google Play max is 8)."
                )
    if do_icon:
        icon = OUT_DIR / "icon-512.png"
        if not icon.is_file():
            missing.append(str(icon.relative_to(REPO_ROOT)))
    if missing:
        print("ERROR: Missing store asset files (run ./docs/store/render.sh first):", file=sys.stderr)
        for item in missing:
            print(f"  - {item}", file=sys.stderr)
        raise SystemExit(1)


def print_release_notes_xml(data: dict[str, dict[str, str]], locales: list[str]) -> None:
    for loc in locales:
        notes = data[loc]["release_notes"].strip()
        print(f"<{loc}>")
        print(notes)
        print(f"</{loc}>")


def resolve_service_account_info(cli_credentials: str | None) -> tuple[dict[str, Any], str]:
    """Loads service account JSON dict without ever printing secret fields."""
    file_spec = (cli_credentials or os.environ.get("GOOGLE_PLAY_SERVICE_ACCOUNT_FILE", "")).strip()
    if file_spec:
        path = Path(file_spec).expanduser()
        if not path.is_absolute():
            path = (REPO_ROOT / path).resolve()
        if not path.is_file():
            raise SystemExit(f"ERROR: Service account key file not found: {path}")
    else:
        candidates = [
            *DEFAULT_KEY_CANDIDATES,
            *sorted(REPO_ROOT.glob("agent-mesh-*.json")),
        ]
        path = next((p for p in candidates if p.is_file()), None)
        if path is None:
            hint = ", ".join(str(p.relative_to(REPO_ROOT)) for p in DEFAULT_KEY_CANDIDATES)
            raise SystemExit(
                "ERROR: No Google Play service account JSON key found.\n"
                f"Save your downloaded key as {hint} or agent-mesh-*.json (gitignored), "
                "or pass --credentials /path/to/key.json."
            )

    try:
        info = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        raise SystemExit(f"ERROR: Could not parse service account JSON file ({exc.__class__.__name__}).")

    if not isinstance(info, dict) or info.get("type") != "service_account" or not info.get("private_key"):
        raise SystemExit(
            "ERROR: Credentials JSON does not look like a Google Cloud service account key "
            "(expected type='service_account' and a private_key)."
        )
    return info, str(path.relative_to(REPO_ROOT)) if path.is_relative_to(REPO_ROOT) else str(path)


def build_play_service(service_account_info: dict[str, Any]):
    try:
        from google.oauth2 import service_account
        from googleapiclient.discovery import build
    except ImportError as exc:
        raise SystemExit(
            "ERROR: Missing Google API Python libraries.\n"
            "Run via uv (recommended, zero setup):\n"
            "  uv run docs/store/publish-play.py --dry-run\n"
            "Or install into a local venv:\n"
            "  python3 -m venv docs/store/.venv && docs/store/.venv/bin/pip install -r docs/store/requirements.txt\n"
            f"(Original import error: {exc})"
        )

    creds = service_account.Credentials.from_service_account_info(
        service_account_info,
        scopes=[PUBLISHER_SCOPE],
    )
    return build("androidpublisher", "v3", credentials=creds, cache_discovery=False)


def sync_listings(
    service: Any,
    package_name: str,
    edit_id: str,
    data: dict[str, dict[str, str]],
    locales: list[str],
    dry_run: bool,
    force: bool,
) -> int:
    from googleapiclient.errors import HttpError

    changed = 0
    print("\n[Listings — title / short / full description]")
    for loc in locales:
        entry = data[loc]
        desired = {
            "language": loc,
            "title": entry["title"],
            "shortDescription": entry["short_description"],
            "fullDescription": entry["full_description"],
        }
        remote = None
        try:
            remote = (
                service.edits()
                .listings()
                .get(packageName=package_name, editId=edit_id, language=loc)
                .execute()
            )
        except HttpError as err:
            if err.resp.status != 404:
                raise

        same = (
            remote is not None
            and remote.get("title") == desired["title"]
            and remote.get("shortDescription") == desired["shortDescription"]
            and remote.get("fullDescription") == desired["fullDescription"]
        )
        if same and not force:
            print(f"  {loc:<6} unchanged")
            continue

        changed += 1
        action = "would update" if dry_run else "updated"
        if not dry_run:
            body = dict(desired)
            if remote and remote.get("video"):
                body["video"] = remote["video"]
            service.edits().listings().update(
                packageName=package_name,
                editId=edit_id,
                language=loc,
                body=body,
            ).execute()
        print(f"  {loc:<6} {action}")
    return changed


def sync_images_for_type(
    service: Any,
    package_name: str,
    edit_id: str,
    locale: str,
    image_type: str,
    local_files: list[Path],
    dry_run: bool,
    force: bool,
) -> bool:
    from googleapiclient.http import MediaFileUpload

    remote_resp = (
        service.edits()
        .images()
        .list(
            packageName=package_name,
            editId=edit_id,
            language=locale,
            imageType=image_type,
        )
        .execute()
    )
    remote_hashes = [img.get("sha256", "").lower() for img in remote_resp.get("images", [])]
    local_hashes = [sha256_file(p).lower() for p in local_files]

    if not force and remote_hashes == local_hashes:
        print(f"  {locale:<6} unchanged ({len(local_files)} file{'s' if len(local_files) != 1 else ''})")
        return False

    if dry_run:
        print(
            f"  {locale:<6} would upload {len(local_files)} file{'s' if len(local_files) != 1 else ''} "
            f"(remote had {len(remote_hashes)})"
        )
        return True

    if remote_hashes:
        service.edits().images().deleteall(
            packageName=package_name,
            editId=edit_id,
            language=locale,
            imageType=image_type,
        ).execute()

    for idx, img_path in enumerate(local_files, start=1):
        media = MediaFileUpload(str(img_path), mimetype="image/png")
        service.edits().images().upload(
            packageName=package_name,
            editId=edit_id,
            language=locale,
            imageType=image_type,
            media_body=media,
        ).execute()
        if len(local_files) > 1:
            print(f"  {locale:<6} uploaded {idx}/{len(local_files)}: {img_path.name}")

    if len(local_files) == 1:
        print(f"  {locale:<6} uploaded {local_files[0].name}")
    return True


def sync_release_notes(
    service: Any,
    package_name: str,
    edit_id: str,
    data: dict[str, dict[str, str]],
    locales: list[str],
    track: str,
    target_version_code: int | None,
    dry_run: bool,
    force: bool,
) -> int:
    print(f"\n[Release Notes — track '{track}']")
    track_resp = (
        service.edits()
        .tracks()
        .get(packageName=package_name, editId=edit_id, track=track)
        .execute()
    )
    releases = track_resp.get("releases", [])
    if not releases:
        raise SystemExit(
            f"ERROR: Track '{track}' has no releases yet. Upload an AAB to '{track}' first, "
            "or use --print-release-notes-xml to paste into Play Console."
        )

    target_release = None
    if target_version_code is not None:
        vc_str = str(target_version_code)
        for rel in releases:
            if vc_str in [str(c) for c in rel.get("versionCodes", [])]:
                target_release = rel
                break
        if target_release is None:
            raise SystemExit(
                f"ERROR: Version code {target_version_code} not found on track '{track}'."
            )
    else:
        # Prefer a draft/inProgress release if present, otherwise pick the highest versionCode release.
        draft_or_active = [
            r for r in releases if r.get("status") in ("draft", "inProgress", "completed")
        ] or releases
        target_release = max(
            draft_or_active,
            key=lambda r: max((int(c) for c in r.get("versionCodes", []) if str(c).isdigit()), default=0),
        )

    existing_notes = {
        rn.get("language"): rn.get("text", "")
        for rn in target_release.get("releaseNotes", [])
        if rn.get("language")
    }
    updated_notes = dict(existing_notes)
    changed_locales: list[str] = []
    for loc in locales:
        desired_text = data[loc]["release_notes"].strip()
        if force or existing_notes.get(loc, "").strip() != desired_text:
            updated_notes[loc] = desired_text
            changed_locales.append(loc)

    vcs = target_release.get("versionCodes", [])
    status = target_release.get("status", "unknown")
    if not changed_locales:
        print(f"  track={track} status={status} versionCodes={vcs}: all {len(locales)} locales unchanged")
        return 0

    if dry_run:
        print(
            f"  track={track} status={status} versionCodes={vcs}: "
            f"would update {len(changed_locales)} locale(s): {', '.join(changed_locales)}"
        )
        return len(changed_locales)

    target_release["releaseNotes"] = [
        {"language": loc, "text": text} for loc, text in updated_notes.items()
    ]
    service.edits().tracks().update(
        packageName=package_name,
        editId=edit_id,
        track=track,
        body={"track": track, "releases": releases},
    ).execute()
    print(
        f"  track={track} status={status} versionCodes={vcs}: "
        f"updated {len(changed_locales)} locale(s): {', '.join(changed_locales)}"
    )
    return len(changed_locales)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Bulk-upload localized Play Store listings, graphics, screenshots, and release notes."
    )
    parser.add_argument(
        "--listings",
        action="store_true",
        help="Upload localized titles, short descriptions, and full descriptions.",
    )
    parser.add_argument(
        "--feature-graphics",
        action="store_true",
        help="Upload localized 1024x500 feature graphics (SHA-256 diffed).",
    )
    parser.add_argument(
        "--screenshots",
        action="store_true",
        help="Upload localized phone screenshots in order (SHA-256 diffed).",
    )
    parser.add_argument(
        "--icon",
        action="store_true",
        help="Also upload 512x512 app icon (en-US, SHA-256 diffed).",
    )
    parser.add_argument(
        "--release-notes",
        action="store_true",
        help="Update localized release notes on an existing release in --track.",
    )
    parser.add_argument(
        "--track",
        default="production",
        help="Play Console track for --release-notes (default: production; e.g. internal, alpha, beta, production).",
    )
    parser.add_argument(
        "--version-code",
        type=int,
        default=None,
        help="Specific versionCode on --track for --release-notes (defaults to latest release on that track).",
    )
    parser.add_argument(
        "--print-release-notes-xml",
        action="store_true",
        help="Print all localized release notes in Play Console <locale> XML format and exit (offline).",
    )
    parser.add_argument(
        "--locales",
        default="",
        help="Comma-separated subset of locales (default: all 12).",
    )
    parser.add_argument(
        "--package-name",
        default="",
        help=f"Override package name (default: GOOGLE_PLAY_PACKAGE_NAME or {DEFAULT_PACKAGE_NAME}).",
    )
    parser.add_argument(
        "--credentials",
        default="",
        help="Override path to Google Cloud service account JSON key.",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Check remote vs local diff and validate without committing any changes.",
    )
    parser.add_argument(
        "--local-only",
        action="store_true",
        help="With --dry-run, validate local JSON & PNG assets only without calling Google Play API.",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="Re-upload even when remote text or SHA-256 already matches local files.",
    )
    parser.add_argument(
        "--changes-not-sent-for-review",
        action="store_true",
        help="Commit edit with changesNotSentForReview=true (useful for draft/rejected edits).",
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()

    if args.locales.strip():
        locales = [part.strip() for part in args.locales.split(",") if part.strip()]
        invalid = [loc for loc in locales if loc not in LOCALES]
        if invalid:
            raise SystemExit(
                f"ERROR: Unknown locale(s): {', '.join(invalid)}. Valid: {', '.join(LOCALES)}"
            )
    else:
        locales = list(LOCALES)

    data = load_and_validate_listings(locales)

    if args.print_release_notes_xml:
        print_release_notes_xml(data, locales)
        return 0

    # Default scope when no specific artifact flag is passed: listings + feature graphics + screenshots.
    any_explicit = (
        args.listings
        or args.feature_graphics
        or args.screenshots
        or args.icon
        or args.release_notes
    )
    do_listings = args.listings or not any_explicit
    do_feature = args.feature_graphics or not any_explicit
    do_screenshots = args.screenshots or not any_explicit
    do_icon = args.icon
    do_release_notes = args.release_notes

    validate_local_assets(locales, do_feature, do_screenshots, do_icon)

    if args.local_only:
        scope = [
            name
            for name, active in [
                ("listings", do_listings),
                ("feature-graphics", do_feature),
                ("screenshots", do_screenshots),
                ("icon", do_icon),
                ("release-notes", do_release_notes),
            ]
            if active
        ]
        print(f"OK (local-only): validated {len(locales)} locales for {', '.join(scope)}.")
        return 0

    package_name = (
        args.package_name.strip()
        or os.environ.get("GOOGLE_PLAY_PACKAGE_NAME", "").strip()
        or DEFAULT_PACKAGE_NAME
    )
    sa_info, source_desc = resolve_service_account_info(args.credentials.strip() or None)
    client_email = sa_info.get("client_email", "(unknown)")
    print(f"Package:     {package_name}")
    print(f"Account:     {client_email} ({source_desc})")
    print(f"Locales:     {len(locales)} ({', '.join(locales)})")
    print(f"Mode:        {'DRY RUN (no commit)' if args.dry_run else 'LIVE COMMIT'}")

    service = build_play_service(sa_info)
    from googleapiclient.errors import HttpError

    edit = service.edits().insert(packageName=package_name, body={}).execute()
    edit_id = edit["id"]
    total_changes = 0
    committed = False

    try:
        if do_listings:
            total_changes += sync_listings(
                service, package_name, edit_id, data, locales, args.dry_run, args.force
            )

        if do_feature:
            print("\n[Feature Graphics — 1024x500]")
            for loc in locales:
                if sync_images_for_type(
                    service,
                    package_name,
                    edit_id,
                    loc,
                    "featureGraphic",
                    [feature_graphic_path(loc)],
                    args.dry_run,
                    args.force,
                ):
                    total_changes += 1

        if do_screenshots:
            print("\n[Phone Screenshots — 1080x1920]")
            for loc in locales:
                if sync_images_for_type(
                    service,
                    package_name,
                    edit_id,
                    loc,
                    "phoneScreenshots",
                    screenshot_paths(loc),
                    args.dry_run,
                    args.force,
                ):
                    total_changes += 1

        if do_icon:
            print("\n[App Icon — 512x512]")
            if sync_images_for_type(
                service,
                package_name,
                edit_id,
                "en-US",
                "icon",
                [OUT_DIR / "icon-512.png"],
                args.dry_run,
                args.force,
            ):
                total_changes += 1

        if do_release_notes:
            total_changes += sync_release_notes(
                service,
                package_name,
                edit_id,
                data,
                locales,
                args.track,
                args.version_code,
                args.dry_run,
                args.force,
            )

        print(f"\nSummary: {total_changes} change(s) detected.")
        if args.dry_run:
            print("Dry run complete — deleting temporary Play API edit without committing.")
        elif total_changes == 0:
            print("Everything on Google Play already matches local assets — nothing to commit.")
        else:
            commit_kwargs: dict[str, Any] = {
                "packageName": package_name,
                "editId": edit_id,
            }
            if args.changes_not_sent_for_review:
                commit_kwargs["changesNotSentForReview"] = True
            service.edits().commit(**commit_kwargs).execute()
            committed = True
            print("Committed successfully to Google Play!")
    except HttpError as err:
        detail = err.content.decode("utf-8", errors="replace") if err.content else str(err)
        print(f"\nERROR: Google Play API returned HTTP {err.resp.status}:\n{detail}", file=sys.stderr)
        if "changesNotSentForReview" in detail and not args.changes_not_sent_for_review:
            print(
                "\nTIP: Re-run with --changes-not-sent-for-review if Play Console requires a draft edit.",
                file=sys.stderr,
            )
        return 1
    finally:
        if not committed:
            try:
                service.edits().delete(packageName=package_name, editId=edit_id).execute()
            except Exception:
                pass

    return 0


if __name__ == "__main__":
    sys.exit(main())
