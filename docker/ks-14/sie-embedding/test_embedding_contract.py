import unittest

from embedding_contract import EmbeddingContract


class EmbeddingContractTest(unittest.TestCase):
    def setUp(self):
        self.contract = EmbeddingContract(
            "textus.sie.embedding.v1",
            "deterministic-sha256-v1",
            128,
            64,
            20,
        )

    def test_accepts_exact_identity_with_bounded_execution_values(self):
        accepted = self.contract.accept({
            "protocolVersion": "textus.sie.embedding.v1",
            "model": "deterministic-sha256-v1",
            "dimensions": 128,
            "requestBatchSize": 32,
            "timeoutSeconds": 10,
        })

        self.assertEqual(32, accepted.request_batch_size)
        self.assertEqual(10, accepted.timeout_seconds)

    def test_rejects_identity_mismatch_and_execution_excess(self):
        requests = [
            {
                "protocolVersion": "textus.sie.embedding.v2",
                "model": "deterministic-sha256-v1",
                "dimensions": 128,
                "requestBatchSize": 32,
                "timeoutSeconds": 10,
            },
            {
                "protocolVersion": "textus.sie.embedding.v1",
                "model": "another-model",
                "dimensions": 128,
                "requestBatchSize": 32,
                "timeoutSeconds": 10,
            },
            {
                "protocolVersion": "textus.sie.embedding.v1",
                "model": "deterministic-sha256-v1",
                "dimensions": 384,
                "requestBatchSize": 65,
                "timeoutSeconds": 21,
            },
        ]

        for request in requests:
            with self.assertRaises(ValueError):
                self.contract.accept(request)

    def test_binds_persistent_collection_to_embedding_identity(self):
        metadata = self.contract.collection_metadata({"textus_sie_ks14": True})

        self.contract.validate_collection_metadata(metadata)
        self.assertEqual(
            "deterministic-sha256-v1",
            metadata["textus_sie_embedding_model"],
        )
        with self.assertRaises(ValueError):
            self.contract.validate_collection_metadata({"textus_sie_ks14": True})
        with self.assertRaises(ValueError):
            self.contract.validate_collection_metadata({
                **metadata,
                "textus_sie_embedding_model": "another-model",
            })

    def test_rejects_control_characters_in_provider_model_identity(self):
        with self.assertRaises(ValueError):
            EmbeddingContract(
                "textus.sie.embedding.v1",
                "model\nidentity",
                128,
                64,
                20,
            )


if __name__ == "__main__":
    unittest.main()
