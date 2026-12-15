-- The PostgreSQL version of ../h2/V1__initial_schema.sql: the same tables and columns as the Exposed
-- tables (UsersTable, IncidentsTable, IncidentImagesTable), in PostgreSQL syntax.
-- Never change this file: add a new V<n>__description.sql for every schema change, in both folders.

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL,
    password VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL,
    "role" VARCHAR(20) NOT NULL,
    avatar VARCHAR(255) NULL
);

ALTER TABLE users ADD CONSTRAINT users_username_unique UNIQUE (username);

CREATE TABLE incidents (
    id BIGSERIAL PRIMARY KEY,
    reported_by BIGINT NULL,
    category VARCHAR(20) NOT NULL,
    description TEXT NOT NULL,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    priority VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    license_plate VARCHAR(6) NULL,
    vehicle_brand VARCHAR(100) NULL,
    vehicle_model VARCHAR(100) NULL,
    vehicle_color VARCHAR(100) NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP NULL,
    CONSTRAINT fk_incidents_reported_by__id FOREIGN KEY (reported_by)
        REFERENCES users(id) ON DELETE SET NULL ON UPDATE RESTRICT
);

CREATE TABLE incident_images (
    incident_id BIGINT,
    "position" INT,
    file_name VARCHAR(255) NOT NULL,
    CONSTRAINT pk_incident_images PRIMARY KEY (incident_id, "position"),
    CONSTRAINT fk_incident_images_incident_id__id FOREIGN KEY (incident_id)
        REFERENCES incidents(id) ON DELETE CASCADE ON UPDATE RESTRICT
);
