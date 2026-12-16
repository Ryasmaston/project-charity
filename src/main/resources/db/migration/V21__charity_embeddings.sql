-- Experimental pie generator: one vector per charity, embedding its name, activities text and classifications.
-- Made offline and loaded with psql \copy (scripts/embeddings/README.md), not by the app. Keyed on the registered
-- number, not charities.id, so the same file loads into every database; no FK, because the register import adds
-- and removes charities on its own schedule. Queries join to charities on charity_number.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE charity_embeddings (
  charity_number BIGINT PRIMARY KEY,
  -- the Voyage model that made it; the user's paragraph must be embedded with the same one (VoyageClient)
  model TEXT NOT NULL,
  embedding halfvec(512) NOT NULL
);

CREATE INDEX charity_embeddings_embedding_idx ON charity_embeddings USING hnsw (embedding halfvec_cosine_ops);
