-- Run only against an empty, disposable CI database.
SET NAMES utf8mb4;

CREATE TABLE `user` (
  id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(255) NOT NULL UNIQUE,
  password VARCHAR(255) NOT NULL,
  role VARCHAR(32) DEFAULT 'employee',
  display_name VARCHAR(64) DEFAULT '',
  signature VARCHAR(512) DEFAULT '',
  avatar_url VARCHAR(512) DEFAULT '',
  email VARCHAR(128) DEFAULT '',
  department VARCHAR(64) DEFAULT '',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Public fixture credentials, valid only in the disposable database.
INSERT INTO `user` (username, password, role, display_name)
VALUES ('ci_order', 'ci_order_fixture', 'employee', 'CI order tester');

CREATE TABLE learning_product (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  run_id VARCHAR(64) NOT NULL,
  name VARCHAR(255) NOT NULL,
  stock INT NOT NULL,
  CONSTRAINT chk_learning_stock CHECK (stock >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE learning_order (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  run_id VARCHAR(64) NOT NULL,
  user_id INT NOT NULL,
  product_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  idempotency_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  status VARCHAR(32) NOT NULL,
  UNIQUE KEY uk_learning_user_key (user_id, idempotency_key),
  KEY idx_learning_order_product (product_id),
  CONSTRAINT fk_learning_product FOREIGN KEY (product_id) REFERENCES learning_product(id),
  CONSTRAINT fk_learning_user FOREIGN KEY (user_id) REFERENCES `user`(id),
  CONSTRAINT chk_learning_quantity CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
