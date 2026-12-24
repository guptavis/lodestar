CREATE TABLE user_memory_settings (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    learn_from_feedback BOOLEAN NOT NULL DEFAULT TRUE,
    learn_from_reading BOOLEAN NOT NULL DEFAULT TRUE,
    learn_from_chat BOOLEAN NOT NULL DEFAULT TRUE,
    learn_from_review BOOLEAN NOT NULL DEFAULT TRUE,
    weekly_reflection BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE user_memories (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category TEXT NOT NULL CHECK (category IN ('preference', 'goal', 'constraint', 'learning')),
    content TEXT NOT NULL,
    source TEXT NOT NULL CHECK (source IN ('manual', 'feedback', 'reading', 'chat', 'review', 'synthesis')),
    confidence REAL NOT NULL DEFAULT 0.7 CHECK (confidence >= 0 AND confidence <= 1),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_reinforced_at TIMESTAMPTZ
);
CREATE INDEX user_memories_user_idx ON user_memories (user_id, updated_at DESC, id DESC);

CREATE TABLE user_memory_state (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    dirty BOOLEAN NOT NULL DEFAULT FALSE,
    first_event_at TIMESTAMPTZ,
    last_event_at TIMESTAMPTZ,
    last_consolidated_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
