from hashlib import sha256
from typing import Any, Callable, Dict, List


def replace_dataset(
    collection: Any,
    dataset_id: str,
    documents: List[Dict[str, Any]],
    chunker: Callable[[str, int, int], List[str]],
    embedder: Callable[[str], List[float]],
) -> int:
    collection.delete(where={"datasetId": dataset_id})
    ids: List[str] = []
    texts: List[str] = []
    metadatas: List[Dict[str, Any]] = []
    embeddings: List[List[float]] = []
    indexed_documents = 0

    for document in documents:
        document_id = document["documentId"]
        chunks = chunker(document.get("content") or "", 800, 80)
        if chunks:
            indexed_documents += 1
        for index, text in enumerate(chunks):
            ids.append(_chunk_id(dataset_id, document_id, index))
            texts.append(text)
            metadatas.append({
                "datasetId": dataset_id,
                "sourceId": dataset_id,
                "documentId": document_id,
                "title": document.get("title") or document_id,
                "uri": document.get("uri") or "",
                "metadata": document.get("metadata") or "",
            })
            embeddings.append(embedder(text))

    if ids:
        collection.upsert(
            ids=ids,
            documents=texts,
            metadatas=metadatas,
            embeddings=embeddings,
        )
    return indexed_documents


def remove_dataset(collection: Any, dataset_id: str) -> int:
    existing = collection.get(where={"datasetId": dataset_id})
    ids = existing.get("ids") or []
    collection.delete(where={"datasetId": dataset_id})
    return len(ids)


def _chunk_id(dataset_id: str, document_id: str, index: int) -> str:
    source = f"{dataset_id}\n{document_id}\n{index}".encode("utf-8")
    return f"bok-component-{sha256(source).hexdigest()}"
