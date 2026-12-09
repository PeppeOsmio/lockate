--liquibase formatted sql

--changeset lockate:member-battery
ALTER TABLE ag_member ADD COLUMN battery_cipher BYTEA;
ALTER TABLE ag_member ADD COLUMN battery_iv BYTEA;
