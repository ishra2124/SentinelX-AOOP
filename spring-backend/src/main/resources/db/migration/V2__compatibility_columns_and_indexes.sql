-- Add model columns missing from the older 2_database/schema.sql layout.
-- Existing values are retained in place; camelCase legacy identifiers were
-- unquoted in that file and therefore appear lowercase in PostgreSQL.
ALTER TABLE users ADD COLUMN IF NOT EXISTS department VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "nidNumber" VARCHAR(32);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "fullName" VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "badgeNumber" VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "assignedDistrict" VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "stationOrThana" VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "isNIDVerified" BOOLEAN;
ALTER TABLE users ADD COLUMN IF NOT EXISTS "isEmailVerified" BOOLEAN;
ALTER TABLE users ADD COLUMN IF NOT EXISTS "mustChangePassword" BOOLEAN;
ALTER TABLE users ADD COLUMN IF NOT EXISTS "emailVerificationCode" VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "emailVerificationExpiresAt" VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "passwordHash" VARCHAR(256);
ALTER TABLE users ADD COLUMN IF NOT EXISTS "createdAt" VARCHAR(64);

ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "caseId" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "reporterId" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "reporterName" VARCHAR(128);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "reporterPhone" VARCHAR(32);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "reporterNID" VARCHAR(32);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "requestConfidentiality" BOOLEAN;
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "crimeType" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "locationName" VARCHAR(256);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "occurredAt" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "submittedAt" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "workflowQueue" VARCHAR(32);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "evidenceJson" TEXT;
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "verificationNotes" TEXT;
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "verifiedByOfficerId" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "assignedOfficerId" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "assignedOfficerName" VARCHAR(128);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "assignedOfficerBadge" VARCHAR(64);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "assignedOfficerStation" VARCHAR(128);
ALTER TABLE crime_reports ADD COLUMN IF NOT EXISTS "investigationUpdatesJson" TEXT;

ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "alertCode" VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "emergencyType" VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "affectedArea" VARCHAR(256);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS district VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "radiusKm" DOUBLE PRECISION;
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "issuedByOfficerId" VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "issuedByOfficerName" VARCHAR(128);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "issuedByStation" VARCHAR(128);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "startTime" VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "expirationTime" VARCHAR(64);
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "isActive" BOOLEAN;
ALTER TABLE emergency_alerts ADD COLUMN IF NOT EXISTS "createdAt" VARCHAR(64);

ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "citizenId" VARCHAR(64);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "citizenName" VARCHAR(128);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "citizenPhone" VARCHAR(32);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "citizenNID" VARCHAR(32);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "locationName" VARCHAR(256);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "createdAt" VARCHAR(64);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "respondedAt" VARCHAR(64);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "assignedStation" VARCHAR(128);
ALTER TABLE sos_requests ADD COLUMN IF NOT EXISTS "assignedUnit" VARCHAR(128);

ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "trackingNumber" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "complainantId" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "complainantName" VARCHAR(128);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "complainantPhone" VARCHAR(32);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "shopName" VARCHAR(256);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "shopAddress" VARCHAR(256);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "shopDistrict" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "shopThana" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "tradeLicenseOrBIN" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "productName" VARCHAR(256);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "brandName" VARCHAR(128);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "batchNumber" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "issueType" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "pricePaid" DOUBLE PRECISION;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "submittedAt" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "workflowQueue" VARCHAR(32);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "evidenceJson" TEXT;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "inspectorNotes" TEXT;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "investigationSummary" TEXT;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "finalFinding" TEXT;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "fineAmount" DOUBLE PRECISION;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "rewardAmount" DOUBLE PRECISION;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "rewardStatus" VARCHAR(32);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "paymentReference" VARCHAR(128);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "rewardPaidAt" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "penaltyImposed" TEXT;
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "assignedOfficerName" VARCHAR(128);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "assignedOfficerId" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "pendingOfficerName" VARCHAR(128);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "pendingOfficerId" VARCHAR(64);
ALTER TABLE consumer_complaints ADD COLUMN IF NOT EXISTS "timelineJson" TEXT;

ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS "userId" VARCHAR(64);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS "userName" VARCHAR(128);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS "userRole" VARCHAR(32);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS "resourceId" VARCHAR(64);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS "ipAddress" VARCHAR(64);

ALTER TABLE notifications ADD COLUMN IF NOT EXISTS "userId" VARCHAR(64);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS "relatedId" VARCHAR(64);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS "createdAt" VARCHAR(64);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS "isRead" BOOLEAN;

ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "caseId" VARCHAR(64);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "caseType" VARCHAR(32);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "senderId" VARCHAR(64);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "senderName" VARCHAR(128);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "senderRole" VARCHAR(32);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "senderBadge" VARCHAR(64);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "attachmentUrl" TEXT;
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "attachmentName" VARCHAR(256);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "attachmentType" VARCHAR(64);
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS "isOfficialNotice" BOOLEAN;
ALTER TABLE case_messages ADD COLUMN IF NOT EXISTS timestamp VARCHAR(64);

-- Copy lowercased versions of legacy unquoted camelCase columns into the new
-- case-preserving model columns. No source column is dropped or rewritten.
DO $$
DECLARE
    mapping RECORD;
BEGIN
    FOR mapping IN
        SELECT * FROM (VALUES
            ('users', 'nidNumber'), ('users', 'fullName'), ('users', 'badgeNumber'),
            ('users', 'assignedDistrict'), ('users', 'stationOrThana'),
            ('users', 'mustChangePassword'), ('users', 'emailVerificationCode'),
            ('users', 'emailVerificationExpiresAt'), ('users', 'passwordHash'),
            ('users', 'createdAt'),
            ('crime_reports', 'caseId'), ('crime_reports', 'reporterId'),
            ('crime_reports', 'reporterName'), ('crime_reports', 'reporterPhone'),
            ('crime_reports', 'reporterNID'), ('crime_reports', 'requestConfidentiality'),
            ('crime_reports', 'crimeType'), ('crime_reports', 'locationName'),
            ('crime_reports', 'occurredAt'), ('crime_reports', 'submittedAt'),
            ('crime_reports', 'workflowQueue'), ('crime_reports', 'verifiedByOfficerId'),
            ('crime_reports', 'assignedOfficerId'), ('crime_reports', 'assignedOfficerName'),
            ('crime_reports', 'assignedOfficerBadge'), ('crime_reports', 'assignedOfficerStation'),
            ('emergency_alerts', 'alertCode'), ('emergency_alerts', 'emergencyType'),
            ('emergency_alerts', 'affectedArea'), ('emergency_alerts', 'expirationTime'),
            ('emergency_alerts', 'isActive'), ('emergency_alerts', 'createdAt'),
            ('sos_requests', 'citizenId'), ('sos_requests', 'citizenName'),
            ('sos_requests', 'citizenPhone'), ('sos_requests', 'citizenNID'),
            ('sos_requests', 'locationName'), ('sos_requests', 'createdAt'),
            ('sos_requests', 'assignedStation'), ('sos_requests', 'assignedUnit'),
            ('consumer_complaints', 'trackingNumber'), ('consumer_complaints', 'complainantId'),
            ('consumer_complaints', 'complainantName'), ('consumer_complaints', 'complainantPhone'),
            ('consumer_complaints', 'shopName'), ('consumer_complaints', 'shopAddress'),
            ('consumer_complaints', 'shopDistrict'), ('consumer_complaints', 'shopThana'),
            ('consumer_complaints', 'tradeLicenseOrBIN'), ('consumer_complaints', 'productName'),
            ('consumer_complaints', 'brandName'), ('consumer_complaints', 'batchNumber'),
            ('consumer_complaints', 'issueType'), ('consumer_complaints', 'pricePaid'),
            ('consumer_complaints', 'submittedAt'), ('consumer_complaints', 'workflowQueue'),
            ('consumer_complaints', 'investigationSummary'), ('consumer_complaints', 'fineAmount'),
            ('consumer_complaints', 'rewardAmount'), ('consumer_complaints', 'rewardStatus'),
            ('consumer_complaints', 'paymentReference'), ('consumer_complaints', 'rewardPaidAt'),
            ('consumer_complaints', 'assignedOfficerName'), ('consumer_complaints', 'assignedOfficerId'),
            ('consumer_complaints', 'pendingOfficerName'), ('consumer_complaints', 'pendingOfficerId'),
            ('audit_logs', 'userId'), ('audit_logs', 'userName'), ('audit_logs', 'userRole'),
            ('audit_logs', 'resourceId'), ('audit_logs', 'ipAddress'),
            ('notifications', 'userId'), ('notifications', 'relatedId'),
            ('notifications', 'createdAt'), ('notifications', 'isRead'),
            ('case_messages', 'caseId'), ('case_messages', 'caseType'),
            ('case_messages', 'senderId'), ('case_messages', 'senderName'),
            ('case_messages', 'senderRole'), ('case_messages', 'senderBadge'),
            ('case_messages', 'attachmentUrl'), ('case_messages', 'attachmentName'),
            ('case_messages', 'attachmentType'), ('case_messages', 'isOfficialNotice')
        ) AS columns_to_copy(table_name, model_column)
    LOOP
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = current_schema()
              AND table_name = mapping.table_name
              AND column_name = mapping.model_column
        ) AND EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = current_schema()
              AND table_name = mapping.table_name
              AND column_name = lower(mapping.model_column)
        ) THEN
            EXECUTE format(
                'UPDATE %I SET %I = %I WHERE %I IS NULL',
                mapping.table_name, mapping.model_column,
                lower(mapping.model_column), mapping.model_column
            );
        END IF;
    END LOOP;

    -- Names differ semantically in the formal SQL file; copy only known aliases.
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'users' AND column_name = 'isverified') THEN
        UPDATE users SET "isNIDVerified" = isverified WHERE "isNIDVerified" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'users' AND column_name = 'emailverified') THEN
        UPDATE users SET "isEmailVerified" = emailverified WHERE "isEmailVerified" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'emergency_alerts' AND column_name = 'alerttype') THEN
        UPDATE emergency_alerts SET "emergencyType" = alerttype WHERE "emergencyType" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'emergency_alerts' AND column_name = 'issuedby') THEN
        UPDATE emergency_alerts SET "issuedByOfficerName" = issuedby WHERE "issuedByOfficerName" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'crime_reports' AND column_name = 'evidence') THEN
        UPDATE crime_reports SET "evidenceJson" = CAST(evidence AS TEXT)
        WHERE "evidenceJson" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'crime_reports' AND column_name = 'investigationupdates') THEN
        UPDATE crime_reports SET "investigationUpdatesJson" = CAST(investigationupdates AS TEXT)
        WHERE "investigationUpdatesJson" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'consumer_complaints' AND column_name = 'evidence') THEN
        UPDATE consumer_complaints SET "evidenceJson" = CAST(evidence AS TEXT)
        WHERE "evidenceJson" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'consumer_complaints' AND column_name = 'timeline') THEN
        UPDATE consumer_complaints SET "timelineJson" = CAST(timeline AS TEXT)
        WHERE "timelineJson" IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'case_messages' AND column_name = 'createdat') THEN
        UPDATE case_messages SET timestamp = createdat WHERE timestamp IS NULL;
    END IF;

    -- Barcode fields are structurally identical; the old source table is kept.
    IF to_regclass('barcode_verifications') IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
                   AND table_name = 'barcode_verifications' AND column_name = 'productname') THEN
            INSERT INTO barcode_registry
                (barcode, "productName", "companyName", "bstiStandard", mrp, "isRegistered", status)
            SELECT barcode, productname, companyname, bstistandard, mrp, isregistered, status
            FROM barcode_verifications
            ON CONFLICT (barcode) DO NOTHING;
        END IF;
    END IF;
END $$;

-- Backfill model defaults only after copying any legacy aliases, then use the
-- same defaults for subsequent inserts. Columns remain nullable for old rows.
UPDATE users SET "isNIDVerified" = FALSE WHERE "isNIDVerified" IS NULL;
ALTER TABLE users ALTER COLUMN "isNIDVerified" SET DEFAULT FALSE;
UPDATE users SET "isEmailVerified" = FALSE WHERE "isEmailVerified" IS NULL;
ALTER TABLE users ALTER COLUMN "isEmailVerified" SET DEFAULT FALSE;
UPDATE users SET "mustChangePassword" = FALSE WHERE "mustChangePassword" IS NULL;
ALTER TABLE users ALTER COLUMN "mustChangePassword" SET DEFAULT FALSE;

UPDATE crime_reports SET "requestConfidentiality" = FALSE
WHERE "requestConfidentiality" IS NULL;
ALTER TABLE crime_reports ALTER COLUMN "requestConfidentiality" SET DEFAULT FALSE;
UPDATE crime_reports SET "workflowQueue" = 'INTAKE' WHERE "workflowQueue" IS NULL;
ALTER TABLE crime_reports ALTER COLUMN "workflowQueue" SET DEFAULT 'INTAKE';
UPDATE crime_reports SET "evidenceJson" = '[]' WHERE "evidenceJson" IS NULL;
ALTER TABLE crime_reports ALTER COLUMN "evidenceJson" SET DEFAULT '[]';
UPDATE crime_reports SET "investigationUpdatesJson" = '[]'
WHERE "investigationUpdatesJson" IS NULL;
ALTER TABLE crime_reports ALTER COLUMN "investigationUpdatesJson" SET DEFAULT '[]';

UPDATE emergency_alerts SET "isActive" = TRUE WHERE "isActive" IS NULL;
ALTER TABLE emergency_alerts ALTER COLUMN "isActive" SET DEFAULT TRUE;

UPDATE consumer_complaints SET "workflowQueue" = 'INTAKE'
WHERE "workflowQueue" IS NULL;
ALTER TABLE consumer_complaints ALTER COLUMN "workflowQueue" SET DEFAULT 'INTAKE';
UPDATE consumer_complaints SET "evidenceJson" = '[]' WHERE "evidenceJson" IS NULL;
ALTER TABLE consumer_complaints ALTER COLUMN "evidenceJson" SET DEFAULT '[]';
UPDATE consumer_complaints SET "timelineJson" = '[]' WHERE "timelineJson" IS NULL;
ALTER TABLE consumer_complaints ALTER COLUMN "timelineJson" SET DEFAULT '[]';

UPDATE audit_logs SET "ipAddress" = '127.0.0.1' WHERE "ipAddress" IS NULL;
ALTER TABLE audit_logs ALTER COLUMN "ipAddress" SET DEFAULT '127.0.0.1';
UPDATE audit_logs SET status = 'SUCCESS' WHERE status IS NULL;
ALTER TABLE audit_logs ALTER COLUMN status SET DEFAULT 'SUCCESS';

UPDATE notifications SET severity = 'INFO' WHERE severity IS NULL;
ALTER TABLE notifications ALTER COLUMN severity SET DEFAULT 'INFO';
UPDATE notifications SET "isRead" = FALSE WHERE "isRead" IS NULL;
ALTER TABLE notifications ALTER COLUMN "isRead" SET DEFAULT FALSE;

UPDATE case_messages SET "caseType" = 'CRIME' WHERE "caseType" IS NULL;
ALTER TABLE case_messages ALTER COLUMN "caseType" SET DEFAULT 'CRIME';
UPDATE case_messages SET "isOfficialNotice" = FALSE WHERE "isOfficialNotice" IS NULL;
ALTER TABLE case_messages ALTER COLUMN "isOfficialNotice" SET DEFAULT FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS ix_users_nid_unique ON users ("nidNumber");
CREATE UNIQUE INDEX IF NOT EXISTS ix_users_email_unique ON users (email);
CREATE UNIQUE INDEX IF NOT EXISTS ix_users_phone_unique ON users (phone);
CREATE INDEX IF NOT EXISTS ix_users_role_station_model ON users (role, "stationOrThana");
CREATE INDEX IF NOT EXISTS ix_users_role_district_model ON users (role, "assignedDistrict");
CREATE INDEX IF NOT EXISTS ix_users_assigned_district_model ON users ("assignedDistrict");

CREATE UNIQUE INDEX IF NOT EXISTS ix_crime_reports_case_id_model ON crime_reports ("caseId");
CREATE INDEX IF NOT EXISTS ix_crime_reports_reporter_model ON crime_reports ("reporterId");
CREATE INDEX IF NOT EXISTS ix_crime_reports_district_status_model ON crime_reports (district, status);
CREATE INDEX IF NOT EXISTS ix_crime_reports_thana_status_model ON crime_reports (thana, status);
CREATE INDEX IF NOT EXISTS ix_crime_reports_district_model ON crime_reports (district);
CREATE INDEX IF NOT EXISTS ix_crime_reports_thana_model ON crime_reports (thana);
CREATE INDEX IF NOT EXISTS ix_crime_reports_status_model ON crime_reports (status);
CREATE INDEX IF NOT EXISTS ix_crime_reports_workflow_queue_model ON crime_reports ("workflowQueue");
CREATE INDEX IF NOT EXISTS ix_crime_reports_assigned_officer_model ON crime_reports ("assignedOfficerId");

CREATE INDEX IF NOT EXISTS ix_sos_requests_citizen_model ON sos_requests ("citizenId");
CREATE INDEX IF NOT EXISTS ix_sos_requests_station_status_model ON sos_requests ("assignedStation", status);
CREATE INDEX IF NOT EXISTS ix_sos_requests_citizen_status_model ON sos_requests ("citizenId", status);
CREATE UNIQUE INDEX IF NOT EXISTS ix_consumer_complaints_tracking_number_model
    ON consumer_complaints ("trackingNumber");
CREATE INDEX IF NOT EXISTS ix_consumer_complaints_complainant_model
    ON consumer_complaints ("complainantId");
CREATE INDEX IF NOT EXISTS ix_consumer_complaints_district_queue_model
    ON consumer_complaints ("shopDistrict", "workflowQueue");
CREATE INDEX IF NOT EXISTS ix_consumer_complaints_district_model
    ON consumer_complaints ("shopDistrict");
CREATE INDEX IF NOT EXISTS ix_consumer_complaints_status_model
    ON consumer_complaints (status);
CREATE INDEX IF NOT EXISTS ix_consumer_complaints_workflow_queue_model
    ON consumer_complaints ("workflowQueue");

CREATE INDEX IF NOT EXISTS ix_shops_trade_license_model ON shops ("tradeLicenseOrBIN");
CREATE INDEX IF NOT EXISTS ix_audit_logs_timestamp_model ON audit_logs (timestamp DESC);
CREATE INDEX IF NOT EXISTS ix_notifications_user_read_model ON notifications ("userId", "isRead");
CREATE INDEX IF NOT EXISTS ix_notifications_user_model ON notifications ("userId");
CREATE INDEX IF NOT EXISTS ix_case_messages_case_created_model ON case_messages ("caseId", timestamp);
CREATE INDEX IF NOT EXISTS ix_case_messages_case_id_model ON case_messages ("caseId");
CREATE INDEX IF NOT EXISTS ix_case_messages_sender_model ON case_messages ("senderId");
CREATE UNIQUE INDEX IF NOT EXISTS ix_operational_directives_code_model
    ON operational_directives ("directiveCode");
CREATE INDEX IF NOT EXISTS ix_operational_directives_thana_model
    ON operational_directives ("targetThana");
