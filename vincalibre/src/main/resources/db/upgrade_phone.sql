-- Adds the encrypted phone column to a `vincalibre` database created before it was in schema.sql.
-- Keeps your data. Run once; "Duplicate column name" means it is already there.
--   mysql -u root -p vincalibre < src/main/resources/db/upgrade_phone.sql
ALTER TABLE user_account
  ADD COLUMN phone_encrypted VARBINARY(64) NULL AFTER password_hash;