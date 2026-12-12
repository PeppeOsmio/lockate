--liquibase formatted sql

--changeset lockate:job-run
CREATE TABLE job_run
(
    name        TEXT         NOT NULL,
    last_run_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    last_count  BIGINT       NOT NULL,
    CONSTRAINT job_run_pk PRIMARY KEY (name)
);
