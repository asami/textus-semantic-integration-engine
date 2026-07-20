import unittest

from dataset_lifecycle import (
    VectorCapacityContract,
    dataset_inventory,
    remove_dataset,
    replace_dataset,
)


class FakeCollection:
    def __init__(self):
        self.delete_calls = []
        self.upsert_calls = []
        self.existing_ids = ["stale-1", "stale-2"]
        self.existing_metadatas = [
            {
                "datasetId": "urn:textus:sie:bok-components:knowledgehub",
                "sourceId": "urn:textus:sie:bok-components:knowledgehub",
                "documentId": "stale-document",
            },
            {
                "datasetId": "urn:textus:sie:bok-components:knowledgehub",
                "sourceId": "urn:textus:sie:bok-components:knowledgehub",
                "documentId": "stale-document",
            },
        ]

    def delete(self, where):
        self.delete_calls.append(where)

    def get(self, where=None, include=None):
        records = list(zip(self.existing_ids, self.existing_metadatas))
        if where is not None:
            records = [
                (item_id, metadata)
                for item_id, metadata in records
                if all(metadata.get(key) == value for key, value in where.items())
            ]
        return {
            "ids": [item_id for item_id, _ in records],
            "metadatas": [metadata for _, metadata in records],
            "where": where,
            "include": include,
        }

    def upsert(self, **kwargs):
        self.upsert_calls.append(kwargs)


class DatasetLifecycleTest(unittest.TestCase):
    def test_replace_removes_stale_chunks_and_indexes_current_documents(self):
        collection = FakeCollection()
        chunking = []
        documents = [{
            "documentId": "textus-account",
            "title": "Textus Account",
            "uri": "https://example.com/textus-account",
            "content": "signup signin",
            "metadata": "kind=car",
        }]

        count = replace_dataset(
            collection,
            "urn:textus:sie:bok-components:knowledgehub",
            documents,
            lambda text, size, overlap: chunking.append((size, overlap)) or [text],
            lambda _text: [1.0, 0.0],
            capacity=VectorCapacityContract(chunk_size=256, overlap=32),
        )

        self.assertEqual(1, count)
        self.assertEqual([(256, 32)], chunking)
        self.assertEqual(
            [{"datasetId": "urn:textus:sie:bok-components:knowledgehub"}],
            collection.delete_calls,
        )
        self.assertEqual(1, len(collection.upsert_calls))
        upsert = collection.upsert_calls[0]
        self.assertEqual(["signup signin"], upsert["documents"])
        self.assertEqual(
            "urn:textus:sie:bok-components:knowledgehub",
            upsert["metadatas"][0]["sourceId"],
        )
        self.assertEqual(
            "urn:textus:sie:bok-components:knowledgehub",
            upsert["metadatas"][0]["datasetId"],
        )

    def test_rejects_capacity_excess_before_deleting_current_dataset(self):
        collection = FakeCollection()
        documents = [{
            "documentId": "textus-account",
            "content": "x" * 81,
        }]

        with self.assertRaises(ValueError):
            replace_dataset(
                collection,
                "urn:textus:sie:bok-components:knowledgehub",
                documents,
                lambda text, _size, _overlap: [text],
                lambda _text: [1.0, 0.0],
                capacity=VectorCapacityContract(
                    maximum_document_characters=80,
                ),
            )

        self.assertEqual([], collection.delete_calls)
        self.assertEqual([], collection.upsert_calls)

    def test_remove_reports_and_deletes_owned_chunks(self):
        collection = FakeCollection()

        count = remove_dataset(
            collection,
            "urn:textus:sie:bok-components:knowledgehub",
        )

        self.assertEqual(2, count)
        self.assertEqual(
            [{"datasetId": "urn:textus:sie:bok-components:knowledgehub"}],
            collection.delete_calls,
        )

    def test_inventory_reports_exact_owned_document_identities(self):
        collection = FakeCollection()

        inventory = dataset_inventory(
            collection,
            "urn:textus:sie:bok-components:knowledgehub",
        )

        self.assertEqual(
            {
                "datasetId": "urn:textus:sie:bok-components:knowledgehub",
                "documentIds": ["stale-document"],
                "recordCount": 2,
                "metadata": None,
            },
            inventory,
        )


if __name__ == "__main__":
    unittest.main()
