from dataclasses import dataclass
from typing import Any, Dict, Iterable, List, Sequence, TypeVar


SUPPORTED_PROTOCOL_VERSION = "textus.sie.embedding.v1"
COLLECTION_PROTOCOL_KEY = "textus_sie_embedding_protocol"
COLLECTION_MODEL_KEY = "textus_sie_embedding_model"
COLLECTION_DIMENSIONS_KEY = "textus_sie_embedding_dimensions"
_T = TypeVar("_T")


@dataclass(frozen=True)
class EmbeddingContract:
    protocol_version: str
    model: str
    dimensions: int
    maximum_batch_size: int
    maximum_timeout_seconds: int

    def __post_init__(self) -> None:
        if self.protocol_version != SUPPORTED_PROTOCOL_VERSION:
            raise ValueError("unsupported embedding protocol")
        if (
            not self.model
            or len(self.model) > 256
            or any(
                ord(character) < 32 or 127 <= ord(character) <= 159
                for character in self.model
            )
        ):
            raise ValueError("invalid embedding model identity")
        if self.dimensions < 1 or self.dimensions > 65536:
            raise ValueError("invalid embedding dimensions")
        if self.maximum_batch_size < 1 or self.maximum_batch_size > 2048:
            raise ValueError("invalid embedding batch maximum")
        if self.maximum_timeout_seconds < 1 or self.maximum_timeout_seconds > 300:
            raise ValueError("invalid embedding timeout maximum")

    def accept(self, request: Dict[str, Any]) -> "AcceptedEmbeddingContract":
        try:
            accepted = AcceptedEmbeddingContract(
                protocol_version=str(request.get("protocolVersion") or ""),
                model=str(request.get("model") or ""),
                dimensions=int(request.get("dimensions") or 0),
                request_batch_size=int(request.get("requestBatchSize") or 0),
                timeout_seconds=int(request.get("timeoutSeconds") or 0),
            )
        except (TypeError, ValueError) as error:
            raise ValueError("invalid embedding contract") from error
        if (
            accepted.protocol_version != self.protocol_version
            or accepted.model != self.model
            or accepted.dimensions != self.dimensions
            or accepted.request_batch_size < 1
            or accepted.request_batch_size > self.maximum_batch_size
            or accepted.timeout_seconds < 1
            or accepted.timeout_seconds > self.maximum_timeout_seconds
        ):
            raise ValueError("embedding contract mismatch")
        return accepted

    def collection_metadata(
        self,
        base: Dict[str, Any] | None = None,
    ) -> Dict[str, Any]:
        return {
            **(base or {}),
            COLLECTION_PROTOCOL_KEY: self.protocol_version,
            COLLECTION_MODEL_KEY: self.model,
            COLLECTION_DIMENSIONS_KEY: self.dimensions,
        }

    def validate_collection_metadata(self, metadata: Dict[str, Any] | None) -> None:
        actual = metadata or {}
        if (
            actual.get(COLLECTION_PROTOCOL_KEY) != self.protocol_version
            or actual.get(COLLECTION_MODEL_KEY) != self.model
            or actual.get(COLLECTION_DIMENSIONS_KEY) != self.dimensions
        ):
            raise ValueError("collection embedding identity mismatch")


@dataclass(frozen=True)
class AcceptedEmbeddingContract:
    protocol_version: str
    model: str
    dimensions: int
    request_batch_size: int
    timeout_seconds: int

    def as_dict(self) -> Dict[str, Any]:
        return {
            "protocolVersion": self.protocol_version,
            "model": self.model,
            "dimensions": self.dimensions,
            "requestBatchSize": self.request_batch_size,
            "timeoutSeconds": self.timeout_seconds,
        }


def batches(values: Sequence[_T], size: int) -> Iterable[List[_T]]:
    for offset in range(0, len(values), size):
        yield list(values[offset:offset + size])
