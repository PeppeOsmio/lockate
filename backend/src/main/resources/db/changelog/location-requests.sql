--liquibase formatted sql

--changeset lockate:location-requests
-- Here and not on member_live: a member whose last position is gone must still be asked for one
ALTER TABLE ag_member ADD COLUMN location_requested_at TIMESTAMP(6) WITHOUT TIME ZONE;
