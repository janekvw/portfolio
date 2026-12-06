-- Site search suggests a correction ("did you mean ...?") for a query without results
-- by comparing its words with known words using trigram similarity.
-- pg_trgm is a trusted extension, so the database owner can create it. Azure Database
-- for PostgreSQL additionally requires listing it in the azure.extensions parameter.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
