#!/usr/bin/env python3

import importlib.util
import unittest
from pathlib import Path


SCRIPT_PATH = Path(__file__).with_name("verify-car-runtime.py")
SPEC = importlib.util.spec_from_file_location("verify_car_runtime", SCRIPT_PATH)
if SPEC is None or SPEC.loader is None:
    raise RuntimeError(f"Cannot load verifier: {SCRIPT_PATH}")
VERIFIER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFIER)


class RuntimeVersionComparisonTest(unittest.TestCase):
    def test_prerelease_is_below_final_with_the_same_numeric_core(self) -> None:
        self.assertLess(VERIFIER._compare_versions("0.5.1-SNAPSHOT", "0.5.1"), 0)
        self.assertLess(VERIFIER._compare_versions("0.5.1-RC1", "0.5.1"), 0)

    def test_final_is_above_prerelease_with_the_same_numeric_core(self) -> None:
        self.assertGreater(VERIFIER._compare_versions("0.5.1", "0.5.1-SNAPSHOT"), 0)

    def test_numeric_core_is_compared_after_padding_trailing_zeros(self) -> None:
        self.assertEqual(VERIFIER._compare_versions("0.5.1", "0.5.1.0"), 0)
        self.assertGreater(VERIFIER._compare_versions("0.5.2", "0.5.1.9"), 0)

    def test_prerelease_identifiers_follow_numeric_and_text_ordering(self) -> None:
        self.assertLess(VERIFIER._compare_versions("0.5.1-1", "0.5.1-RC1"), 0)
        self.assertLess(VERIFIER._compare_versions("0.5.1-RC1", "0.5.1-RC2"), 0)

    def test_build_metadata_does_not_change_runtime_precedence(self) -> None:
        self.assertEqual(VERIFIER._compare_versions("0.5.1+build1", "0.5.1+build2"), 0)

    def test_exclusion_uses_qualifier_aware_version_equality(self) -> None:
        excluded = ["0.5.1-rc1+build1"]
        self.assertTrue(VERIFIER._is_excluded("0.5.1-RC1+build2", excluded))
        self.assertFalse(VERIFIER._is_excluded("0.5.1", excluded))


class AbiOperationSignatureTest(unittest.TestCase):
    def test_model_and_abi_signatures_use_the_same_contract_shape(self) -> None:
        metadata = {
            "surface": {
                "component": {
                    "services": [
                        {
                            "name": "Knowledge",
                            "operations": [
                                {
                                    "name": "search",
                                    "operationType": "QUERY",
                                    "inputType": "SearchRequest",
                                    "outputType": "SearchResponse",
                                }
                            ],
                        }
                    ]
                }
            }
        }
        abi = {
            "abi": {
                "exports": {
                    "operations": [
                        {
                            "service": "Knowledge",
                            "name": "search",
                            "kind": "QUERY",
                            "input": "SearchRequest",
                            "output": "SearchResponse",
                        }
                    ]
                }
            }
        }

        self.assertEqual(
            VERIFIER._model_operation_signatures(metadata),
            VERIFIER._abi_operation_signatures(abi),
        )

    def test_incomplete_abi_signature_is_rejected(self) -> None:
        abi = {
            "abi": {
                "exports": {
                    "operations": [
                        {
                            "service": "Knowledge",
                            "name": "search",
                            "kind": "QUERY",
                            "input": "SearchRequest",
                            "output": "",
                        }
                    ]
                }
            }
        }

        with self.assertRaisesRegex(AssertionError, "Incomplete CAR ABI operation signature"):
            VERIFIER._abi_operation_signatures(abi)

    def test_model_and_abi_type_fields_use_the_same_contract_shape(self) -> None:
        fields = [
            {
                "name": "query",
                "type": "string",
                "multiplicity": "1",
                "required": True,
            }
        ]
        metadata = {
            "modelElements": [
                {"kind": "query", "name": "SearchRequest", "fields": fields},
                {"kind": "entity", "name": "Document", "fields": fields},
            ]
        }
        abi = {
            "abi": {
                "exports": {
                    "types": [{"kind": "query", "name": "SearchRequest", "fields": fields}],
                    "entities": [{"name": "Document", "fields": fields}],
                }
            }
        }

        self.assertEqual(
            VERIFIER._model_type_contracts(metadata),
            VERIFIER._abi_type_contracts(abi),
        )

    def test_dependency_contracts_preserve_name_and_abi_range(self) -> None:
        dependencies = [{"name": "textus-foundation", "abiRange": "[1.2.0,2.0.0)"}]

        self.assertEqual(
            VERIFIER._dependency_contracts(dependencies, "project.yaml ABI"),
            {("textus-foundation", "[1.2.0,2.0.0)")},
        )


if __name__ == "__main__":
    unittest.main()
