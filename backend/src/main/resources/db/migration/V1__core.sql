-- Knowledge base, AI configurations and AI calls. Money is stored in micro-dollars (integers).

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS unaccent;

-- Portuguese search that ignores accents, because customers often leave them out.
CREATE TEXT SEARCH CONFIGURATION portuguese_unaccent (COPY = portuguese);
ALTER TEXT SEARCH CONFIGURATION portuguese_unaccent
    ALTER MAPPING FOR hword, hword_part, word WITH unaccent, portuguese_stem;

CREATE TABLE kb_article (
    id      text PRIMARY KEY,
    title   text NOT NULL,
    type    text NOT NULL CHECK (type IN ('FAQ', 'DOC')),
    content text NOT NULL
);

-- id, content, metadata and embedding are the columns Spring AI's PgVectorStore expects.
CREATE TABLE kb_chunk (
    id          uuid PRIMARY KEY,
    content     text NOT NULL,
    metadata    json NOT NULL,
    embedding   vector(1024) NOT NULL,
    content_tsv tsvector GENERATED ALWAYS AS (to_tsvector('portuguese_unaccent', content)) STORED
);

CREATE INDEX kb_chunk_content_tsv ON kb_chunk USING gin (content_tsv);

-- Immutable: any change creates another row.
CREATE TABLE ai_config (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             text NOT NULL UNIQUE,
    provider         text NOT NULL,
    model            text NOT NULL,
    reasoning_effort text NOT NULL,
    hosting_provider text,
    prompt_version   text NOT NULL,
    retrieval        text NOT NULL CHECK (retrieval IN ('VECTOR', 'TEXT')),
    top_k            integer NOT NULL CHECK (top_k > 0),
    min_score        double precision NOT NULL CHECK (min_score BETWEEN 0 AND 1),
    created_at       timestamptz NOT NULL DEFAULT now()
);

-- One row per attempt. analysis_id gets its foreign key in V2, with the analysis table.
CREATE TABLE ai_call (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    analysis_id    bigint,
    purpose        text NOT NULL CHECK (purpose IN ('ANALYSIS', 'VERIFICATION', 'EMBEDDING', 'JUDGE')),
    provider       text NOT NULL,
    model          text NOT NULL,
    status         text NOT NULL CHECK (status IN ('RESERVED', 'OK', 'FAILED')),
    failure_reason text,
    input_tokens   integer,
    output_tokens  integer,
    duration_ms    bigint,
    reserved_cost  bigint NOT NULL CHECK (reserved_cost >= 0),
    actual_cost    bigint CHECK (actual_cost >= 0),
    created_at     timestamptz NOT NULL DEFAULT now(),
    CHECK (status <> 'FAILED' OR failure_reason IS NOT NULL)
);

-- The monthly spending sum filters by date.
CREATE INDEX ai_call_created_at ON ai_call (created_at);
