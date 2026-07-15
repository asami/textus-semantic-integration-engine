#!/usr/bin/env python3

"""Offline contract tests for the P5-43 provider migration dry run."""

import importlib.util
import pathlib
import unittest


SCRIPT = pathlib.Path(__file__).with_name("provider-migration-dry-run.py")
SPEC = importlib.util.spec_from_file_location("provider_migration_dry_run", SCRIPT)
assert SPEC is not None and SPEC.loader is not None
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class ProviderMigrationDryRunTest(unittest.TestCase):
    def test_accepts_owned_dry_run_dataset_id(self) -> None:
        value = "urn:textus:sie:dry-run:ks14"

        self.assertEqual(MODULE._validate_dataset_id(value), value)

    def test_rejects_non_dry_run_dataset_id(self) -> None:
        with self.assertRaisesRegex(AssertionError, "Dry-run dataset ID"):
            MODULE._validate_dataset_id("urn:textus:sie:simplemodeling-site")

    def test_accepts_plain_loopback_endpoint(self) -> None:
        self.assertEqual(
            MODULE._validate_endpoint("http://127.0.0.1:9030/", "Fuseki endpoint"),
            "http://127.0.0.1:9030",
        )

    def test_rejects_endpoint_credentials(self) -> None:
        with self.assertRaisesRegex(AssertionError, "credentials"):
            MODULE._validate_endpoint("https://user:secret@example.test", "Chroma endpoint")

    def test_accepts_job_result_with_owned_dataset_identity(self) -> None:
        MODULE._assert_job_result(
            {
                "status": "replaced:datasetId=urn:textus:sie:dry-run:ks14",
                "processed_count": 2,
            },
            "urn:textus:sie:dry-run:ks14",
            2,
        )

    def test_rejects_job_result_without_dataset_identity(self) -> None:
        with self.assertRaisesRegex(AssertionError, "dataset identity"):
            MODULE._assert_job_result(
                {"status": "replaced", "processed_count": 2},
                "urn:textus:sie:dry-run:ks14",
                2,
            )


if __name__ == "__main__":
    unittest.main()
