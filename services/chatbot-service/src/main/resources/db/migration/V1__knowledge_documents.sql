CREATE TABLE knowledge_documents (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 title VARCHAR(200) NOT NULL,
 description VARCHAR(2000) NOT NULL,
 filename VARCHAR(255) NOT NULL,
 content_type VARCHAR(100) NOT NULL,
 file_size BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL,
 error_message VARCHAR(500),
 deletion_requested BOOLEAN NOT NULL DEFAULT FALSE,
 embedding_model VARCHAR(100),
 embedding_dimensions INT,
 indexed_collection VARCHAR(200),
 worker_owner VARCHAR(36),
 lease_until TIMESTAMP,
 chunk_count INT NOT NULL,
 created_at TIMESTAMP NOT NULL,
 updated_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_knowledge_status ON knowledge_documents(status, id);
CREATE TABLE knowledge_content (
 document_id BIGINT PRIMARY KEY,
 file_bytes LONGBLOB NOT NULL,
 extracted_text LONGTEXT NOT NULL,
 CONSTRAINT fk_knowledge_content FOREIGN KEY(document_id) REFERENCES knowledge_documents(id) ON DELETE CASCADE
);
CREATE TABLE knowledge_chunks (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 document_id BIGINT NOT NULL,
 chunk_index INT NOT NULL,
 chunk_text TEXT NOT NULL,
 CONSTRAINT fk_knowledge_chunks FOREIGN KEY(document_id) REFERENCES knowledge_documents(id) ON DELETE CASCADE,
 CONSTRAINT uq_knowledge_chunk UNIQUE(document_id, chunk_index)
);
