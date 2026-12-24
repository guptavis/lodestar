CREATE TABLE weekly_syntheses (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    week_start DATE NOT NULL,
    synthesis JSONB NOT NULL,
    source_count INT NOT NULL CHECK (source_count >= 0),
    model TEXT,
    generated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, week_start)
);
CREATE INDEX weekly_syntheses_user_week_idx ON weekly_syntheses (user_id, week_start);
