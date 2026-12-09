-- Explicit migration only. No default administrators or published banners.
CREATE TABLE admin_memberships (
  user_id BIGINT NOT NULL PRIMARY KEY,
  active BIT NOT NULL,
  granted_at DATETIME(6) NOT NULL,
  revoked_at DATETIME(6) NULL,
  CONSTRAINT fk_admin_membership_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE banner_write_lock (id INT NOT NULL PRIMARY KEY, CONSTRAINT ck_banner_lock CHECK(id=1)) ENGINE=InnoDB;
INSERT INTO banner_write_lock(id) VALUES(1);

CREATE TABLE banners (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  version BIGINT NOT NULL DEFAULT 1,
  title VARCHAR(80) NOT NULL,
  description VARCHAR(300) NOT NULL,
  image_alt VARCHAR(200) NOT NULL,
  kind VARCHAR(20) NOT NULL,
  target_type VARCHAR(20) NOT NULL,
  target_value VARCHAR(2048) NULL,
  display_order INT NOT NULL,
  enabled BIT NOT NULL DEFAULT b'0',
  starts_at DATETIME(6) NULL,
  ends_at DATETIME(6) NULL,
  first_enabled_at DATETIME(6) NULL,
  archived_at DATETIME(6) NULL,
  current_image_id BIGINT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  KEY ix_banner_live (enabled,archived_at,starts_at,ends_at),
  CONSTRAINT ck_banner_version CHECK(version>0),
  CONSTRAINT ck_banner_order CHECK(display_order BETWEEN 0 AND 999),
  CONSTRAINT ck_banner_kind CHECK(kind IN ('announcement','advertisement')),
  CONSTRAINT ck_banner_target CHECK(target_type IN ('screen','releaseNotes','install','external')),
  CONSTRAINT ck_banner_period CHECK(starts_at IS NULL OR ends_at IS NULL OR starts_at<ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE banner_placements (
  banner_id BIGINT NOT NULL,
  placement VARCHAR(10) NOT NULL,
  PRIMARY KEY(banner_id,placement),
  CONSTRAINT fk_banner_placement FOREIGN KEY(banner_id) REFERENCES banners(id) ON DELETE CASCADE,
  CONSTRAINT ck_banner_placement CHECK(placement IN ('home','daily'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE banner_images (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  banner_id BIGINT NOT NULL,
  storage_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  mime VARCHAR(20) NOT NULL,
  byte_length INT NOT NULL,
  width INT NOT NULL,
  height INT NOT NULL,
  checksum CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  created_at DATETIME(6) NOT NULL,
  UNIQUE KEY uq_banner_image_key(storage_key),
  KEY ix_banner_image_banner(banner_id),
  CONSTRAINT fk_banner_image FOREIGN KEY(banner_id) REFERENCES banners(id),
  CONSTRAINT ck_banner_image_size CHECK(byte_length BETWEEN 1 AND 2097152),
  CONSTRAINT ck_banner_image_dimensions CHECK(width BETWEEN 1 AND 2048 AND height BETWEEN 1 AND 2048),
  CONSTRAINT ck_banner_image_mime CHECK(mime IN ('image/jpeg','image/png'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
ALTER TABLE banners ADD KEY ix_banner_current_image(current_image_id),
  ADD CONSTRAINT fk_banner_current_image FOREIGN KEY(current_image_id) REFERENCES banner_images(id);

CREATE TABLE banner_changes (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  banner_id BIGINT NULL,
  actor_user_id BIGINT NULL,
  action VARCHAR(32) NOT NULL,
  version BIGINT NULL,
  snapshot JSON NOT NULL,
  created_at DATETIME(6) NOT NULL,
  KEY ix_banner_change_page(banner_id,id),
  KEY ix_banner_change_actor(actor_user_id),
  CONSTRAINT fk_banner_change_banner FOREIGN KEY(banner_id) REFERENCES banners(id),
  CONSTRAINT fk_banner_change_actor FOREIGN KEY(actor_user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

ALTER TABLE write_requests DROP CHECK ck_write_requests_operation,
  ADD CONSTRAINT ck_write_requests_operation CHECK(operation IN ('transactions','memos','fixed-payments','cash-flows','budget-items','banners'));
