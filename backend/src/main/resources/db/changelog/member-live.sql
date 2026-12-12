--liquibase formatted sql

--changeset lockate:member-live
-- UNLOGGED: written on every position, rebuilt by the next ones after a crash empties it
CREATE UNLOGGED TABLE member_live
(
    member_id          UUID         NOT NULL,
    anonymous_group_id UUID         NOT NULL,
    coordinates_cipher BYTEA        NOT NULL,
    coordinates_iv     BYTEA        NOT NULL,
    activity_cipher    BYTEA        NOT NULL,
    activity_iv        BYTEA        NOT NULL,
    battery_cipher     BYTEA        NOT NULL,
    battery_iv         BYTEA        NOT NULL,
    recorded_at        TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    saved_at           TIMESTAMP(6) WITHOUT TIME ZONE,
    online_since       TIMESTAMP(6) WITHOUT TIME ZONE,
    CONSTRAINT member_live_pk PRIMARY KEY (member_id),
    CONSTRAINT fk_member_live_member FOREIGN KEY (member_id)
        REFERENCES ag_member (id) ON DELETE CASCADE
) WITH (fillfactor = 70);
-- No index on the timestamps, so every update stays a HOT update
CREATE INDEX idx_member_live_group ON member_live (anonymous_group_id);
