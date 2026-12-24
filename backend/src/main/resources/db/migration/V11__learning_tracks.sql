CREATE TABLE learning_tracks (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    goal TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX learning_tracks_user_idx ON learning_tracks (user_id, created_at DESC, id DESC);

CREATE TABLE learning_track_items (
    id BIGSERIAL PRIMARY KEY,
    track_id BIGINT NOT NULL REFERENCES learning_tracks(id) ON DELETE CASCADE,
    article_id BIGINT REFERENCES articles(id) ON DELETE SET NULL,
    title TEXT NOT NULL,
    link TEXT,
    source TEXT,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (track_id, article_id)
);
CREATE INDEX learning_track_items_track_idx ON learning_track_items (track_id, created_at, id);
CREATE INDEX learning_track_items_article_idx ON learning_track_items (article_id);
