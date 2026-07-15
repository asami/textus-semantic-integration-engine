from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, ConfigDict
from typing import Any, Dict, List, Optional
import hashlib
import math
import os
import threading

import chromadb
from dataset_lifecycle import (
    VectorCapacityContract,
    collection_records,
    dataset_inventory,
    document_count,
    remove_dataset,
    replace_dataset,
)
from embedding_contract import EmbeddingContract, batches

app = FastAPI(title="Textus SIE KS-14 Chroma Adapter")

persist_dir = os.getenv("SIE_CHROMA_PERSIST_DIR", "/chroma-data")
client = chromadb.PersistentClient(path=persist_dir)
sources: Dict[str, Dict[str, Any]] = {}
rebuild_lock = threading.Lock()
active_rebuilds = 0

embedding_contract = EmbeddingContract(
    protocol_version=os.getenv(
        "SIE_EMBEDDING_PROTOCOL_VERSION",
        "textus.sie.embedding.v1",
    ),
    model=os.getenv("SIE_EMBEDDING_MODEL", "deterministic-sha256-v1"),
    dimensions=int(os.getenv("SIE_EMBEDDING_DIMENSIONS", "128")),
    maximum_batch_size=int(os.getenv("SIE_EMBEDDING_MAXIMUM_BATCH_SIZE", "128")),
    maximum_timeout_seconds=int(
        os.getenv("SIE_EMBEDDING_MAXIMUM_TIMEOUT_SECONDS", "30")
    ),
)
dimension = embedding_contract.dimensions
default_metadata = embedding_contract.collection_metadata({"textus_sie_ks14": True})


class StrictRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")


class EmbeddingRequest(StrictRequest):
    protocolVersion: str
    model: str
    dimensions: int
    requestBatchSize: int
    timeoutSeconds: int


class CapacityRequest(StrictRequest):
    chunkSize: Optional[int] = None
    overlap: Optional[int] = None
    maximumDocumentCharacters: Optional[int] = None
    maximumChunksPerDocument: Optional[int] = None
    maximumDocumentsPerDataset: Optional[int] = None
    maximumChunksPerDataset: Optional[int] = None
    maximumProviderDocuments: Optional[int] = None
    maximumProviderChunks: Optional[int] = None


class SourceRequest(StrictRequest):
    sourceId: str
    title: Optional[str] = None
    uri: Optional[str] = None
    content: str
    mediaType: Optional[str] = None
    metadata: Optional[str] = None


class DocumentRequest(CapacityRequest):
    sourceId: str
    documentId: Optional[str] = None
    title: Optional[str] = None
    uri: Optional[str] = None
    content: Optional[str] = None
    metadata: Optional[str] = None
    embedding: Optional[EmbeddingRequest] = None


class QueryRequest(StrictRequest):
    text: str
    sourceId: Optional[str] = None
    limit: Optional[int] = None
    embedding: Optional[EmbeddingRequest] = None


class RebuildRequest(CapacityRequest):
    sourceId: Optional[str] = None
    batchSize: Optional[int] = None
    maximumConcurrentJobs: Optional[int] = None
    embedding: Optional[EmbeddingRequest] = None


class VectorDocumentRequest(StrictRequest):
    documentId: str
    title: Optional[str] = None
    uri: Optional[str] = None
    content: str
    metadata: Optional[str] = None


class DatasetReplaceRequest(CapacityRequest):
    datasetId: str
    documents: List[VectorDocumentRequest]
    embedding: Optional[EmbeddingRequest] = None


class DatasetRemoveRequest(StrictRequest):
    datasetId: str


class DatasetInspectRequest(StrictRequest):
    datasetId: str


@app.get("/api/v1/heartbeat")
def heartbeat():
    for collection in client.list_collections():
        metadata = getattr(collection, "metadata", None)
        if (metadata or {}).get("textus_sie_ks14"):
            try:
                embedding_contract.validate_collection_metadata(metadata)
            except ValueError as error:
                raise HTTPException(
                    status_code=409,
                    detail="collection embedding identity mismatch",
                ) from error
    return {
        "status": "ok",
        "storage": "chroma-persistent-client",
        "embedding": {
            "protocolVersion": embedding_contract.protocol_version,
            "model": embedding_contract.model,
            "dimensions": embedding_contract.dimensions,
            "maximumBatchSize": embedding_contract.maximum_batch_size,
            "maximumTimeoutSeconds": embedding_contract.maximum_timeout_seconds,
        },
    }


@app.post("/api/v1/collections/{collection}/sources")
def register_source(collection: str, req: SourceRequest):
    sources[req.sourceId] = req.model_dump()
    return {"status": "registered", "sourceId": req.sourceId}


@app.post("/api/v1/collections/{collection}/documents")
def index_document(collection: str, req: DocumentRequest):
    accepted = _accept_embedding(req.embedding)
    capacity = _capacity(req)
    source = sources.get(req.sourceId, {})
    content = req.content or source.get("content") or ""
    document_id = req.documentId or req.sourceId
    chunks = _chunks(content, capacity.chunk_size, capacity.overlap)
    capacity.validate_document(content, len(chunks))
    col = _collection(collection)
    existingids, existingmetadatas = collection_records(
        col,
        {"documentId": document_id},
    )
    datasetids, datasetmetadatas = collection_records(
        col,
        {"sourceId": req.sourceId},
    )
    providerids, providermetadatas = collection_records(col)
    existingdocuments = document_count(existingids, existingmetadatas)
    datasetdocuments = document_count(datasetids, datasetmetadatas)
    providerdocuments = document_count(providerids, providermetadatas)
    projected_dataset_documents = datasetdocuments - existingdocuments + int(bool(chunks))
    projected_dataset_chunks = len(datasetids) - len(existingids) + len(chunks)
    projected_provider_documents = providerdocuments - existingdocuments + int(bool(chunks))
    projected_provider_chunks = len(providerids) - len(existingids) + len(chunks)
    capacity.validate_dataset(projected_dataset_documents, projected_dataset_chunks)
    capacity.validate_provider(projected_provider_documents, projected_provider_chunks)
    ids = [f"{document_id}-{i}" for i, _ in enumerate(chunks)]
    metadata = [{
        "sourceId": req.sourceId,
        "documentId": document_id,
        "title": req.title or source.get("title") or document_id,
        "uri": req.uri or source.get("uri") or "",
        "metadata": req.metadata or source.get("metadata") or "",
    } for _ in chunks]
    embeddings = []
    if chunks:
        for batch in batches(chunks, accepted.request_batch_size):
            embeddings.extend(_embed(text) for text in batch)
    if existingids:
        col.delete(where={"documentId": document_id})
    if chunks:
        col.upsert(
            ids=ids,
            documents=chunks,
            metadatas=metadata,
            embeddings=embeddings,
        )
    return {
        "documentId": document_id,
        "chunkCount": len(chunks),
        "status": "indexed",
        "providerDocumentCount": projected_provider_documents,
        "providerChunkCount": projected_provider_chunks,
        "embedding": accepted.as_dict(),
    }


@app.post("/api/v1/collections/{collection}/query")
def query(collection: str, req: QueryRequest):
    accepted = _accept_embedding(req.embedding)
    col = _collection(collection)
    count = min(max(req.limit or 10, 1), 50)
    queryargs = {
        "query_embeddings": [_embed(req.text)],
        "n_results": count,
    }
    if req.sourceId:
        queryargs["where"] = {"sourceId": req.sourceId}
    result = col.query(**queryargs)
    ids = result.get("ids", [[]])[0]
    docs = result.get("documents", [[]])[0]
    metadatas = result.get("metadatas", [[]])[0]
    distances = result.get("distances", [[]])[0]
    rows = []
    for index, item_id in enumerate(ids):
        metadata = metadatas[index] or {}
        if req.sourceId and metadata.get("sourceId") != req.sourceId:
            continue
        rows.append({
            "id": item_id,
            "documentId": metadata.get("documentId") or collection,
            "sourceId": metadata.get("sourceId") or "unknown",
            "text": docs[index] if index < len(docs) else "",
            "score": _score(distances[index] if index < len(distances) else None),
            "metadata": metadata.get("metadata") or "provider=chroma",
        })
    return {"results": rows, "embedding": accepted.as_dict()}


@app.post("/api/v1/collections/{collection}/rebuild")
def rebuild(collection: str, req: RebuildRequest):
    accepted = _accept_embedding(req.embedding)
    capacity = _capacity(req)
    batch_size = req.batchSize if req.batchSize is not None else 500
    maximum_concurrent_jobs = (
        req.maximumConcurrentJobs
        if req.maximumConcurrentJobs is not None
        else 1
    )
    if batch_size < 1 or batch_size > 10000:
        raise HTTPException(status_code=409, detail="invalid rebuild batch size")
    if maximum_concurrent_jobs < 1 or maximum_concurrent_jobs > 16:
        raise HTTPException(status_code=409, detail="invalid rebuild concurrency")
    if not _admit_rebuild(maximum_concurrent_jobs):
        return {
            "jobId": "ks14-chroma-rebuild-busy",
            "status": "busy",
            "processedCount": 0,
            "embedding": accepted.as_dict(),
        }
    try:
        processed = 0
        selected = [
            (source_id, source)
            for source_id, source in list(sources.items())
            if not req.sourceId or source_id == req.sourceId
        ]
        for batch in batches(selected, batch_size):
            for source_id, source in batch:
                index_document(collection, DocumentRequest(
                    sourceId=source_id,
                    documentId=source_id,
                    title=source.get("title"),
                    uri=source.get("uri"),
                    content=source.get("content"),
                    chunkSize=capacity.chunk_size,
                    overlap=capacity.overlap,
                    maximumDocumentCharacters=capacity.maximum_document_characters,
                    maximumChunksPerDocument=capacity.maximum_chunks_per_document,
                    maximumDocumentsPerDataset=capacity.maximum_documents_per_dataset,
                    maximumChunksPerDataset=capacity.maximum_chunks_per_dataset,
                    maximumProviderDocuments=capacity.maximum_provider_documents,
                    maximumProviderChunks=capacity.maximum_provider_chunks,
                    metadata=source.get("metadata"),
                    embedding=req.embedding,
                ))
                processed += 1
        providerids, providermetadatas = collection_records(_collection(collection))
        return {
            "jobId": "ks14-chroma-rebuild",
            "status": "completed",
            "processedCount": processed,
            "providerDocumentCount": document_count(providerids, providermetadatas),
            "providerChunkCount": len(providerids),
            "embedding": accepted.as_dict(),
        }
    finally:
        _release_rebuild()


@app.post("/api/v1/collections/{collection}/datasets/replace")
def replace_document_dataset(collection: str, req: DatasetReplaceRequest):
    accepted = _accept_embedding(req.embedding)
    capacity = _capacity(req)
    col = _collection(collection)
    count = replace_dataset(
        col,
        req.datasetId,
        [document.model_dump() for document in req.documents],
        _chunks,
        _embed,
        accepted.request_batch_size,
        capacity,
    )
    providerids, providermetadatas = collection_records(col)
    return {
        "status": "replaced",
        "recordCount": count,
        "datasetId": req.datasetId,
        "providerDocumentCount": document_count(providerids, providermetadatas),
        "providerChunkCount": len(providerids),
        "embedding": accepted.as_dict(),
    }


@app.post("/api/v1/collections/{collection}/datasets/remove")
def remove_document_dataset(collection: str, req: DatasetRemoveRequest):
    count = remove_dataset(_collection(collection), req.datasetId)
    return {"status": "removed", "recordCount": count, "datasetId": req.datasetId}


@app.post("/api/v1/collections/{collection}/datasets/inspect")
def inspect_document_dataset(collection: str, req: DatasetInspectRequest):
    return dataset_inventory(_collection(collection), req.datasetId)


def _collection(name: str):
    collection = client.get_or_create_collection(name=name, metadata=default_metadata)
    try:
        embedding_contract.validate_collection_metadata(collection.metadata)
    except ValueError as error:
        raise HTTPException(
            status_code=409,
            detail="collection embedding identity mismatch",
        ) from error
    return collection


def _accept_embedding(request: Optional[EmbeddingRequest]):
    if request is None:
        raise HTTPException(status_code=409, detail="embedding contract is required")
    try:
        return embedding_contract.accept(request.model_dump())
    except ValueError as error:
        raise HTTPException(status_code=409, detail="embedding contract mismatch") from error


def _capacity(request: CapacityRequest) -> VectorCapacityContract:
    try:
        return VectorCapacityContract(
            chunk_size=request.chunkSize if request.chunkSize is not None else 800,
            overlap=request.overlap if request.overlap is not None else 100,
            maximum_document_characters=(
                request.maximumDocumentCharacters
                if request.maximumDocumentCharacters is not None
                else 1048576
            ),
            maximum_chunks_per_document=(
                request.maximumChunksPerDocument
                if request.maximumChunksPerDocument is not None
                else 4096
            ),
            maximum_documents_per_dataset=(
                request.maximumDocumentsPerDataset
                if request.maximumDocumentsPerDataset is not None
                else 10000
            ),
            maximum_chunks_per_dataset=(
                request.maximumChunksPerDataset
                if request.maximumChunksPerDataset is not None
                else 100000
            ),
            maximum_provider_documents=(
                request.maximumProviderDocuments
                if request.maximumProviderDocuments is not None
                else 100000
            ),
            maximum_provider_chunks=(
                request.maximumProviderChunks
                if request.maximumProviderChunks is not None
                else 1000000
            ),
        )
    except ValueError as error:
        raise HTTPException(status_code=409, detail="vector capacity mismatch") from error


def _admit_rebuild(maximum: int) -> bool:
    global active_rebuilds
    with rebuild_lock:
        if active_rebuilds >= maximum:
            return False
        active_rebuilds += 1
        return True


def _release_rebuild() -> None:
    global active_rebuilds
    with rebuild_lock:
        active_rebuilds -= 1


def _chunks(text: str, chunk_size: int, overlap: int) -> List[str]:
    clean = " ".join(text.split())
    if not clean:
        return []
    if len(clean) <= chunk_size:
        return [clean]
    step = max(chunk_size - overlap, 1)
    return [clean[i:i + chunk_size] for i in range(0, len(clean), step)]


def _embed(text: str) -> List[float]:
    values = [0.0] * dimension
    for token in text.lower().split():
        digest = hashlib.sha256(token.encode("utf-8")).digest()
        for index in range(dimension):
            values[index] += digest[index % len(digest)] / 255.0
    norm = math.sqrt(sum(x * x for x in values))
    if norm == 0.0:
        return values
    return [x / norm for x in values]


def _score(distance: Optional[float]) -> Optional[float]:
    if distance is None:
        return None
    return 1.0 / (1.0 + float(distance))
