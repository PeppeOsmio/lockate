--liquibase formatted sql

--changeset lockate:link-invites
CREATE TABLE link_invite
(
    lookup_id          VARCHAR(43)  NOT NULL,
    anonymous_group_id UUID         NOT NULL,
    inviter_member_id  UUID         NOT NULL,
    join_token_hash    CHAR(64)     NOT NULL,
    payload_cipher     BYTEA        NOT NULL,
    payload_iv         BYTEA        NOT NULL,
    expires_at         TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT link_invite_pk PRIMARY KEY (lookup_id),
    CONSTRAINT link_invite_join_token_hash_uc UNIQUE (join_token_hash),
    CONSTRAINT fk_link_invite_group FOREIGN KEY (anonymous_group_id)
        REFERENCES anonymous_group (id) ON DELETE CASCADE
);
CREATE INDEX idx_link_invite_group ON link_invite (anonymous_group_id);
CREATE INDEX idx_link_invite_inviter ON link_invite (inviter_member_id);
CREATE INDEX idx_link_invite_expires_at ON link_invite (expires_at);
