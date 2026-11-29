-- PostgreSQL only (H2 has no such extension, so this folder is not loaded by the default profile).
-- pgvector adds the VECTOR column type and similarity operators used for RAG over guideline documents.
CREATE EXTENSION IF NOT EXISTS vector;
