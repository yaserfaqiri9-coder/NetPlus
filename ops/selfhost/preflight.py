"""Read-only Linux capacity gate. No images, services or firewall changes."""
import argparse
import json
from pathlib import Path
import shutil
import socket


def assess(available_mb, disk_gib, cores, port_available, staging_lab=False):
    blockers = []
    # The capped empty staging profile has eight services, no Studio/pooler,
    # 1.6875 GiB combined hard memory limits and ~1.35 GB compressed image layers.
    # This profile is NOT sufficient evidence for importing Production or its backups.
    ram_min, disk_min = (2304, 10) if staging_lab else (4096, 20)
    if available_mb < ram_min:
        blockers.append(f"Less than {ram_min} MiB available RAM")
    if disk_gib < disk_min:
        blockers.append(f"Less than {disk_min} GiB disk headroom")
    if cores < 2:
        blockers.append("Fewer than 2 CPU cores")
    if not port_available:
        blockers.append("Allocated loopback port is already in use")
    return blockers


def main(path, port, staging_lab=False):
    import os
    memory = dict(line.split(":", 1) for line in Path("/proc/meminfo").read_text().splitlines())
    available = int(memory["MemAvailable"].split()[0]) // 1024
    free = shutil.disk_usage(path).free / (1024 ** 3)
    available_port = True
    with socket.socket() as sock:
        try:
            sock.bind(("127.0.0.1", port))
        except OSError:
            available_port = False
    if staging_lab and port != 18181:
        raise ValueError("Capped lab profile cannot target Production")
    blockers = assess(available, free, os.cpu_count(), available_port, staging_lab)
    print(json.dumps({"available_ram_mb": available, "free_disk_gib": round(free, 2),
                      "cores": os.cpu_count(), "port": port, "blockers": blockers,
                      "profile": "capped-empty-staging" if staging_lab else "full-stack",
                      "ready": not blockers}, indent=2))
    return 2 if blockers else 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--path", default="/opt")
    parser.add_argument("--port", type=int, choices=[18181, 18182], default=18181)
    parser.add_argument("--staging-lab", action="store_true")
    args = parser.parse_args()
    raise SystemExit(main(args.path, args.port, args.staging_lab))
