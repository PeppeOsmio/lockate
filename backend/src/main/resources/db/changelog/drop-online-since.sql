--liquibase formatted sql

--changeset lockate:drop-online-since
ALTER TABLE member_live DROP COLUMN online_since;
