ALTER TABLE feedback DROP CONSTRAINT feedback_action_check;
ALTER TABLE feedback ADD CONSTRAINT feedback_action_check
    CHECK (action IN ('like', 'dislike', 'hide'));
