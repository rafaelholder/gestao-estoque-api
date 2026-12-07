-- A busca de produtos usa "sku ILIKE '%termo%'" além do nome. O índice único do SKU (B-tree)
-- não atende busca por trecho; o trigram atende os dois lados do OR (BitmapOr).
-- Medição em docs/arquitetura.md.
CREATE INDEX produto_sku_trgm_idx ON produto USING gin (sku gin_trgm_ops);
