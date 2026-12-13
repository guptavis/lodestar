CREATE TABLE user_interests (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    term TEXT NOT NULL,
    weight REAL NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, term)
);

CREATE INDEX user_interests_user_idx ON user_interests (user_id);
