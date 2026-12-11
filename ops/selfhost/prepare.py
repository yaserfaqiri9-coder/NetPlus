"""Prepare an isolated Supabase deployment; never start containers or cut over traffic.

Run with Python 3 and PyYAML. Output (including secrets) MUST be outside this source tree.
The upstream release and commit are deliberately pinned and reviewed together.
"""
import argparse
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import time
import urllib.request
from urllib.parse import urlparse

import yaml

UPSTREAM = "d65dacdb74d173f73839c98c09d74ddcc88a6502"
TAG = "self-hosted/v0.8.6"
# Reviewed PG17 patch override: matches Cloud 17.12 and its attribute-versioning
# metadata. Keep the upstream stack pinned; never downgrade an upgraded data tree.
DB_IMAGE = "supabase/postgres:17.12.0.006@sha256:1fe65f6411963e7aee04b9bbf4dbec784879cf179e447ca54b040454bb01e6a7"
SOURCE = Path(__file__).resolve().parents[2]
LIMITS_MB = {"db": 1024, "auth": 192, "rest": 128, "api-gw": 192,
             "storage": 256, "imgproxy": 128, "realtime": 384,
             "functions": 512, "studio": 384, "meta": 192}
STAGING_LIMITS_MB = {"db": 512, "auth": 128, "rest": 128, "api-gw": 128,
                     "storage": 192, "imgproxy": 128, "realtime": 256,
                     "functions": 256, "studio": 384, "meta": 192}


def get_file(relative):
    url = f"https://raw.githubusercontent.com/supabase/supabase/{UPSTREAM}/docker/{relative}"
    with urllib.request.urlopen(url, timeout=30) as response:
        return response.read()


def validate_destination(destination, environment, public_url):
    destination = Path(destination).resolve()
    if destination == SOURCE or SOURCE in destination.parents:
        raise ValueError("Deployment and secrets must remain outside the source tree")
    if environment not in {"staging", "production"}:
        raise ValueError("Explicit environment required")
    parsed = urlparse(public_url)
    if (parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password
            or parsed.query or parsed.fragment or parsed.path not in {"", "/"}
            or parsed.port not in {None, 443} or parsed.hostname.endswith(".supabase.co")):
        raise ValueError("A dedicated HTTPS hostname is required")
    if environment == "staging" and "staging" not in parsed.hostname.split(".")[0]:
        raise ValueError("Staging must have a visibly separate staging hostname")
    if environment == "production" and "staging" in parsed.hostname:
        raise ValueError("Production cannot use the staging hostname")
    return destination


def jwt(secret, role):
    def enc(value):
        return base64.urlsafe_b64encode(json.dumps(value, separators=(",", ":")).encode()).decode().rstrip("=")
    now = int(time.time())
    body = enc({"alg": "HS256", "typ": "JWT"}) + "." + enc(
        {"role": role, "iss": "supabase", "iat": now, "exp": now + 5 * 365 * 86400})
    signature = hmac.new(secret.encode(), body.encode(), hashlib.sha256).digest()
    return body + "." + base64.urlsafe_b64encode(signature).decode().rstrip("=")


def asymmetric_api_keys(legacy_secret):
    # Use the pinned upstream generator, but send the secret over stdin rather
    # than exposing it in a process argument as the interactive shell helper does.
    helper = get_file("utils/add-new-auth-keys.sh").decode().replace("\r\n", "\n")
    script = helper.split("$node_runner -e '\n", 1)[1].split("\n' \"$jwt_secret\"", 1)[0]
    script = script.replace('const jwtSecret = process.argv[1];',
                            'const jwtSecret = require("fs").readFileSync(0,"utf8").trim();')
    output = subprocess.run(["node", "-e", script], input=legacy_secret, capture_output=True,
                            text=True, check=True).stdout
    values = dict(line.split("=", 1) for line in output.splitlines())
    expected = {"SUPABASE_PUBLISHABLE_KEY", "SUPABASE_SECRET_KEY", "ANON_KEY_ASYMMETRIC",
                "SERVICE_ROLE_KEY_ASYMMETRIC", "JWT_KEYS", "JWT_JWKS"}
    if set(values) != expected:
        raise ValueError("Unexpected upstream key generator output")
    return values


def isolate_compose(compose, environment, port):
    if environment not in {"staging", "production"} or port not in {18181, 18182}:
        raise ValueError("Unallocated environment or port")
    if port != (18181 if environment == "staging" else 18182):
        raise ValueError("Environment/port mismatch")
    compose["name"] = f"netplus_{environment}"
    # No public database port or separate pooler is needed on this single-node stack.
    compose["services"].pop("supavisor", None)
    for name, service in compose["services"].items():
        if name not in LIMITS_MB:
            raise ValueError("Unexpected upstream service: " + name)
        original_name = service.pop("container_name", None)
        if name == "realtime" and original_name:
            service["hostname"] = original_name
        service.pop("ports", None)
        limits = STAGING_LIMITS_MB if environment == "staging" else LIMITS_MB
        service["mem_limit"] = f"{limits[name]}m"
        service["memswap_limit"] = service["mem_limit"]
        service["cpus"] = 1.0 if name in {"db", "functions"} else 0.5
        service["pids_limit"] = 256
        service["logging"] = {"driver": "local", "options": {"max-size": "10m", "max-file": "3"}}
        # Keep the pgsodium key/config and function cache inside the isolated
        # deployment tree so a cold encrypted backup is complete.
        if name == "db":
            service["image"] = DB_IMAGE
            service["volumes"] = [v.replace("db-config:", "./volumes/db/config:") for v in service.get("volumes", [])]
        if name == "functions":
            service["volumes"] = [v.replace("deno-cache:", "./volumes/deno-cache:") for v in service.get("volumes", [])]
        if name in {"studio", "meta"}:
            service["profiles"] = ["admin"]
    compose["services"]["api-gw"]["ports"] = [f"127.0.0.1:{port}:8000"]
    auth = compose["services"]["auth"]["environment"]
    auth.update({
        "GOTRUE_JWT_KEYS": "${JWT_KEYS}",
        "GOTRUE_MFA_TOTP_ENROLL_ENABLED": "true", "GOTRUE_MFA_TOTP_VERIFY_ENABLED": "true",
        "GOTRUE_MFA_PHONE_ENROLL_ENABLED": "false", "GOTRUE_MFA_PHONE_VERIFY_ENABLED": "false",
        "GOTRUE_EXTERNAL_GOOGLE_ENABLED": "${GOOGLE_ENABLED:-false}",
        "GOTRUE_EXTERNAL_GOOGLE_CLIENT_ID": "${GOOGLE_CLIENT_ID:-}",
        "GOTRUE_EXTERNAL_GOOGLE_SECRET": "${GOOGLE_SECRET:-}",
        "GOTRUE_EXTERNAL_GOOGLE_REDIRECT_URI": "${API_EXTERNAL_URL}/auth/v1/callback",
    })
    functions = compose["services"]["functions"]["environment"]
    compose["services"]["rest"]["environment"]["PGRST_JWT_SECRET"] = "${JWT_JWKS}"
    compose["services"]["realtime"]["environment"]["API_JWT_JWKS"] = "${JWT_JWKS}"
    compose["services"]["storage"]["environment"]["JWT_JWKS"] = "${JWT_JWKS}"
    functions["SUPABASE_JWKS"] = "${JWT_JWKS}"
    functions.update({"ASSISTANCE_INGRESS_HMAC_KEY": "${ASSISTANCE_INGRESS_HMAC_KEY}",
                      "ASSISTANCE_RATE_LIMIT_SECRET": "${ASSISTANCE_RATE_LIMIT_SECRET}",
                      "ASSISTANCE_RECOVERY_VERIFIED": "false",
                      "ASSISTANCE_MANAGER_INVITATION_ENABLED": "false"})
    if environment == "staging":
        compose["services"]["db"]["command"] += ["-c", "shared_buffers=64MB", "-c", "work_mem=2MB"]
    compose.pop("volumes", None)
    # Each project gets its own default network and named volumes; no external mounts.
    return compose


def build_environment(template, public_url, environment):
    values = {}
    for line in template.splitlines():
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            if re.fullmatch(r"[A-Z0-9_]+", key):
                values[key] = value
    for key in ("POSTGRES_PASSWORD", "JWT_SECRET", "DASHBOARD_PASSWORD", "SECRET_KEY_BASE",
                "VAULT_ENC_KEY", "PG_META_CRYPTO_KEY", "S3_PROTOCOL_ACCESS_KEY_SECRET"):
        values[key] = secrets.token_hex(32 if key != "VAULT_ENC_KEY" else 16)
    values["REALTIME_DB_ENC_KEY"] = secrets.token_hex(8)
    values["ANON_KEY"] = jwt(values["JWT_SECRET"], "anon")
    values["SERVICE_ROLE_KEY"] = jwt(values["JWT_SECRET"], "service_role")
    values["SUPABASE_PUBLISHABLE_KEY"] = "sb_publishable_" + secrets.token_urlsafe(32)
    values["SUPABASE_SECRET_KEY"] = "sb_secret_" + secrets.token_urlsafe(32)
    values["S3_PROTOCOL_ACCESS_KEY_ID"] = secrets.token_hex(16)
    values.update({"JWT_KEYS": "", "JWT_JWKS": "", "ANON_KEY_ASYMMETRIC": "",
                   "SERVICE_ROLE_KEY_ASYMMETRIC": "", "OPENAI_API_KEY": "",
                   "LOGFLARE_PUBLIC_ACCESS_TOKEN": "", "LOGFLARE_PRIVATE_ACCESS_TOKEN": "",
                   "MINIO_ROOT_USER": "", "MINIO_ROOT_PASSWORD": "",
                   "COMPOSE_FILE": "docker-compose.yml", "POSTGRES_HOST": "db", "POSTGRES_PORT": "5432",
                   "SUPABASE_PUBLIC_URL": public_url.rstrip("/"), "API_EXTERNAL_URL": public_url.rstrip("/"),
                   "DASHBOARD_USERNAME": "netplus-owner", "DISABLE_SIGNUP": "false",
                   "ENABLE_EMAIL_AUTOCONFIRM": "false", "ENABLE_PHONE_AUTOCONFIRM": "false",
                   "ENABLE_PHONE_SIGNUP": "false", "ENABLE_ANONYMOUS_USERS": "false",
                   "ENABLE_EMAIL_SIGNUP": "true", "GOOGLE_ENABLED": "false",
                   "GOOGLE_CLIENT_ID": "", "GOOGLE_SECRET": "",
                   "SMTP_HOST": "", "SMTP_USER": "", "SMTP_PASS": "",
                   "FUNCTIONS_VERIFY_JWT": "true", "STUDIO_DEFAULT_PROJECT": "Net Plus " + environment,
                   "STUDIO_DEFAULT_ORGANIZATION": "Novatech", "FUNCTIONS_MEMORY_LIMIT": "512m",
                   "ASSISTANCE_INGRESS_HMAC_KEY": secrets.token_hex(32),
                   "ASSISTANCE_RATE_LIMIT_SECRET": secrets.token_hex(32)})
    scheme = "com.aistudio.arianagame.k7m2px" + (".staging" if environment == "staging" else "")
    callback = scheme + ".auth://oauth/callback"
    values["SITE_URL"] = callback
    values["ADDITIONAL_REDIRECT_URLS"] = callback
    return values


def prepare(destination, environment, public_url):
    root = validate_destination(destination, environment, public_url)
    if root.exists():
        raise ValueError("Refusing to overwrite an existing deployment")
    # Restrict the entire tree before any keys are generated.
    root.mkdir(mode=0o700, parents=True)
    hashes = {}
    compose_bytes = get_file("docker-compose.yml")
    compose = yaml.safe_load(compose_bytes)
    template = get_file(".env.example").decode()
    request = urllib.request.Request(
        f"https://api.github.com/repos/supabase/supabase/git/trees/{UPSTREAM}?recursive=1",
        headers={"User-Agent": "NetPlus-selfhost-preparation"})
    with urllib.request.urlopen(request, timeout=30) as response:
        tree = json.load(response)
    if tree.get("truncated"):
        raise ValueError("Incomplete upstream tree")
    for item in tree["tree"]:
        name = item["path"]
        if item["type"] != "blob" or not name.startswith("docker/volumes/"):
            continue
        relative = name.removeprefix("docker/")
        if ".." in Path(relative).parts:
            raise ValueError("Unsafe upstream path")
        data = get_file(relative)
        output = root / relative
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(data)
        hashes[relative] = hashlib.sha256(data).hexdigest()
    port = 18181 if environment == "staging" else 18182
    generated = isolate_compose(compose, environment, port)
    (root / "docker-compose.yml").write_text(yaml.safe_dump(generated, sort_keys=False))
    env = build_environment(template, public_url, environment)
    env.update(asymmetric_api_keys(env["JWT_SECRET"]))
    env_path = root / ".env"
    descriptor = os.open(env_path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(descriptor, "w") as handle:
        for key, value in env.items():
            if "\n" in value or "\r" in value:
                raise ValueError("Invalid multiline environment value")
            handle.write(f"{key}={value}\n")
    function = SOURCE / "supabase/functions/account-assistance/index.ts"
    output = root / "volumes/functions/account-assistance/index.ts"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(function.read_bytes())
    (root / "provenance.json").write_text(json.dumps({
        "upstream_tag": TAG, "upstream_commit": UPSTREAM, "environment": environment,
        "upstream_compose_sha256": hashlib.sha256(compose_bytes).hexdigest(), "files": hashes,
        "state": "prepared-not-running", "google_verified": False, "restore_verified": False,
    }, indent=2))
    print(json.dumps({"state": "prepared-not-running", "environment": environment,
                      "upstream_commit": UPSTREAM, "services": len(generated["services"])}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destination", required=True)
    parser.add_argument("--environment", required=True, choices=["staging", "production"])
    parser.add_argument("--public-url", required=True)
    args = parser.parse_args()
    prepare(args.destination, args.environment, args.public_url)
