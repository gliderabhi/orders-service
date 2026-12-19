DROP PROCEDURE IF EXISTS sv_exec;
DROP PROCEDURE IF EXISTS sv_add_column;
DROP PROCEDURE IF EXISTS sv_drop_single_unique;
DROP PROCEDURE IF EXISTS sv_add_unique;
DROP PROCEDURE IF EXISTS sv_to_decimal;

DELIMITER //

CREATE PROCEDURE sv_exec(IN stmt TEXT)
BEGIN
  SET @sv_sql = stmt;
  PREPARE s FROM @sv_sql;
  EXECUTE s;
  DEALLOCATE PREPARE s;
END //

CREATE PROCEDURE sv_add_column(IN t VARCHAR(64), IN c VARCHAR(64), IN ddl TEXT)
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = t)
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = t AND column_name = c) THEN
    CALL sv_exec(CONCAT('ALTER TABLE `', t, '` ADD COLUMN `', c, '` ', ddl));
  END IF;
END //

CREATE PROCEDURE sv_drop_single_unique(IN t VARCHAR(64), IN c VARCHAR(64))
BEGIN
  DECLARE done INT DEFAULT 0;
  DECLARE idx VARCHAR(128);
  DECLARE cur CURSOR FOR
    SELECT index_name FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = t AND non_unique = 0 AND index_name <> 'PRIMARY'
    GROUP BY index_name HAVING COUNT(*) = 1 AND MAX(column_name) = c;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;
  OPEN cur;
  read_loop: LOOP
    FETCH cur INTO idx;
    IF done = 1 THEN LEAVE read_loop; END IF;
    CALL sv_exec(CONCAT('ALTER TABLE `', t, '` DROP INDEX `', idx, '`'));
  END LOOP;
  CLOSE cur;
END //

CREATE PROCEDURE sv_add_unique(IN t VARCHAR(64), IN idx VARCHAR(64), IN cols VARCHAR(255), IN group_cols VARCHAR(255))
BEGIN
  DECLARE dups BIGINT DEFAULT 0;
  IF NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = t AND index_name = idx) THEN
    SET @sv_dups = 0;
    CALL sv_exec(CONCAT('SELECT COUNT(*) INTO @sv_dups FROM (SELECT 1 FROM `', t, '` WHERE ', group_cols, ' GROUP BY ', cols, ' HAVING COUNT(*) > 1) d'));
    IF @sv_dups = 0 THEN
      CALL sv_exec(CONCAT('ALTER TABLE `', t, '` ADD UNIQUE INDEX `', idx, '` (', cols, ')'));
    END IF;
  END IF;
END //

CREATE PROCEDURE sv_to_decimal(IN t VARCHAR(64), IN c VARCHAR(64), IN newtype VARCHAR(32))
BEGIN
  DECLARE nullable VARCHAR(3);
  SELECT is_nullable INTO nullable FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = t AND column_name = c AND data_type = 'double' LIMIT 1;
  IF nullable IS NOT NULL THEN
    CALL sv_exec(CONCAT('ALTER TABLE `', t, '` MODIFY COLUMN `', c, '` ', newtype, IF(nullable = 'NO', ' NOT NULL DEFAULT 0', ' NULL')));
  END IF;
END //

DELIMITER ;

CALL sv_add_column('customers', 'dealer_id', 'BIGINT NULL');
CALL sv_add_column('vehicles', 'dealer_id', 'BIGINT NULL');
CALL sv_add_column('job_cards', 'version', 'BIGINT NOT NULL DEFAULT 0');
CALL sv_add_column('job_cards', 'updated_at', 'DATETIME(6) NULL');
CALL sv_add_column('job_card_parts', 'stock_ref_key', 'VARCHAR(64) NULL');
CALL sv_add_column('invoices', 'status', "VARCHAR(255) NOT NULL DEFAULT 'ACTIVE'");
CALL sv_add_column('invoices', 'cancelled_at', 'DATETIME(6) NULL');
CALL sv_add_column('invoices', 'cancel_reason', 'VARCHAR(500) NULL');

UPDATE invoices i JOIN job_cards jc ON jc.id = i.job_card_id
  SET i.dealer_id = jc.dealer_id
  WHERE i.dealer_id IS NULL AND jc.dealer_id IS NOT NULL;

CALL sv_drop_single_unique('customers', 'phone');
CALL sv_drop_single_unique('vehicles', 'reg_number');
CALL sv_drop_single_unique('job_cards', 'job_card_number');

UPDATE customers c
  SET c.dealer_id = (SELECT MIN(jc.dealer_id) FROM job_cards jc WHERE jc.customer_id = c.id AND jc.dealer_id IS NOT NULL)
  WHERE c.dealer_id IS NULL;

INSERT INTO customers (account_code, address, created_at, customer_gstin, email, loyalty_member_number, loyalty_points, loyalty_tier, name, pan, phone, dealer_id)
SELECT c.account_code, c.address, c.created_at, c.customer_gstin, c.email, c.loyalty_member_number, c.loyalty_points, c.loyalty_tier, c.name, c.pan, c.phone, x.dealer_id
FROM customers c
JOIN (SELECT DISTINCT customer_id, dealer_id FROM job_cards WHERE customer_id IS NOT NULL AND dealer_id IS NOT NULL) x ON x.customer_id = c.id
WHERE c.dealer_id <> x.dealer_id
  AND NOT EXISTS (SELECT 1 FROM customers e WHERE e.phone = c.phone AND e.dealer_id = x.dealer_id);

UPDATE job_cards jc
  JOIN customers oldc ON oldc.id = jc.customer_id
  JOIN customers newc ON newc.phone = oldc.phone AND newc.dealer_id = jc.dealer_id
  SET jc.customer_id = newc.id
  WHERE oldc.dealer_id <> jc.dealer_id;

UPDATE invoices i
  JOIN job_cards jc ON jc.id = i.job_card_id
  SET i.customer_id = jc.customer_id
  WHERE jc.customer_id IS NOT NULL AND i.customer_id IS NOT NULL AND i.customer_id <> jc.customer_id;

UPDATE vehicles v
  SET v.dealer_id = (SELECT MIN(jc.dealer_id) FROM job_cards jc WHERE jc.vehicle_id = v.id AND jc.dealer_id IS NOT NULL)
  WHERE v.dealer_id IS NULL;

UPDATE vehicles v JOIN customers c ON c.id = v.customer_id
  SET v.dealer_id = c.dealer_id
  WHERE v.dealer_id IS NULL AND c.dealer_id IS NOT NULL;

INSERT INTO vehicles (chassis_no, color, engine_no, fuel_type, make, model, reg_number, variant, year, customer_id, dealer_id)
SELECT v.chassis_no, v.color, v.engine_no, v.fuel_type, v.make, v.model, v.reg_number, v.variant, v.year,
       COALESCE((SELECT nc.id FROM customers oc JOIN customers nc ON nc.phone = oc.phone AND nc.dealer_id = x.dealer_id WHERE oc.id = v.customer_id LIMIT 1), v.customer_id),
       x.dealer_id
FROM vehicles v
JOIN (SELECT DISTINCT vehicle_id, dealer_id FROM job_cards WHERE vehicle_id IS NOT NULL AND dealer_id IS NOT NULL) x ON x.vehicle_id = v.id
WHERE v.dealer_id <> x.dealer_id
  AND NOT EXISTS (SELECT 1 FROM vehicles e WHERE e.reg_number = v.reg_number AND e.dealer_id = x.dealer_id);

UPDATE job_cards jc
  JOIN vehicles oldv ON oldv.id = jc.vehicle_id
  JOIN vehicles newv ON newv.reg_number = oldv.reg_number AND newv.dealer_id = jc.dealer_id
  SET jc.vehicle_id = newv.id
  WHERE oldv.dealer_id <> jc.dealer_id;

CALL sv_add_unique('customers', 'uk_customers_dealer_phone', '`dealer_id`, `phone`', 'dealer_id IS NOT NULL');
CALL sv_add_unique('vehicles', 'uk_vehicles_dealer_reg', '`dealer_id`, `reg_number`', 'dealer_id IS NOT NULL');
CALL sv_add_unique('job_cards', 'uk_job_cards_dealer_number', '`dealer_id`, `job_card_number`', 'dealer_id IS NOT NULL');
CALL sv_add_unique('invoices', 'uk_invoices_dealer_number', '`dealer_id`, `invoice_number`', 'dealer_id IS NOT NULL');

CREATE TABLE IF NOT EXISTS number_sequences (
  id BIGINT NOT NULL AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  doc_type VARCHAR(20) NOT NULL,
  period VARCHAR(20) NOT NULL,
  next_val BIGINT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_number_sequences (dealer_id, doc_type, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO number_sequences (dealer_id, doc_type, period, next_val)
SELECT dealer_id, 'JC', SUBSTRING(job_card_number, 4, 8), MAX(CAST(SUBSTRING(job_card_number, 13) AS UNSIGNED))
FROM job_cards
WHERE dealer_id IS NOT NULL AND job_card_number REGEXP '^JC-[0-9]{8}-[0-9]+$'
GROUP BY dealer_id, SUBSTRING(job_card_number, 4, 8)
ON DUPLICATE KEY UPDATE next_val = GREATEST(next_val, VALUES(next_val));

CREATE TABLE IF NOT EXISTS job_card_status_history (
  id BIGINT NOT NULL AUTO_INCREMENT,
  job_card_id BIGINT NOT NULL,
  from_status VARCHAR(30) NULL,
  to_status VARCHAR(30) NOT NULL,
  changed_by BIGINT NULL,
  changed_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_jcsh_job_card (job_card_id),
  CONSTRAINT fk_jcsh_job_card FOREIGN KEY (job_card_id) REFERENCES job_cards (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO job_card_status_history (job_card_id, from_status, to_status, changed_by, changed_at)
SELECT jc.id, NULL, jc.status, NULL, COALESCE(jc.created_at, NOW(6))
FROM job_cards jc
WHERE NOT EXISTS (SELECT 1 FROM job_card_status_history h WHERE h.job_card_id = jc.id);

CREATE TABLE IF NOT EXISTS payments (
  id BIGINT NOT NULL AUTO_INCREMENT,
  invoice_id BIGINT NOT NULL,
  dealer_id BIGINT NULL,
  amount DECIMAL(14,2) NOT NULL,
  mode VARCHAR(20) NOT NULL,
  reference VARCHAR(100) NULL,
  paid_at DATETIME(6) NOT NULL,
  created_by BIGINT NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_payments_invoice (invoice_id),
  KEY idx_payments_dealer (dealer_id),
  CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS stock_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  op VARCHAR(20) NOT NULL,
  sku VARCHAR(100) NOT NULL,
  quantity INT NOT NULL,
  ref_key VARCHAR(80) NOT NULL,
  status VARCHAR(20) NOT NULL,
  attempts INT NOT NULL,
  last_error VARCHAR(500) NULL,
  next_attempt_at DATETIME(6) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_stock_outbox_pending (status, next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DROP PROCEDURE IF EXISTS sv_add_idx;
DELIMITER //
CREATE PROCEDURE sv_add_idx(IN t VARCHAR(64), IN idx VARCHAR(64), IN cols VARCHAR(255))
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = t)
     AND NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = t AND index_name = idx) THEN
    CALL sv_exec(CONCAT('ALTER TABLE `', t, '` ADD INDEX `', idx, '` (', cols, ')'));
  END IF;
END //
DELIMITER ;

CALL sv_add_idx('job_cards', 'idx_job_cards_dealer_status_date', '`dealer_id`, `status`, `date_in`');
CALL sv_add_idx('invoices', 'idx_invoices_dealer_date', '`dealer_id`, `invoice_date`');
CALL sv_add_idx('customers', 'idx_customers_dealer', '`dealer_id`');
CALL sv_add_idx('vehicles', 'idx_vehicles_dealer', '`dealer_id`');

CALL sv_to_decimal('job_card_billing', 'advance_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'ancillary_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'balance_due', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'cgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'discount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'grand_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'igst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'labour_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'parts_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'sgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'sub_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'taxable_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_billing', 'cgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_billing', 'sgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_billing', 'igst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_parts', 'unit_price', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_parts', 'total_price', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_parts', 'quantity', 'DECIMAL(10,3)');
CALL sv_to_decimal('job_card_parts', 'cgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_parts', 'sgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_labour', 'amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_labour', 'rate', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_card_labour', 'quantity', 'DECIMAL(10,3)');
CALL sv_to_decimal('job_card_labour', 'cgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_labour', 'sgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('job_card_ancillary', 'amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('job_cards', 'adjustments', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'adjustments', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'cgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'sgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'igst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'grand_total', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'labour_taxable_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'parts_net_taxable_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoices', 'total_tax_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'quantity', 'DECIMAL(10,3)');
CALL sv_to_decimal('invoice_line_items', 'rate', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'base_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'discount_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'taxable_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'cgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'sgst_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'total_amount', 'DECIMAL(14,2)');
CALL sv_to_decimal('invoice_line_items', 'cgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('invoice_line_items', 'sgst_rate', 'DECIMAL(5,2)');
CALL sv_to_decimal('technician_salaries', 'base_salary', 'DECIMAL(14,2)');
CALL sv_to_decimal('technician_salaries', 'bonus', 'DECIMAL(14,2)');
CALL sv_to_decimal('technician_salaries', 'deductions', 'DECIMAL(14,2)');
CALL sv_to_decimal('technician_salaries', 'net_pay', 'DECIMAL(14,2)');

DROP PROCEDURE IF EXISTS sv_exec;
DROP PROCEDURE IF EXISTS sv_add_column;
DROP PROCEDURE IF EXISTS sv_drop_single_unique;
DROP PROCEDURE IF EXISTS sv_add_unique;
DROP PROCEDURE IF EXISTS sv_to_decimal;
DROP PROCEDURE IF EXISTS sv_add_idx;
