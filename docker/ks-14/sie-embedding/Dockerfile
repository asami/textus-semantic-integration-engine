FROM python:3.11-slim

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    curl \
    gcc \
    g++ \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt /app/requirements.txt
RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir -r /app/requirements.txt

COPY chroma_adapter.py /app/chroma_adapter.py
COPY dataset_lifecycle.py /app/dataset_lifecycle.py
COPY embedding_contract.py /app/embedding_contract.py

EXPOSE 8081

CMD ["uvicorn", "chroma_adapter:app", "--host", "0.0.0.0", "--port", "8081"]
