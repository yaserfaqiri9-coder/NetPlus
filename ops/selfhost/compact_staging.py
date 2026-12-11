"""Render a six-service STAGING candidate; never start it or alter Production.

Input must be the unexpanded YAML of an already isolated staging deployment.
Output must be a new private file outside source. Secrets are never printed.
The existing full-stack preflight and release gates are deliberately unchanged.
"""
import argparse
import copy
import json
import os
from pathlib import Path

import yaml

from prepare import SOURCE, DB_IMAGE, STAGING_LIMITS_MB

REQUIRED = {"db", "auth", "rest", "api-gw", "storage", "realtime"}
OPTIONAL = {"studio", "meta", "functions", "imgproxy"}


def compact_staging(compose):
    if compose.get("name") != "netplus_staging":
        raise ValueError("Only isolated netplus_staging is supported")
    services = compose.get("services", {})
    if not REQUIRED.issubset(services) or set(services) - REQUIRED - OPTIONAL:
        raise ValueError("Unexpected service set")
    if services["api-gw"].get("ports") != ["127.0.0.1:18181:8000"]:
        raise ValueError("Only private staging port 18181 is supported")
    if services["db"].get("image") != DB_IMAGE:
        raise ValueError("Preserve the reviewed Cloud-compatible PostgreSQL image")
    auth = services["auth"].get("environment", {})
    if any(str(auth.get(key)).lower() != "true" for key in (
            "GOTRUE_MFA_TOTP_ENROLL_ENABLED", "GOTRUE_MFA_TOTP_VERIFY_ENABLED")):
        raise ValueError("TOTP must remain enabled")
    result = copy.deepcopy(compose)
    result["services"] = {key: value for key, value in result["services"].items() if key in REQUIRED}
    storage = result["services"]["storage"]
    dependencies = storage.get("depends_on", {})
    if not isinstance(dependencies, dict):
        raise ValueError("Expected explicit dependency conditions")
    dependencies.pop("imgproxy", None)
    storage.setdefault("environment", {})["ENABLE_IMAGE_TRANSFORMATION"] = "false"
    storage["environment"].pop("IMGPROXY_URL", None)
    for name, service in result["services"].items():
        if service.get("profiles") or service.get("container_name"):
            raise ValueError("Unexpected service profile or global container name")
        if name != "api-gw" and service.get("ports"):
            raise ValueError("Database and internal services must not publish ports")
        if service.get("mem_limit") != f"{STAGING_LIMITS_MB[name]}m" or service.get("memswap_limit") != service["mem_limit"]:
            raise ValueError("Preserve existing capped staging memory and no-swap limits")
        if set(service.get("depends_on", {})) - REQUIRED:
            raise ValueError("Dangling dependency after compaction")
        # A dedicated systemd slice enforces aggregate limits across all six
        # containers, rather than allowing every per-container CPU cap at once.
        service["cgroup_parent"] = "netplus-staging.slice"
    result["x-netplus-profile"] = "compact-staging-candidate-not-production-certified"
    return result


def render(source, destination):
    source, destination = Path(source), Path(destination)
    resolved = destination.resolve()
    if SOURCE == resolved or SOURCE in resolved.parents or destination.is_symlink():
        raise ValueError("Output must be outside source, without symlink redirection")
    if destination.exists() or not destination.parent.is_dir():
        raise ValueError("Choose a new file in an existing private directory")
    result = compact_staging(yaml.safe_load(source.read_text()))
    descriptor = os.open(destination, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(descriptor, "w") as handle:
        yaml.safe_dump(result, handle, sort_keys=False)
    print(json.dumps({"state": "prepared-not-running", "services": sorted(REQUIRED),
                      "memory_limit_mib": sum(STAGING_LIMITS_MB[k] for k in REQUIRED),
                      "production_certified": False}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True)
    parser.add_argument("--destination", required=True)
    args = parser.parse_args()
    render(args.source, args.destination)
