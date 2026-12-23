#!/usr/bin/env python3
"""Download match .mat files from Backgammon Galaxy using the Python standard library."""

from __future__ import annotations

import argparse
from datetime import datetime
import json
import logging
import os
from pathlib import Path
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

HOST = "api.backgammongalaxy.com"
LIST_URL = f"https://{HOST}/stats/api/v2/analyses/list/"
MATCH_URL = f"https://{HOST}/api/matches/"
DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/159.0.0.0 Safari/537.36"
)
_WINDOWS_ILLEGAL_CHARS = re.compile(r'[<>:"/\\|?*]')
LOGGER = logging.getLogger("download_bg_matches")


def normalize_auth_header(token: str) -> str:
    """Strip whitespace and ensure the Authorization header uses a Bearer prefix."""
    cleaned = token.strip()
    if cleaned.lower().startswith("bearer "):
        return cleaned
    return f"Bearer {cleaned}"


def build_headers(auth_token: str) -> dict[str, str]:
    """Build default request headers for the analyses list endpoint."""
    return {
        "Authorization": normalize_auth_header(auth_token),
        "Accept": "application/json, text/plain, */*",
        "User-Agent": DEFAULT_USER_AGENT,
    }


def build_match_headers(auth_token: str) -> dict[str, str]:
    """Build request headers for individual match .mat downloads."""
    return {
        "accept": "application/vnd.galaxy+mat",
        "accept-language": "en-GB,en-US;q=0.9,en;q=0.8",
        "appenvironment": "PROD",
        "appplatform": "WEB",
        "appversion": "6.1.165+1125",
        "authorization": normalize_auth_header(auth_token),
        "origin": "https://www.backgammongalaxy.com",
        "priority": "u=1, i",
        "referer": "https://www.backgammongalaxy.com/play/page_analysis",
        "sec-ch-ua": '"Google Chrome";v="159", "Not/A)Brand";v="8", "Chromium";v="159"',
        "sec-ch-ua-mobile": "?0",
        "sec-ch-ua-platform": '"Windows"',
        "sec-fetch-dest": "empty",
        "sec-fetch-mode": "cors",
        "sec-fetch-site": "same-site",
        "user-agent": DEFAULT_USER_AGENT,
    }


def redact_headers(headers: dict[str, str]) -> dict[str, str]:
    """Return a copy of headers with the Authorization token redacted for safe logging."""
    redacted = dict(headers)
    for key in list(redacted):
        if key.lower() == "authorization":
            redacted[key] = "Bearer <redacted>"
    return redacted


def configure_logging(log_file: Path) -> list[logging.Handler]:
    """Configure console (INFO) and file (DEBUG) logging handlers."""
    log_file.parent.mkdir(parents=True, exist_ok=True)
    LOGGER.setLevel(logging.DEBUG)
    LOGGER.propagate = False

    for existing in list(LOGGER.handlers):
        LOGGER.removeHandler(existing)
        try:
            existing.flush()
            existing.close()
        except Exception:
            pass

    file_handler = logging.FileHandler(log_file, encoding="utf-8")
    file_handler.setLevel(logging.DEBUG)
    file_handler.setFormatter(logging.Formatter("%(asctime)s [%(levelname)s] %(message)s"))

    console_handler = logging.StreamHandler(sys.stdout)
    console_handler.setLevel(logging.INFO)
    console_handler.setFormatter(logging.Formatter("%(message)s"))

    handlers: list[logging.Handler] = [file_handler, console_handler]
    for handler in handlers:
        LOGGER.addHandler(handler)
    return handlers


def save_temp_file(debug_dir: Path | None, filename: str, raw_bytes: bytes) -> Path | None:
    """Save raw response bytes into the debug directory for later inspection."""
    if debug_dir is None:
        return None
    debug_dir.mkdir(parents=True, exist_ok=True)
    path = debug_dir / filename
    path.write_bytes(raw_bytes)
    LOGGER.debug("Saved temp file: %s (%d bytes)", path, len(raw_bytes))
    return path


def sanitize_filename_part(value: str) -> str:
    """Replace Windows-illegal filename characters with underscores."""
    return _WINDOWS_ILLEGAL_CHARS.sub("_", value)


def extract_page_items(data: object) -> list[object]:
    """Extract the list of match entries from a decoded match-list page payload."""
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        for key in ("analyses", "data", "matches", "items"):
            value = data.get(key)
            if isinstance(value, list):
                return value
    return []


def extract_match_content(raw_bytes: bytes, content_type: str, charset: str | None) -> str:
    """Decode a match response and extract the .mat text from JSON or plain text."""
    text = raw_bytes.decode(charset or "utf-8", errors="replace")
    if "application/json" in (content_type or "").lower():
        payload = json.loads(text)
        if isinstance(payload, dict):
            content = payload.get("mat") or payload.get("data") or payload.get("match")
            if content is None:
                return json.dumps(payload, indent=2)
            if isinstance(content, str):
                return content
            return json.dumps(content, indent=2)
        return json.dumps(payload, indent=2)
    return text


def fetch_match_ids(
    headers: dict[str, str],
    list_url: str = LIST_URL,
    delay: float = 0.5,
    timeout: float = 30.0,
    start_page: int = 1,
    max_pages: int | None = None,
    debug_dir: Path | None = None,
) -> list[str]:
    """Fetch paginated match IDs from the analyses list endpoint."""
    if start_page < 1:
        raise ValueError("start_page must be at least 1")
    page = start_page
    pages_fetched = 0
    all_match_ids: list[str] = []

    LOGGER.info("Fetching match list from: %s", list_url)

    while max_pages is None or pages_fetched < max_pages:
        url = f"{list_url}{page}"
        req = urllib.request.Request(url, headers=headers, method="GET")
        LOGGER.debug(
            "Requesting list page %d: GET %s (timeout=%ss, headers=%s)",
            page,
            url,
            timeout,
            redact_headers(headers),
        )
        started = time.monotonic()
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                status = getattr(resp, "status", resp.getcode())
                resp_headers = dict(resp.headers.items())
                content_type = resp.headers.get("Content-Type", "")
                charset = resp.headers.get_content_charset()
                raw_bytes = resp.read()
        except urllib.error.HTTPError as err:
            elapsed_ms = (time.monotonic() - started) * 1000.0
            err_body = b""
            try:
                err_body = err.read()
            except Exception:
                pass
            if err_body:
                save_temp_file(debug_dir, f"page_{page:03d}_error_{err.code}.txt", err_body)
            err_headers = dict(err.headers.items()) if err.headers is not None else {}
            err_preview = err_body.decode("utf-8", errors="replace")[:500]
            LOGGER.debug(
                "List page %d HTTP error %s after %.1fms (headers=%s, body_preview=%r)",
                page,
                err.code,
                elapsed_ms,
                err_headers,
                err_preview,
            )
            if page == start_page:
                LOGGER.warning(
                    "Warning: failed to fetch match list page %d: HTTP %s",
                    page,
                    err.code,
                )
            break
        except urllib.error.URLError as err:
            elapsed_ms = (time.monotonic() - started) * 1000.0
            LOGGER.error(
                "Error fetching match list page %d: %s",
                page,
                err.reason,
            )
            LOGGER.debug("List page %d URL error after %.1fms: %r", page, elapsed_ms, err)
            break

        elapsed_ms = (time.monotonic() - started) * 1000.0
        LOGGER.debug(
            "List page %d response: HTTP %s in %.1fms (Content-Type=%r, charset=%r, bytes=%d, headers=%s)",
            page,
            status,
            elapsed_ms,
            content_type,
            charset,
            len(raw_bytes),
            resp_headers,
        )
        save_temp_file(debug_dir, f"page_{page:03d}.json", raw_bytes)

        try:
            data = json.loads(raw_bytes.decode(charset or "utf-8", errors="replace"))
        except json.JSONDecodeError as err:
            LOGGER.error("Failed to parse JSON on page %d: %s", page, err)
            break

        if isinstance(data, list):
            LOGGER.debug("Page %d JSON top-level type: list (len=%d)", page, len(data))
        elif isinstance(data, dict):
            LOGGER.debug(
                "Page %d JSON top-level type: dict (keys=%s)",
                page,
                list(data.keys()),
            )
        else:
            LOGGER.debug("Page %d JSON top-level type: %s", page, type(data).__name__)

        items = extract_page_items(data)
        raw_total_pages = data.get("totalPages") if isinstance(data, dict) else None
        total_pages = (
            raw_total_pages
            if isinstance(raw_total_pages, int)
            and not isinstance(raw_total_pages, bool)
            and raw_total_pages > 0
            else None
        )

        if not items:
            LOGGER.debug("Page %d returned 0 items; stopping pagination.", page)
            break

        page_match_ids: list[str] = []
        for idx, item in enumerate(items):
            if isinstance(item, dict):
                match_id = item.get("matchId") or item.get("match_id") or item.get("id")
                if match_id:
                    match_id_str = str(match_id)
                    all_match_ids.append(match_id_str)
                    page_match_ids.append(match_id_str)
                else:
                    LOGGER.debug(
                        "Page %d item[%d] had no matchId/match_id/id (keys=%s)",
                        page,
                        idx,
                        list(item.keys()),
                    )
            else:
                LOGGER.debug(
                    "Page %d item[%d] is not a dict (type=%s)",
                    page,
                    idx,
                    type(item).__name__,
                )

        LOGGER.debug(
            "Page %d extracted %d/%d match IDs: %s",
            page,
            len(page_match_ids),
            len(items),
            page_match_ids,
        )
        if total_pages is not None:
            LOGGER.info(
                "Page %d/%d: found %d matches (Total: %d)",
                page,
                total_pages,
                len(items),
                len(all_match_ids),
            )
        else:
            LOGGER.info("Page %d: found %d matches (Total: %d)", page, len(items), len(all_match_ids))
        pages_fetched += 1
        if max_pages is not None and pages_fetched >= max_pages:
            LOGGER.debug(
                "Reached max_pages=%d (last page fetched: %d); stopping pagination.",
                max_pages,
                page,
            )
            break
        if total_pages is not None and page >= total_pages:
            LOGGER.debug("Reached totalPages=%d; stopping pagination.", total_pages)
            break
        page += 1
        time.sleep(delay)

    return all_match_ids


def download_matches(
    match_ids: list[str],
    headers: dict[str, str],
    output_dir: Path,
    match_url: str = MATCH_URL,
    delay: float = 1.0,
    skip_existing: bool = False,
    timeout: float = 30.0,
    debug_dir: Path | None = None,
    save_raw_matches: bool = False,
) -> None:
    """Download each match by ID into output_dir as match_<id>.mat."""
    output_dir.mkdir(parents=True, exist_ok=True)
    total = len(match_ids)
    LOGGER.info("Downloading %d matches from: %s", total, match_url)

    for i, match_id in enumerate(match_ids, start=1):
        safe_id = sanitize_filename_part(match_id)
        filename = f"match_{safe_id}.mat"
        output_path = output_dir / filename

        if skip_existing and output_path.exists():
            LOGGER.debug(
                "Skipping match %s (%s already exists because --skip-existing is set)",
                match_id,
                output_path,
            )
            LOGGER.info("[%d/%d] Skipping existing %s", i, total, filename)
            continue

        encoded_id = urllib.parse.quote(match_id, safe="")
        url = f"{match_url}{encoded_id}"
        req = urllib.request.Request(url, headers=headers, method="GET")
        LOGGER.debug(
            "Requesting match %s (%d/%d): GET %s -> %s (headers=%s)",
            match_id,
            i,
            total,
            url,
            output_path,
            redact_headers(headers),
        )
        started = time.monotonic()

        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                status = getattr(resp, "status", resp.getcode())
                resp_headers = dict(resp.headers.items())
                content_type = resp.headers.get("Content-Type", "")
                charset = resp.headers.get_content_charset()
                raw_bytes = resp.read()
            elapsed_ms = (time.monotonic() - started) * 1000.0
            LOGGER.debug(
                "Match %s response: HTTP %s in %.1fms (Content-Type=%r, charset=%r, bytes=%d, headers=%s)",
                match_id,
                status,
                elapsed_ms,
                content_type,
                charset,
                len(raw_bytes),
                resp_headers,
            )
            if save_raw_matches:
                save_temp_file(debug_dir, f"match_{safe_id}_raw.dat", raw_bytes)
            file_content = extract_match_content(raw_bytes, content_type, charset)
            with output_path.open("w", encoding="utf-8", newline="") as handle:
                handle.write(file_content)
            LOGGER.debug(
                "Wrote match %s to %s (%d chars)",
                match_id,
                output_path,
                len(file_content),
            )
            LOGGER.info("[%d/%d] Downloaded %s", i, total, filename)
        except urllib.error.HTTPError as err:
            elapsed_ms = (time.monotonic() - started) * 1000.0
            err_body = b""
            try:
                err_body = err.read()
            except Exception:
                pass
            if err_body:
                save_temp_file(debug_dir, f"match_{safe_id}_error_{err.code}.txt", err_body)
            err_headers = dict(err.headers.items()) if err.headers is not None else {}
            err_preview = err_body.decode("utf-8", errors="replace")[:500]
            LOGGER.debug(
                "Match %s HTTP error %s after %.1fms (headers=%s, body_preview=%r)",
                match_id,
                err.code,
                elapsed_ms,
                err_headers,
                err_preview,
            )
            LOGGER.warning("Failed to fetch match %s: %s", match_id, err.code)
            continue
        except Exception as err:
            elapsed_ms = (time.monotonic() - started) * 1000.0
            LOGGER.error("Error on match %s: %s", match_id, err)
            LOGGER.debug(
                "Traceback for match %s (after %.1fms):",
                match_id,
                elapsed_ms,
                exc_info=True,
            )

        time.sleep(delay)

    LOGGER.info("All downloads complete!")


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    """Parse CLI arguments."""
    parser = argparse.ArgumentParser(
        description="Download match .mat files from Backgammon Galaxy."
    )
    parser.add_argument(
        "--token",
        default=os.environ.get("BG_AUTH_TOKEN"),
        help="Bearer auth token (defaults to BG_AUTH_TOKEN environment variable).",
    )
    parser.add_argument(
        "-o",
        "--output-dir",
        type=Path,
        default=Path("external-games"),
        help="Directory to save downloaded .mat files (default: external-games).",
    )
    parser.add_argument(
        "--list-delay",
        type=float,
        default=0.5,
        help="Seconds to wait between match list page requests (default: 0.5).",
    )
    parser.add_argument(
        "--download-delay",
        type=float,
        default=1.0,
        help="Seconds to wait between match download requests (default: 1.0).",
    )
    parser.add_argument(
        "--skip-existing",
        action="store_true",
        help="Skip downloading matches whose match_<id>.mat file already exists.",
    )
    parser.add_argument(
        "--start-page",
        type=int,
        default=1,
        help="Match list page number to start fetching from (default: 1).",
    )
    parser.add_argument(
        "--max-pages",
        type=int,
        default=None,
        help="Maximum number of match list pages to fetch (default: no limit).",
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=30.0,
        help="Per-request HTTP timeout in seconds (default: 30.0).",
    )
    parser.add_argument(
        "--debug-dir",
        type=Path,
        default=Path("bg-debug"),
        help="Base directory for debug logs and saved page temp files (default: bg-debug).",
    )
    parser.add_argument(
        "--log-file",
        type=Path,
        default=None,
        help="Optional explicit path for the debug log file (default: <debug-dir>/run_<timestamp>/debug.log).",
    )
    parser.add_argument(
        "--save-raw-matches",
        action="store_true",
        help="Also save raw match HTTP responses into the debug run directory.",
    )
    args = parser.parse_args(argv)
    if args.start_page < 1:
        parser.error("--start-page must be at least 1")
    if args.max_pages is not None and args.max_pages < 1:
        parser.error("--max-pages must be at least 1")
    return args


def main(argv: list[str] | None = None) -> int:
    """Entry point for the Backgammon Galaxy match downloader."""
    args = parse_args(argv)

    if not args.token or not args.token.strip():
        print(
            "Error: Missing auth token. Pass --token <JWT> or set the BG_AUTH_TOKEN "
            "environment variable.",
            file=sys.stderr,
        )
        return 2

    run_debug_dir = args.debug_dir / f"run_{datetime.now().strftime('%Y%m%d_%H%M%S')}"
    log_file = args.log_file or (run_debug_dir / "debug.log")
    handlers = configure_logging(log_file)
    try:
        list_headers = build_headers(args.token)
        match_headers = build_match_headers(args.token)
        LOGGER.info("Debug log: %s", log_file)
        LOGGER.info("Debug temp files: %s", run_debug_dir)
        LOGGER.debug(
            "Run config: output_dir=%s, list_url=%s, match_url=%s, list_delay=%s, "
            "download_delay=%s, skip_existing=%s, start_page=%s, max_pages=%s, timeout=%s, "
            "save_raw_matches=%s, list_headers=%s, match_headers=%s",
            args.output_dir,
            LIST_URL,
            MATCH_URL,
            args.list_delay,
            args.download_delay,
            args.skip_existing,
            args.start_page,
            args.max_pages,
            args.timeout,
            args.save_raw_matches,
            redact_headers(list_headers),
            redact_headers(match_headers),
        )
        match_ids = fetch_match_ids(
            headers=list_headers,
            list_url=LIST_URL,
            delay=args.list_delay,
            timeout=args.timeout,
            start_page=args.start_page,
            max_pages=args.max_pages,
            debug_dir=run_debug_dir,
        )
        download_matches(
            match_ids=match_ids,
            headers=match_headers,
            output_dir=args.output_dir,
            match_url=MATCH_URL,
            delay=args.download_delay,
            skip_existing=args.skip_existing,
            timeout=args.timeout,
            debug_dir=run_debug_dir,
            save_raw_matches=args.save_raw_matches,
        )
        return 0
    finally:
        for handler in handlers:
            LOGGER.removeHandler(handler)
            try:
                handler.flush()
                handler.close()
            except Exception:
                pass


if __name__ == "__main__":
    raise SystemExit(main())
