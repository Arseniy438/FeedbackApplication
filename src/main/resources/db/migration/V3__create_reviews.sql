CREATE TABLE reviews (
    id UUID CONSTRAINT pk_reviews PRIMARY KEY,
    user_id UUID NOT NULL,
    product_id UUID NOT NULL,
    rating SMALLINT NOT NULL,
    title VARCHAR(200),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL,
    CONSTRAINT fk_reviews_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_reviews_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT ck_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_reviews_content_length CHECK (char_length(content) BETWEEN 1 AND 4000)
);

CREATE UNIQUE INDEX uq_reviews_user_product_active
    ON reviews (user_id, product_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_reviews_active_created
    ON reviews (created_at DESC, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX ix_reviews_active_product_created
    ON reviews (product_id, created_at DESC, id DESC) WHERE deleted_at IS NULL;
