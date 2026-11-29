--liquibase formatted sql

--changeset lockate:location-history-index
CREATE INDEX idx_ag_location_member_timestamp ON ag_member_location (ag_member_id, timestamp);
DROP INDEX idx_ag_location_ag_member_id;
