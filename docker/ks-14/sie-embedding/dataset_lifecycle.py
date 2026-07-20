from dataclasses import dataclass
from hashlib import sha256
from typing import Any, Callable, Dict, List, Optional, Tuple


@dataclass(frozen=True)
class VectorCapacityContract:
    chunk_size: int = 800
    overlap: int = 100
    maximum_document_characters: int = 1048576
    maximum_chunks_per_document: int = 4096
    maximum_documents_per_dataset: int = 10000
    maximum_chunks_per_dataset: int = 100000
    maximum_provider_documents: int = 100000
    maximum_provider_chunks: int = 1000000

    def __post_init__(self) -> None:
        if self.chunk_size < 80 or self.chunk_size > 32768:
            raise ValueError("invalid chunk size")
        if self.overlap < 0 or self.overlap > 8192 or self.overlap >= self.chunk_size:
            raise ValueError("invalid chunk overlap")
        limits = (
            self.maximum_document_characters,
            self.maximum_chunks_per_document,
            self.maximum_documents_per_dataset,
            self.maximum_chunks_per_dataset,
            self.maximum_provider_documents,
            self.maximum_provider_chunks,
        )
        if any(value < 1 for value in limits):
            raise ValueError("capacity limits must be positive")
        if self.maximum_document_characters < 80:
            raise ValueError("document capacity is below the supported minimum")
        if self.maximum_document_characters > 16777216:
            raise ValueError("document capacity exceeds the absolute maximum")
        if self.maximum_chunks_per_document > 65536:
            raise ValueError("document chunk capacity exceeds the absolute maximum")
        if self.maximum_documents_per_dataset > 1000000:
            raise ValueError("dataset document capacity exceeds the absolute maximum")
        if self.maximum_chunks_per_dataset > 10000000:
            raise ValueError("dataset chunk capacity exceeds the absolute maximum")
        if self.maximum_provider_documents > 10000000:
            raise ValueError("provider document capacity exceeds the absolute maximum")
        if self.maximum_provider_chunks > 100000000:
            raise ValueError("provider chunk capacity exceeds the absolute maximum")
        if self.maximum_documents_per_dataset > self.maximum_provider_documents:
            raise ValueError("dataset document capacity exceeds provider capacity")
        if self.maximum_chunks_per_dataset > self.maximum_provider_chunks:
            raise ValueError("dataset chunk capacity exceeds provider capacity")

    def validate_document(self, content: str, chunk_count: int) -> None:
        if len(content) > self.maximum_document_characters:
            raise ValueError("document character capacity exceeded")
        if chunk_count > self.maximum_chunks_per_document:
            raise ValueError("document chunk capacity exceeded")

    def validate_dataset(self, document_count: int, chunk_count: int) -> None:
        if document_count > self.maximum_documents_per_dataset:
            raise ValueError("dataset document capacity exceeded")
        if chunk_count > self.maximum_chunks_per_dataset:
            raise ValueError("dataset chunk capacity exceeded")

    def validate_provider(self, document_count: int, chunk_count: int) -> None:
        if document_count > self.maximum_provider_documents:
            raise ValueError("provider document capacity exceeded")
        if chunk_count > self.maximum_provider_chunks:
            raise ValueError("provider chunk capacity exceeded")


def replace_dataset(
    collection: Any,
    dataset_id: str,
    documents: List[Dict[str, Any]],
    chunker: Callable[[str, int, int], List[str]],
    embedder: Callable[[str], List[float]],
    embedding_batch_size: int = 128,
    capacity: Optional[VectorCapacityContract] = None,
    dataset_metadata: Optional[str] = None,
) -> int:
    effectivecapacity = capacity or VectorCapacityContract()
    ids: List[str] = []
    texts: List[str] = []
    metadatas: List[Dict[str, Any]] = []
    embeddings: List[List[float]] = []
    indexed_documents = 0
    documentids = set()

    for document in documents:
        document_id = document["documentId"]
        if document_id in documentids:
            raise ValueError("duplicate document identity")
        documentids.add(document_id)
        content = document.get("content") or ""
        chunks = chunker(
            content,
            effectivecapacity.chunk_size,
            effectivecapacity.overlap,
        )
        effectivecapacity.validate_document(content, len(chunks))
        if chunks:
            indexed_documents += 1
        for index, text in enumerate(chunks):
            ids.append(_chunk_id(dataset_id, document_id, index))
            texts.append(text)
            metadatas.append({
                "datasetId": dataset_id,
                "sourceId": document.get("sourceId") or dataset_id,
                "datasetMetadata": dataset_metadata or "",
                "documentId": document_id,
                "title": document.get("title") or document_id,
                "uri": document.get("uri") or "",
                "metadata": document.get("metadata") or "",
            })

    effectivecapacity.validate_dataset(indexed_documents, len(ids))
    existingids, existingmetadatas = collection_records(
        collection,
        {"datasetId": dataset_id},
    )
    providerids, providermetadatas = collection_records(collection)
    existingdocuments = document_count(existingids, existingmetadatas)
    providerdocuments = document_count(providerids, providermetadatas)
    effectivecapacity.validate_provider(
        providerdocuments - existingdocuments + indexed_documents,
        len(providerids) - len(existingids) + len(ids),
    )

    for offset in range(0, len(texts), embedding_batch_size):
        embeddings.extend(
            embedder(text)
            for text in texts[offset:offset + embedding_batch_size]
        )

    collection.delete(where={"datasetId": dataset_id})
    if ids:
        collection.upsert(
            ids=ids,
            documents=texts,
            metadatas=metadatas,
            embeddings=embeddings,
        )
    return indexed_documents


def collection_records(
    collection: Any,
    where: Optional[Dict[str, Any]] = None,
) -> Tuple[List[str], List[Dict[str, Any]]]:
    arguments: Dict[str, Any] = {"include": ["metadatas"]}
    if where is not None:
        arguments["where"] = where
    result = collection.get(**arguments)
    ids = list(result.get("ids") or [])
    metadatas = list(result.get("metadatas") or [])
    if len(metadatas) < len(ids):
        metadatas.extend({} for _ in range(len(ids) - len(metadatas)))
    return ids, metadatas


def document_count(
    ids: List[str],
    metadatas: List[Dict[str, Any]],
) -> int:
    identities = {
        (metadata or {}).get("documentId") or item_id
        for item_id, metadata in zip(ids, metadatas)
    }
    return len(identities)


def dataset_inventory(collection: Any, dataset_id: str) -> Dict[str, Any]:
    ids, metadatas = collection_records(
        collection,
        {"datasetId": dataset_id},
    )
    document_ids = sorted({
        metadata.get("documentId")
        for metadata in metadatas
        if metadata and metadata.get("documentId")
    })
    dataset_metadata = next((
        metadata.get("datasetMetadata")
        for metadata in metadatas
        if metadata and metadata.get("datasetMetadata")
    ), None)
    return {
        "datasetId": dataset_id,
        "documentIds": document_ids,
        "recordCount": len(ids),
        "metadata": dataset_metadata,
    }


def remove_dataset(collection: Any, dataset_id: str) -> int:
    existing = collection.get(where={"datasetId": dataset_id})
    ids = existing.get("ids") or []
    collection.delete(where={"datasetId": dataset_id})
    return len(ids)


def _chunk_id(dataset_id: str, document_id: str, index: int) -> str:
    source = f"{dataset_id}\n{document_id}\n{index}".encode("utf-8")
    return f"bok-component-{sha256(source).hexdigest()}"
