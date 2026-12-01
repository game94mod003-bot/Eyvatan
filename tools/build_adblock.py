#!/usr/bin/env python3
"""Fetch and normalize DNS-compatible ad/tracker/malware feeds for first-run blocking."""
from __future__ import annotations
import re
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/adblock-domains.txt"
SOURCES = [
    ("HaGeZi Pro++ mini", "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/dnsmasq/pro.plus.mini.txt"),
    ("HaGeZi TIF mini", "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/dnsmasq/tif.mini.txt"),
    ("AdGuard DNS filter", "https://adguardteam.github.io/HostlistsRegistry/assets/filter_1.txt"),
    ("PersianBlocker hosts", "https://raw.githubusercontent.com/MasterKia/PersianBlocker/main/PersianBlockerHosts.txt"),
]
MAX_DOMAINS = 500_000
LABEL = re.compile(r"^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$")

def normalize(line: str) -> str | None:
    line = line.strip()
    if not line or line.startswith(("#", "!", ";", "[", "@", "@@")):
        return None
    if " #" in line:
        line = line.split(" #", 1)[0].strip()
    if line.startswith("||"):
        body = line[2:]
        positions = [body.find(ch) for ch in ("/", "^", "$", "|", "?") if body.find(ch) >= 0]
        domain = body[:min(positions)] if positions else body
    elif line.startswith("|"):
        return None
    else:
        if "=" in line:
            key, value = line.split("=", 1)
            if key.strip().lower() not in ("address", "server", "local") or not value.strip().startswith("/"):
                return None
            parts = value.strip().split("/")
            if len(parts) < 3 or not parts[1]:
                return None
            domain = parts[1]
        else:
            parts = line.split()
            if len(parts) >= 2 and (re.fullmatch(r"[0-9.]+", parts[0]) or ":" in parts[0]):
                domain = parts[1]
            elif len(parts) == 1:
                domain = parts[0]
            else:
                return None
    domain = domain.strip().lower()
    if domain.startswith("*."):
        domain = domain[2:]
    if domain.startswith("www."):
        domain = domain[4:]
    domain = domain.rstrip("^/")
    if len(domain) < 4 or len(domain) > 253 or "." not in domain:
        return None
    if domain in ("localhost", "localdomain", "home.arpa") or domain.endswith((".localhost", ".local", ".lan")):
        return None
    if re.fullmatch(r"[0-9.]+", domain) or any(c in domain for c in "*$^/\\"):
        return None
    labels = domain.split(".")
    if any(not x or len(x) > 63 or not LABEL.fullmatch(x) for x in labels):
        return None
    return domain

def main() -> int:
    domains: set[str] = set()
    for label, url in SOURCES:
        print(f"Downloading {label}…", flush=True)
        req = urllib.request.Request(url, headers={"User-Agent": "Abulix-Android/4.0 blocklist-builder"})
        try:
            with urllib.request.urlopen(req, timeout=35) as response:
                if response.status != 200:
                    raise RuntimeError(f"HTTP {response.status}")
                for raw in response:
                    item = normalize(raw.decode("utf-8", "replace"))
                    if item:
                        domains.add(item)
                        if len(domains) >= MAX_DOMAINS:
                            break
            print(f"{label}: total unique domains now {len(domains):,}", flush=True)
        except Exception as exc:
            print(f"::warning::{label} unavailable: {type(exc).__name__}: {exc}", flush=True)
    if len(domains) < 1000:
        print(f"::error::Only {len(domains)} valid domains were fetched; refusing to write a weak/empty snapshot", file=sys.stderr)
        return 1
    OUT.parent.mkdir(parents=True, exist_ok=True)
    temp = OUT.with_suffix(".tmp")
    temp.write_text("".join(x + "\n" for x in sorted(domains)), encoding="utf-8")
    temp.replace(OUT)
    print(f"Bundled {len(domains):,} DNS domains -> {OUT} ({OUT.stat().st_size:,} bytes)", flush=True)
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
