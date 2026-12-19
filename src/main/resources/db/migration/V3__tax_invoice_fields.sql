DROP PROCEDURE IF EXISTS sv_exec;
DROP PROCEDURE IF EXISTS sv_add_column;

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

DELIMITER ;

CREATE TABLE IF NOT EXISTS `dealer_profiles` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `dealer_id` bigint NOT NULL,
  `legal_name` varchar(255) DEFAULT NULL,
  `address_line1` varchar(255) DEFAULT NULL,
  `address_line2` varchar(255) DEFAULT NULL,
  `city` varchar(255) DEFAULT NULL,
  `district` varchar(255) DEFAULT NULL,
  `state` varchar(255) DEFAULT NULL,
  `state_code` varchar(255) DEFAULT NULL,
  `pincode` varchar(255) DEFAULT NULL,
  `phone` varchar(255) DEFAULT NULL,
  `email` varchar(255) DEFAULT NULL,
  `pan` varchar(255) DEFAULT NULL,
  `gstin` varchar(255) DEFAULT NULL,
  `invoice_prefix` varchar(255) DEFAULT NULL,
  `job_card_prefix` varchar(255) DEFAULT NULL,
  `court_city` varchar(255) DEFAULT NULL,
  `authorised_signatory` varchar(255) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dealer_profiles_dealer` (`dealer_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CALL sv_add_column('customers', 'father_name', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'customer_type', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'pincode', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'state', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'state_code', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'key_account_number', 'VARCHAR(255) NULL');
CALL sv_add_column('customers', 'billing_address', 'VARCHAR(500) NULL');
CALL sv_add_column('vehicles', 'insurance_company', 'VARCHAR(255) NULL');
CALL sv_add_column('vehicles', 'insurance_type', 'VARCHAR(255) NULL');
CALL sv_add_column('vehicles', 'insurance_expiry_date', 'DATE NULL');
CALL sv_add_column('job_cards', 'customer_po_number', 'VARCHAR(255) NULL');
CALL sv_add_column('job_cards', 'customer_po_date', 'DATE NULL');
CALL sv_add_column('job_cards', 'special_observations', 'TEXT NULL');
CALL sv_add_column('job_card_parts', 'discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_parts', 'campaign_discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_parts', 'insurance_liability_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_parts', 'extra_charge', 'DECIMAL(14,2) NULL');
CALL sv_add_column('job_card_parts', 'float_flag', 'VARCHAR(255) NULL');
CALL sv_add_column('job_card_labour', 'discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_labour', 'campaign_discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_labour', 'insurance_liability_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('job_card_labour', 'extra_charge', 'DECIMAL(14,2) NULL');
CALL sv_add_column('job_card_labour', 'float_flag', 'VARCHAR(255) NULL');
CALL sv_add_column('invoice_line_items', 'discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('invoice_line_items', 'campaign_discount_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('invoice_line_items', 'insurance_liability_percent', 'DECIMAL(5,2) NULL');
CALL sv_add_column('invoice_line_items', 'extra_charge', 'DECIMAL(14,2) NULL');
CALL sv_add_column('invoice_line_items', 'float_flag', 'VARCHAR(255) NULL');
CALL sv_add_column('invoice_line_items', 'igst_rate', 'DECIMAL(5,2) NULL');
CALL sv_add_column('invoice_line_items', 'igst_amount', 'DECIMAL(14,2) NULL');
CALL sv_add_column('invoices', 'customer_name', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_father_name', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_pincode', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_state', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_state_code', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_type', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'key_account_number', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_phone', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'dealer_state_code', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'court_city', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_po_number', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'gate_pass_number', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'irn', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'ack_number', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'ack_date', 'VARCHAR(255) NULL');
CALL sv_add_column('invoices', 'customer_address', 'VARCHAR(500) NULL');
CALL sv_add_column('invoices', 'customer_billing_address', 'VARCHAR(500) NULL');
CALL sv_add_column('invoices', 'dealer_address', 'VARCHAR(500) NULL');
CALL sv_add_column('invoices', 'customer_po_date', 'DATE NULL');
CALL sv_add_column('invoices', 'gate_pass_date', 'DATE NULL');
CALL sv_add_column('invoices', 'special_observations', 'TEXT NULL');
CALL sv_add_column('invoices', 'signed_qr', 'TEXT NULL');

DROP PROCEDURE IF EXISTS sv_exec;
DROP PROCEDURE IF EXISTS sv_add_column;
