CREATE TABLE categories (
    id UUID CONSTRAINT pk_categories PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(140) NOT NULL,
    description VARCHAR(1000),
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_categories_slug UNIQUE (slug),
    CONSTRAINT ck_categories_slug_canonical CHECK (slug = lower(btrim(slug)))
);

CREATE TABLE products (
    id UUID CONSTRAINT pk_products PRIMARY KEY,
    category_id UUID NOT NULL,
    sku VARCHAR(80) NOT NULL,
    name VARCHAR(200) NOT NULL,
    description VARCHAR(2000),
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_products_category FOREIGN KEY (category_id)
        REFERENCES categories (id) ON DELETE RESTRICT,
    CONSTRAINT uq_products_sku UNIQUE (sku),
    CONSTRAINT ck_products_sku_canonical CHECK (sku = upper(btrim(sku)))
);

CREATE INDEX ix_products_category ON products (category_id);
