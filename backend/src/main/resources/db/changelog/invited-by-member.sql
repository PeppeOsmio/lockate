--liquibase formatted sql

--changeset lockate:invited-by-member
ALTER TABLE ag_member ADD COLUMN invited_by_member_id UUID;
ALTER TABLE ag_member
    ADD CONSTRAINT fk_ag_member_invited_by FOREIGN KEY (invited_by_member_id)
        REFERENCES ag_member (id) ON DELETE SET NULL;
