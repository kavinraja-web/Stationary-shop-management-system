-- Non-destructive migration for existing stationery_shop databases.
-- Adds brand and description columns to products only if they do not exist.

USE stationery_shop;

SET @has_brand := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND COLUMN_NAME = 'brand'
);
SET @sql_brand := IF(@has_brand = 0,
    'ALTER TABLE products ADD COLUMN brand VARCHAR(80) NOT NULL DEFAULT '''' AFTER category',
    'SELECT ''Column brand already exists''');
PREPARE stmt_brand FROM @sql_brand;
EXECUTE stmt_brand;
DEALLOCATE PREPARE stmt_brand;

SET @has_desc := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' AND COLUMN_NAME = 'description'
);
SET @sql_desc := IF(@has_desc = 0,
    'ALTER TABLE products ADD COLUMN description TEXT NULL AFTER minimum_stock',
    'SELECT ''Column description already exists''');
PREPARE stmt_desc FROM @sql_desc;
EXECUTE stmt_desc;
DEALLOCATE PREPARE stmt_desc;
