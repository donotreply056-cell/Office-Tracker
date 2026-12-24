"""Initial OfficeTrack schema."""

from alembic import op

revision = "0001_initial"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute(
        """
        CREATE TABLE departments (
            id UUID PRIMARY KEY, name VARCHAR(120) NOT NULL UNIQUE,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE employees (
            id UUID PRIMARY KEY, employee_code VARCHAR(64) NOT NULL UNIQUE,
            full_name VARCHAR(160) NOT NULL, email VARCHAR(254) NOT NULL UNIQUE,
            department_id UUID REFERENCES departments(id),
            manager_id UUID REFERENCES employees(id),
            active BOOLEAN NOT NULL DEFAULT true,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE users (
            id UUID PRIMARY KEY, employee_id UUID UNIQUE REFERENCES employees(id),
            username VARCHAR(120) NOT NULL UNIQUE, password_hash VARCHAR(256) NOT NULL,
            role VARCHAR(11) NOT NULL, active BOOLEAN NOT NULL DEFAULT true,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE INDEX ix_users_username ON users(username);
        CREATE TABLE devices (
            id UUID PRIMARY KEY, device_uuid VARCHAR(128) NOT NULL UNIQUE,
            user_id UUID NOT NULL REFERENCES users(id),
            display_name VARCHAR(120) NOT NULL DEFAULT '',
            platform VARCHAR(32) NOT NULL DEFAULT 'Android',
            app_version VARCHAR(40) NOT NULL DEFAULT '',
            approved_at TIMESTAMPTZ,
            revoked_at TIMESTAMPTZ,
            token_version INTEGER NOT NULL DEFAULT 0,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE refresh_tokens (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            device_id UUID REFERENCES devices(id), token_hash VARCHAR(64) NOT NULL UNIQUE,
            expires_at TIMESTAMPTZ NOT NULL, revoked_at TIMESTAMPTZ,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE attachments (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            filename VARCHAR(255) NOT NULL, content_type VARCHAR(100) NOT NULL,
            expected_size INTEGER NOT NULL CHECK (expected_size > 0),
            expected_sha256 VARCHAR(64) NOT NULL, storage_key VARCHAR(80) NOT NULL UNIQUE,
            purpose VARCHAR(16) NOT NULL DEFAULT 'RECEIPT',
            complete BOOLEAN NOT NULL DEFAULT false,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            CONSTRAINT ck_attachment_purpose CHECK (purpose IN ('ATTENDANCE', 'RECEIPT'))
        );
        CREATE TABLE attendance_events (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            device_id UUID REFERENCES devices(id), event_type VARCHAR(8) NOT NULL,
            device_timestamp TIMESTAMPTZ NOT NULL, timezone VARCHAR(64) NOT NULL,
            received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            latitude NUMERIC(9,6) NOT NULL, longitude NUMERIC(9,6) NOT NULL,
            accuracy_m NUMERIC(8,2) NOT NULL,
            attachment_id UUID NOT NULL REFERENCES attachments(id), payload_hash VARCHAR(64) NOT NULL,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            CONSTRAINT uq_attendance_event_user UNIQUE (id, user_id),
            CONSTRAINT ck_attendance_event_type CHECK (event_type IN ('SIGN_IN', 'SIGN_OUT')),
            CONSTRAINT ck_attendance_latitude CHECK (latitude BETWEEN -90 AND 90),
            CONSTRAINT ck_attendance_longitude CHECK (longitude BETWEEN -180 AND 180),
            CONSTRAINT ck_attendance_accuracy CHECK (accuracy_m > 0)
        );
        CREATE INDEX ix_attendance_user_recorded
            ON attendance_events(user_id, device_timestamp);
        CREATE TABLE attendance_corrections (
            id UUID PRIMARY KEY, event_id UUID NOT NULL REFERENCES attendance_events(id),
            actor_id UUID NOT NULL REFERENCES users(id), reason TEXT NOT NULL,
            corrected_timestamp TIMESTAMPTZ, corrected_latitude NUMERIC(9,6),
            corrected_longitude NUMERIC(9,6), created_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE tracking_sessions (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            device_id UUID REFERENCES devices(id), started_at TIMESTAMPTZ NOT NULL,
            ended_at TIMESTAMPTZ, closed_at TIMESTAMPTZ,
            raw_distance_km NUMERIC(12,3) NOT NULL DEFAULT 0,
            validated_distance_km NUMERIC(12,3) NOT NULL DEFAULT 0,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE INDEX ix_tracking_user_started ON tracking_sessions(user_id, started_at);
        CREATE TABLE gps_locations (
            id UUID PRIMARY KEY, session_id UUID NOT NULL REFERENCES tracking_sessions(id),
            sequence_number INTEGER NOT NULL CHECK (sequence_number >= 0),
            recorded_at TIMESTAMPTZ NOT NULL, latitude NUMERIC(9,6) NOT NULL,
            longitude NUMERIC(9,6) NOT NULL, accuracy_m NUMERIC(8,2) NOT NULL,
            speed_mps NUMERIC(8,2), altitude_m NUMERIC(8,2), excluded_reason VARCHAR(80),
            CONSTRAINT uq_gps_session_sequence UNIQUE (session_id, sequence_number),
            CONSTRAINT ck_gps_latitude CHECK (latitude BETWEEN -90 AND 90),
            CONSTRAINT ck_gps_longitude CHECK (longitude BETWEEN -180 AND 180),
            CONSTRAINT ck_gps_accuracy CHECK (accuracy_m > 0)
        );
        CREATE INDEX ix_gps_session_timestamp ON gps_locations(session_id, recorded_at);
        CREATE TABLE daily_travel_summaries (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            travel_date DATE NOT NULL, raw_distance_km NUMERIC(12,3) NOT NULL,
            validated_distance_km NUMERIC(12,3) NOT NULL,
            approved_distance_km NUMERIC(12,3),
            CONSTRAINT uq_daily_travel_user_date UNIQUE (user_id, travel_date),
            CONSTRAINT ck_daily_raw_distance CHECK (raw_distance_km >= 0),
            CONSTRAINT ck_daily_valid_distance CHECK (validated_distance_km >= 0),
            CONSTRAINT ck_daily_approved_distance
                CHECK (approved_distance_km IS NULL OR approved_distance_km >= 0)
        );
        CREATE TABLE reimbursement_rates (
            id UUID PRIMARY KEY, rate_per_km NUMERIC(12,4) NOT NULL CHECK (rate_per_km >= 0),
            currency VARCHAR(3) NOT NULL DEFAULT 'INR', effective_from DATE NOT NULL,
            effective_to DATE,
            CONSTRAINT ck_reimbursement_period
                CHECK (effective_to IS NULL OR effective_to >= effective_from)
        );
        CREATE TABLE expense_categories (
            id UUID PRIMARY KEY, name VARCHAR(80) NOT NULL UNIQUE,
            active BOOLEAN NOT NULL DEFAULT true
        );
        CREATE TABLE expenses (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            category_id UUID NOT NULL REFERENCES expense_categories(id),
            spent_on DATE NOT NULL, amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
            currency VARCHAR(3) NOT NULL, description VARCHAR(500) NOT NULL DEFAULT '',
            payment_mode VARCHAR(40) NOT NULL,
            attachment_id UUID REFERENCES attachments(id),
            submitted BOOLEAN NOT NULL DEFAULT false,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE INDEX ix_expense_user_date ON expenses(user_id, spent_on);
        CREATE TABLE monthly_claims (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            claim_month INTEGER NOT NULL CHECK (claim_month BETWEEN 1 AND 12),
            claim_year INTEGER NOT NULL CHECK (claim_year BETWEEN 2000 AND 2200),
            status VARCHAR(17) NOT NULL DEFAULT 'DRAFT',
            total_amount NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (total_amount >= 0),
            currency VARCHAR(3),
            submitted_at TIMESTAMPTZ,
            idempotency_hash VARCHAR(64) NOT NULL,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            CONSTRAINT uq_monthly_claim_user_period UNIQUE (user_id, claim_month, claim_year)
        );
        CREATE INDEX ix_claim_status_created ON monthly_claims(status, created_at);
        CREATE TABLE claim_items (
            id UUID PRIMARY KEY, claim_id UUID NOT NULL REFERENCES monthly_claims(id),
            expense_id UUID UNIQUE REFERENCES expenses(id),
            description VARCHAR(300) NOT NULL, amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
            currency VARCHAR(3) NOT NULL, snapshot JSON NOT NULL
        );
        CREATE TABLE approvals (
            id UUID PRIMARY KEY, claim_id UUID NOT NULL REFERENCES monthly_claims(id),
            reviewer_id UUID NOT NULL REFERENCES users(id), stage VARCHAR(20) NOT NULL,
            decision VARCHAR(8) NOT NULL, comment TEXT NOT NULL DEFAULT '',
            decided_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            CONSTRAINT ck_approval_stage CHECK (stage IN ('manager', 'accounts')),
            CONSTRAINT ck_approval_decision CHECK (decision IN ('APPROVED', 'REJECTED'))
        );
        CREATE TABLE payments (
            id UUID PRIMARY KEY, claim_id UUID NOT NULL UNIQUE REFERENCES monthly_claims(id),
            paid_by_id UUID NOT NULL REFERENCES users(id), amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
            currency VARCHAR(3) NOT NULL,
            paid_on DATE NOT NULL, reference VARCHAR(120) NOT NULL
        );
        CREATE TABLE sync_batches (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            received_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        CREATE TABLE sync_record_logs (
            id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
            record_id UUID NOT NULL, operation VARCHAR(80) NOT NULL,
            result VARCHAR(30) NOT NULL, logged_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            CONSTRAINT uq_sync_record_log UNIQUE (user_id, record_id, operation)
        );
        CREATE TABLE audit_logs (
            id UUID PRIMARY KEY, actor_id UUID REFERENCES users(id),
            action VARCHAR(100) NOT NULL, resource_type VARCHAR(80) NOT NULL,
            resource_id UUID, details JSON NOT NULL DEFAULT '{}'::json,
            occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
        );
        """
    )


def downgrade() -> None:
    op.execute(
        """
        DROP TABLE audit_logs;
        DROP TABLE sync_record_logs;
        DROP TABLE sync_batches;
        DROP TABLE payments;
        DROP TABLE approvals;
        DROP TABLE claim_items;
        DROP TABLE monthly_claims;
        DROP TABLE expenses;
        DROP TABLE expense_categories;
        DROP TABLE reimbursement_rates;
        DROP TABLE daily_travel_summaries;
        DROP TABLE gps_locations;
        DROP TABLE tracking_sessions;
        DROP TABLE attendance_corrections;
        DROP TABLE attendance_events;
        DROP TABLE attachments;
        DROP TABLE refresh_tokens;
        DROP TABLE devices;
        DROP TABLE users;
        DROP TABLE employees;
        DROP TABLE departments;
        """
    )
