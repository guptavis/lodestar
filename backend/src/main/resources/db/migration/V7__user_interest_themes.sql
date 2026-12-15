CREATE TABLE user_interest_themes (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    liked_themes TEXT NOT NULL DEFAULT '',
    disliked_themes TEXT NOT NULL DEFAULT '',
    feedback_count INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
