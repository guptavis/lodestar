CREATE TABLE practice_attempts (
    id BIGSERIAL PRIMARY KEY,
    card_id BIGINT NOT NULL REFERENCES review_cards(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_id BIGINT NOT NULL REFERENCES article_questions(id) ON DELETE CASCADE,
    selected_index SMALLINT NOT NULL CHECK (selected_index BETWEEN 0 AND 3),
    correct BOOLEAN NOT NULL,
    practiced_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX practice_attempts_user_practiced_idx
    ON practice_attempts (user_id, practiced_at DESC);
CREATE INDEX practice_attempts_user_question_idx
    ON practice_attempts (user_id, question_id, practiced_at DESC);
