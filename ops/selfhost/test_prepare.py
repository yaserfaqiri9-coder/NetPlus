import base64
import hashlib
import hmac
from pathlib import Path
import tempfile
import unittest

from prepare import SOURCE, LIMITS_MB, build_environment, isolate_compose, jwt, validate_destination


class DeploymentSafety(unittest.TestCase):
    def test_no_secrets_in_source_or_cloud_target(self):
        for path, url in [(SOURCE / "secrets", "https://netplus-staging.novatechsoft.com"),
                          (Path(tempfile.gettempdir()) / "np", "https://project.supabase.co"),
                          (Path(tempfile.gettempdir()) / "np", "http://netplus-staging.example.com")]:
            with self.assertRaises(ValueError):
                validate_destination(path, "staging", url)

    def test_staging_callback_is_separate_and_mfa_is_preserved(self):
        env = build_environment("POSTGRES_DB=postgres\n", "https://netplus-staging.example.com", "staging")
        self.assertEqual(env["SITE_URL"], "com.aistudio.arianagame.k7m2px.staging.auth://oauth/callback")
        self.assertEqual(env["ENABLE_EMAIL_AUTOCONFIRM"], "false")
        self.assertEqual(env["ENABLE_ANONYMOUS_USERS"], "false")
        self.assertEqual(env["GOOGLE_ENABLED"], "false")
        self.assertEqual(env["FUNCTIONS_VERIFY_JWT"], "true")

    def test_independent_secrets_and_public_keys(self):
        a = build_environment("", "https://netplus-staging.example.com", "staging")
        b = build_environment("", "https://netplus.example.com", "production")
        for field in ["POSTGRES_PASSWORD", "JWT_SECRET", "VAULT_ENC_KEY", "SUPABASE_PUBLISHABLE_KEY"]:
            self.assertNotEqual(a[field], b[field])
        self.assertTrue(a["SUPABASE_PUBLISHABLE_KEY"].startswith("sb_publishable_"))
        self.assertTrue(a["SUPABASE_SECRET_KEY"].startswith("sb_secret_"))

    def test_legacy_jwt_signature_and_role(self):
        token = jwt("synthetic-test-secret", "anon")
        payload, signature = token.rsplit(".", 1)
        actual = base64.urlsafe_b64decode(signature + "=" * (-len(signature) % 4))
        expected = hmac.new(b"synthetic-test-secret", payload.encode(), hashlib.sha256).digest()
        self.assertEqual(actual, expected)
        claims = base64.urlsafe_b64decode(payload.split(".")[1] + "==")
        self.assertIn(b'"role":"anon"', claims)

    def test_no_public_db_ports_or_container_name_collisions(self):
        compose = {"services": {name: {"environment": {}, "ports": ["5432:5432"],
                                      "container_name": "supabase-" + name} for name in LIMITS_MB}}
        compose["services"]["supavisor"] = {"ports": ["5432:5432"]}
        compose["services"]["db"]["command"] = ["postgres"]
        result = isolate_compose(compose, "staging", 18181)
        self.assertNotIn("supavisor", result["services"])
        self.assertEqual(result["services"]["api-gw"]["ports"], ["127.0.0.1:18181:8000"])
        for name, service in result["services"].items():
            self.assertNotIn("container_name", service)
            if name != "api-gw":
                self.assertNotIn("ports", service)
            self.assertIn("mem_limit", service)
        auth = result["services"]["auth"]["environment"]
        self.assertEqual(auth["GOTRUE_MFA_TOTP_VERIFY_ENABLED"], "true")
        self.assertEqual(auth["GOTRUE_EXTERNAL_GOOGLE_REDIRECT_URI"], "${API_EXTERNAL_URL}/auth/v1/callback")

    def test_environment_ports_cannot_be_swapped(self):
        with self.assertRaises(ValueError):
            isolate_compose({"services": {}}, "production", 18181)


if __name__ == "__main__":
    unittest.main()
