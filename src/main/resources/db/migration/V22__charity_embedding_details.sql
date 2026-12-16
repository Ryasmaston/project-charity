-- What a suggested pie shows about each charity (the editor's preview), loaded with the vectors from the same CSV
-- (scripts/embeddings): the trustees' activities text from the register extract, and its What/Who classifications
-- as short names, e.g. "Animals, Children and young people". Null for rows loaded before this migration.
ALTER TABLE charity_embeddings
  ADD COLUMN IF NOT EXISTS activities TEXT,
  ADD COLUMN IF NOT EXISTS tags TEXT;
