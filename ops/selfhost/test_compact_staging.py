import copy
import unittest

from compact_staging import compact_staging, REQUIRED
from prepare import isolate_compose, LIMITS_MB


def fixture():
    services = {name: {"environment": {}, "depends_on": {}, "ports": ["5432:5432"]}
                for name in LIMITS_MB}
    services["db"]["command"] = ["postgres"]
    services["storage"]["depends_on"] = {"db": {"condition": "service_healthy"},
                                          "imgproxy": {"condition": "service_started"}}
    services["storage"]["environment"] = {"ENABLE_IMAGE_TRANSFORMATION": "true", "IMGPROXY_URL": "http://imgproxy:5001"}
    return isolate_compose({"services": services}, "staging", 18181)


class CompactSafety(unittest.TestCase):
    def test_removes_only_optional_services_and_preserves_input(self):
        original = fixture()
        before = copy.deepcopy(original)
        result = compact_staging(original)
        self.assertEqual(original, before)
        self.assertEqual(set(result["services"]), REQUIRED)
        for name in REQUIRED - {"storage"}:
            self.assertEqual(result["services"][name], {**original["services"][name],
                                                      "cgroup_parent": "netplus-staging.slice"})
        self.assertEqual(set(result["services"]["storage"]["depends_on"]), {"db"})
        self.assertEqual(result["services"]["storage"]["environment"]["ENABLE_IMAGE_TRANSFORMATION"], "false")

    def test_refuses_production_public_exposure_and_unknown_dependencies(self):
        for change in ("production", "public", "internal-port", "dependency"):
            c = fixture()
            if change == "production": c["name"] = "netplus_production"
            if change == "public": c["services"]["api-gw"]["ports"] = ["0.0.0.0:18181:8000"]
            if change == "internal-port": c["services"]["db"]["ports"] = ["5432:5432"]
            if change == "dependency": c["services"]["auth"]["depends_on"] = {"functions": {}}
            with self.subTest(change=change), self.assertRaises(ValueError):
                compact_staging(c)

    def test_refuses_changed_database_image_mfa_or_memory_guards(self):
        for change in ("database", "mfa", "memory"):
            c = fixture()
            if change == "database": c["services"]["db"]["image"] = "postgres:16"
            if change == "mfa": c["services"]["auth"]["environment"]["GOTRUE_MFA_TOTP_VERIFY_ENABLED"] = "false"
            if change == "memory": c["services"]["db"]["memswap_limit"] = "1g"
            with self.subTest(change=change), self.assertRaises(ValueError):
                compact_staging(c)


if __name__ == "__main__":
    unittest.main()
