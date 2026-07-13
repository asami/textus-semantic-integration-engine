from fastapi import FastAPI
from pydantic import BaseModel
from typing import Any, Dict, List, Optional
import hashlib
import math
import os

import chromadb
from dataset_lifecycle import remove_dataset, replace_dataset

app = FastAPI(title="Textus SIE KS-14 Chroma Adapter")

persist_dir = os.getenv("SIE_CHROMA_PERSIST_DIR", "/chroma-data")
client = chromadb.PersistentClient(path=persist_dir)
sources: Dict[str, Dict[str, Any]] = {}

dimension = 128
default_metadata = {"textus_sie_ks14": True}


class SourceRequest(BaseModel):
    sourceId: str
    title: Optional[str] = None
    uri: Optional[str] = None
    content: str
    mediaType: Optional[str] = None
    metadata: Optional[str] = None


class DocumentRequest(BaseModel):
    sourceId: str
    documentId: Optional[str] = None
    title: Optional[str] = None
    uri: Optional[str] = None
    content: Optional[str] = None
    chunkSize: Optional[int] = None
    overlap: Optional[int] = None
    metadata: Optional[str] = None


class QueryRequest(BaseModel):
    text: str
    sourceId: Optional[str] = None
    limit: Optional[int] = None


class RebuildRequest(BaseModel):
    sourceId: Optional[str] = None
    chunkSize: Optional[int] = None
    overlap: Optional[int] = None


class VectorDocumentRequest(BaseModel):
    documentId: str
    title: Optional[str] = None
    uri: Optional[str] = None
    content: str
    metadata: Optional[str] = None


class DatasetReplaceRequest(BaseModel):
    datasetId: str
    documents: List[VectorDocumentRequest]


class DatasetRemoveRequest(BaseModel):
    datasetId: str


@app.get("/api/v1/heartbeat")
def heartbeat():
    client.list_collections()
    return {"status": "ok", "storage": "chroma-persistent-client"}


@app.post("/api/v1/collections/{collection}/sources")
def register_source(collection: str, req: SourceRequest):
    sources[req.sourceId] = req.model_dump()
    return {"status": "registered", "sourceId": req.sourceId}


@app.post("/api/v1/collections/{collection}/documents")
def index_document(collection: str, req: DocumentRequest):
    source = sources.get(req.sourceId, {})
    content = req.content or source.get("content") or ""
    document_id = req.documentId or req.sourceId
    chunks = _chunks(content, req.chunkSize or 800, req.overlap or 80)
    col = _collection(collection)
    if chunks:
        ids = [f"{document_id}-{i}" for i, _ in enumerate(chunks)]
        metadata = [{
            "sourceId": req.sourceId,
            "documentId": document_id,
            "title": req.title or source.get("title") or document_id,
            "uri": req.uri or source.get("uri") or "",
            "metadata": req.metadata or source.get("metadata") or "",
        } for _ in chunks]
        col.upsert(
            ids=ids,
            documents=chunks,
            metadatas=metadata,
            embeddings=[_embed(x) for x in chunks],
        )
    return {"documentId": document_id, "chunkCount": len(chunks), "status": "indexed"}


@app.post("/api/v1/collections/{collection}/query")
def query(collection: str, req: QueryRequest):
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
    return {"results": rows}


@app.post("/api/v1/collections/{collection}/rebuild")
def rebuild(collection: str, req: RebuildRequest):
    processed = 0
    for source_id, source in list(sources.items()):
        if req.sourceId and source_id != req.sourceId:
            continue
        index_document(collection, DocumentRequest(
            sourceId=source_id,
            documentId=source_id,
            title=source.get("title"),
            uri=source.get("uri"),
            content=source.get("content"),
            chunkSize=req.chunkSize,
            overlap=req.overlap,
            metadata=source.get("metadata"),
        ))
        processed += 1
    return {"jobId": "ks14-chroma-rebuild", "status": "completed", "processedCount": processed}


@app.post("/api/v1/collections/{collection}/datasets/replace")
def replace_document_dataset(collection: str, req: DatasetReplaceRequest):
    count = replace_dataset(
        _collection(collection),
        req.datasetId,
        [document.model_dump() for document in req.documents],
        _chunks,
        _embed,
    )
    return {"status": "replaced", "recordCount": count, "datasetId": req.datasetId}


@app.post("/api/v1/collections/{collection}/datasets/remove")
def remove_document_dataset(collection: str, req: DatasetRemoveRequest):
    count = remove_dataset(_collection(collection), req.datasetId)
    return {"status": "removed", "recordCount": count, "datasetId": req.datasetId}


def _collection(name: str):
    return client.get_or_create_collection(name=name, metadata=default_metadata)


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
