-- Spring Modulith JPA publication entities use the shared platform schema.
CREATE TABLE platform.event_publication (
    id uuid PRIMARY KEY,
    publication_date timestamptz NOT NULL,
    listener_id varchar(255) NOT NULL,
    serialized_event varchar(255) NOT NULL,
    event_type varchar(255) NOT NULL,
    completion_date timestamptz,
    last_resubmission_date timestamptz,
    completion_attempts integer NOT NULL,
    status varchar(255)
);

CREATE TABLE platform.event_publication_archive (
    id uuid PRIMARY KEY,
    publication_date timestamptz NOT NULL,
    listener_id varchar(255) NOT NULL,
    serialized_event varchar(255) NOT NULL,
    event_type varchar(255) NOT NULL,
    completion_date timestamptz,
    last_resubmission_date timestamptz,
    completion_attempts integer NOT NULL,
    status varchar(255)
);

CREATE INDEX event_publication_listener_status_idx
    ON platform.event_publication (listener_id, status);
