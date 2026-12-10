ALTER TABLE banners
    ADD COLUMN background_color CHAR(7) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '#fff4df',
    ADD CONSTRAINT ck_banner_background_color CHECK (REGEXP_LIKE(background_color, '^#[0-9a-f]{6}$', 'c'));
