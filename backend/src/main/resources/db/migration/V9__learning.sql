CREATE TABLE article_questions (
    id BIGSERIAL PRIMARY KEY,
    article_id BIGINT REFERENCES articles(id) ON DELETE SET NULL,
    position SMALLINT NOT NULL CHECK (position >= 0 AND position < 3),
    prompt TEXT NOT NULL,
    options JSONB NOT NULL,
    correct_index SMALLINT NOT NULL CHECK (correct_index BETWEEN 0 AND 3),
    explanation TEXT NOT NULL,
    source_title TEXT,
    source_url TEXT,
    source_excerpt TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (article_id, position)
);
CREATE INDEX article_questions_article_idx ON article_questions (article_id);

CREATE TABLE review_cards (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_id BIGINT NOT NULL REFERENCES article_questions(id) ON DELETE CASCADE,
    state TEXT NOT NULL CHECK (state IN ('LEARNING', 'REVIEW', 'RELEARNING')),
    step INTEGER,
    stability DOUBLE PRECISION,
    difficulty DOUBLE PRECISION,
    due_at TIMESTAMPTZ NOT NULL,
    last_review_at TIMESTAMPTZ,
    reps INTEGER NOT NULL DEFAULT 0,
    lapses INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, question_id)
);
CREATE INDEX review_cards_due_idx ON review_cards (user_id, due_at);

CREATE TABLE review_logs (
    id BIGSERIAL PRIMARY KEY,
    card_id BIGINT NOT NULL REFERENCES review_cards(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_id BIGINT NOT NULL REFERENCES article_questions(id) ON DELETE CASCADE,
    rating SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 4),
    selected_index SMALLINT NOT NULL CHECK (selected_index BETWEEN 0 AND 3),
    correct BOOLEAN NOT NULL,
    reviewed_at TIMESTAMPTZ NOT NULL,
    stability DOUBLE PRECISION,
    difficulty DOUBLE PRECISION,
    due_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX review_logs_user_reviewed_idx ON review_logs (user_id, reviewed_at);

CREATE TABLE article_reading (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    article_id BIGINT NOT NULL REFERENCES articles(id) ON DELETE CASCADE,
    first_read_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_read_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, article_id)
);
CREATE INDEX article_reading_user_last_idx ON article_reading (user_id, last_read_at);
