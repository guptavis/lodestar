ALTER TABLE users ADD COLUMN ranking_version INT NOT NULL DEFAULT 1;

ALTER TABLE article_scores ADD COLUMN ranking_version INT NOT NULL DEFAULT 1;
CREATE INDEX article_scores_ranking_idx
    ON article_scores (user_id, ranking_version);

ALTER TABLE learning_tracks ADD COLUMN goal_embedding vector(768);
ALTER TABLE learning_tracks ADD COLUMN goal_embedding_model TEXT;
ALTER TABLE learning_tracks ADD COLUMN goal_embedded_at TIMESTAMPTZ;
