-- Fresh-install schema follows backend/models.py. Identifiers are quoted because
-- SQLAlchemy's PostgreSQL schema preserves the camelCase model column names.
CREATE TABLE IF NOT EXISTS users (
    id VARCHAR(64) PRIMARY KEY,
    "nidNumber" VARCHAR(32) NOT NULL,
    "fullName" VARCHAR(128) NOT NULL,
    email VARCHAR(128) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    role VARCHAR(32) NOT NULL DEFAULT 'CITIZEN',
    "badgeNumber" VARCHAR(64),
    designation VARCHAR(128),
    department VARCHAR(128),
    "assignedDistrict" VARCHAR(64),
    "stationOrThana" VARCHAR(128) NOT NULL,
    "isNIDVerified" BOOLEAN DEFAULT FALSE,
    "isEmailVerified" BOOLEAN DEFAULT FALSE,
    "mustChangePassword" BOOLEAN DEFAULT FALSE,
    "emailVerificationCode" VARCHAR(64),
    "emailVerificationExpiresAt" VARCHAR(64),
    "passwordHash" VARCHAR(256) NOT NULL,
    "createdAt" VARCHAR(64),
    CONSTRAINT uq_users_nid_number UNIQUE ("nidNumber"),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT uq_users_phone UNIQUE (phone)
);

CREATE TABLE IF NOT EXISTS crime_reports (
    id VARCHAR(64) PRIMARY KEY,
    "caseId" VARCHAR(64) NOT NULL UNIQUE,
    "reporterId" VARCHAR(64) NOT NULL,
    "reporterName" VARCHAR(128) NOT NULL,
    "reporterPhone" VARCHAR(32) NOT NULL,
    "reporterNID" VARCHAR(32) NOT NULL,
    "requestConfidentiality" BOOLEAN DEFAULT FALSE NOT NULL,
    "crimeType" VARCHAR(64) NOT NULL,
    title VARCHAR(256) NOT NULL,
    description TEXT NOT NULL,
    "locationName" VARCHAR(256) NOT NULL,
    district VARCHAR(64) NOT NULL,
    thana VARCHAR(64) NOT NULL,
    latitude DOUBLE PRECISION DEFAULT 23.8103 NOT NULL,
    longitude DOUBLE PRECISION DEFAULT 90.4125 NOT NULL,
    "occurredAt" VARCHAR(64) NOT NULL,
    "submittedAt" VARCHAR(64),
    severity VARCHAR(32) DEFAULT 'MEDIUM' NOT NULL,
    status VARCHAR(32) DEFAULT 'SUBMITTED' NOT NULL,
    "workflowQueue" VARCHAR(32) DEFAULT 'INTAKE' NOT NULL,
    "evidenceJson" TEXT DEFAULT '[]',
    "verificationNotes" TEXT,
    "verifiedByOfficerId" VARCHAR(64),
    "assignedOfficerId" VARCHAR(64),
    "assignedOfficerName" VARCHAR(128),
    "assignedOfficerBadge" VARCHAR(64),
    "assignedOfficerStation" VARCHAR(128),
    "investigationUpdatesJson" TEXT DEFAULT '[]',
    CONSTRAINT fk_crime_reports_reporter FOREIGN KEY ("reporterId")
        REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_crime_reports_assigned_officer FOREIGN KEY ("assignedOfficerId")
        REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS emergency_alerts (
    id VARCHAR(64) PRIMARY KEY,
    "alertCode" VARCHAR(64) NOT NULL,
    "emergencyType" VARCHAR(64) NOT NULL,
    title VARCHAR(256) NOT NULL,
    message TEXT NOT NULL,
    "affectedArea" VARCHAR(256) NOT NULL,
    district VARCHAR(64) NOT NULL,
    latitude DOUBLE PRECISION DEFAULT 23.8103 NOT NULL,
    longitude DOUBLE PRECISION DEFAULT 90.4125 NOT NULL,
    "radiusKm" DOUBLE PRECISION DEFAULT 5.0 NOT NULL,
    severity VARCHAR(32) DEFAULT 'HIGH' NOT NULL,
    "issuedByOfficerId" VARCHAR(64) NOT NULL,
    "issuedByOfficerName" VARCHAR(128) NOT NULL,
    "issuedByStation" VARCHAR(128) NOT NULL,
    "startTime" VARCHAR(64),
    "expirationTime" VARCHAR(64) NOT NULL,
    "isActive" BOOLEAN DEFAULT TRUE,
    "createdAt" VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS sos_requests (
    id VARCHAR(64) PRIMARY KEY,
    "citizenId" VARCHAR(64) NOT NULL,
    "citizenName" VARCHAR(128) NOT NULL,
    "citizenPhone" VARCHAR(32) NOT NULL,
    "citizenNID" VARCHAR(32) NOT NULL,
    "locationName" VARCHAR(256) NOT NULL,
    latitude DOUBLE PRECISION DEFAULT 23.8103 NOT NULL,
    longitude DOUBLE PRECISION DEFAULT 90.4125 NOT NULL,
    status VARCHAR(32) DEFAULT 'SOS_SENT' NOT NULL,
    "createdAt" VARCHAR(64),
    "respondedAt" VARCHAR(64),
    "assignedStation" VARCHAR(128),
    "assignedUnit" VARCHAR(128),
    notes TEXT,
    CONSTRAINT fk_sos_requests_citizen FOREIGN KEY ("citizenId")
        REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS consumer_complaints (
    id VARCHAR(64) PRIMARY KEY,
    "trackingNumber" VARCHAR(64) NOT NULL UNIQUE,
    "complainantId" VARCHAR(64) NOT NULL,
    "complainantName" VARCHAR(128) NOT NULL,
    "complainantPhone" VARCHAR(32) NOT NULL,
    "shopName" VARCHAR(256) NOT NULL,
    "shopAddress" VARCHAR(256) NOT NULL,
    "shopDistrict" VARCHAR(64) NOT NULL,
    "shopThana" VARCHAR(64) NOT NULL,
    "tradeLicenseOrBIN" VARCHAR(64),
    "productName" VARCHAR(256) NOT NULL,
    "brandName" VARCHAR(128),
    barcode VARCHAR(64),
    "batchNumber" VARCHAR(64),
    "issueType" VARCHAR(64) NOT NULL,
    "pricePaid" DOUBLE PRECISION,
    mrp DOUBLE PRECISION,
    description TEXT NOT NULL,
    "submittedAt" VARCHAR(64),
    status VARCHAR(32) DEFAULT 'SUBMITTED' NOT NULL,
    "workflowQueue" VARCHAR(32) DEFAULT 'INTAKE' NOT NULL,
    "evidenceJson" TEXT DEFAULT '[]',
    "inspectorNotes" TEXT,
    "investigationSummary" TEXT,
    "finalFinding" TEXT,
    "fineAmount" DOUBLE PRECISION,
    "rewardAmount" DOUBLE PRECISION,
    "rewardStatus" VARCHAR(32),
    "paymentReference" VARCHAR(128),
    "rewardPaidAt" VARCHAR(64),
    "penaltyImposed" TEXT,
    "assignedOfficerName" VARCHAR(128),
    "assignedOfficerId" VARCHAR(64),
    "pendingOfficerName" VARCHAR(128),
    "pendingOfficerId" VARCHAR(64),
    "timelineJson" TEXT DEFAULT '[]',
    CONSTRAINT fk_consumer_complaints_complainant FOREIGN KEY ("complainantId")
        REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_consumer_complaints_assigned_officer FOREIGN KEY ("assignedOfficerId")
        REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS shops (
    id VARCHAR(64) PRIMARY KEY,
    "shopName" VARCHAR(256) NOT NULL,
    "tradeLicenseOrBIN" VARCHAR(64) NOT NULL UNIQUE,
    address VARCHAR(256) NOT NULL,
    district VARCHAR(64) NOT NULL,
    thana VARCHAR(64) NOT NULL,
    category VARCHAR(128) NOT NULL,
    "trustScore" DOUBLE PRECISION DEFAULT 4.5,
    "totalComplaints" INTEGER DEFAULT 0,
    "resolvedComplaints" INTEGER DEFAULT 0,
    "verifiedFinesCount" INTEGER DEFAULT 0,
    "lastInspectedAt" VARCHAR(64),
    "complianceStatus" VARCHAR(32) DEFAULT 'GOOD'
);

CREATE TABLE IF NOT EXISTS barcode_registry (
    barcode VARCHAR(64) PRIMARY KEY,
    "productName" VARCHAR(256) NOT NULL,
    "companyName" VARCHAR(256) NOT NULL,
    "bstiStandard" VARCHAR(128) NOT NULL,
    mrp DOUBLE PRECISION NOT NULL,
    "isRegistered" BOOLEAN DEFAULT TRUE,
    status VARCHAR(32) DEFAULT 'AUTHENTIC'
);

CREATE TABLE IF NOT EXISTS audit_logs (
    id VARCHAR(64) PRIMARY KEY,
    timestamp VARCHAR(64),
    "userId" VARCHAR(64) NOT NULL,
    "userName" VARCHAR(128) NOT NULL,
    "userRole" VARCHAR(32) NOT NULL,
    action VARCHAR(128) NOT NULL,
    resource VARCHAR(256) NOT NULL,
    "resourceId" VARCHAR(64),
    "ipAddress" VARCHAR(64) DEFAULT '127.0.0.1',
    status VARCHAR(32) DEFAULT 'SUCCESS',
    details TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS notifications (
    id VARCHAR(64) PRIMARY KEY,
    "userId" VARCHAR(64) NOT NULL,
    type VARCHAR(64) NOT NULL,
    title VARCHAR(256) NOT NULL,
    message TEXT NOT NULL,
    "relatedId" VARCHAR(64),
    severity VARCHAR(32) DEFAULT 'INFO',
    "createdAt" VARCHAR(64),
    "isRead" BOOLEAN DEFAULT FALSE,
    CONSTRAINT fk_notifications_user FOREIGN KEY ("userId")
        REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS case_messages (
    id VARCHAR(64) PRIMARY KEY,
    "caseId" VARCHAR(64) NOT NULL,
    "caseType" VARCHAR(32) DEFAULT 'CRIME' NOT NULL,
    "senderId" VARCHAR(64) NOT NULL,
    "senderName" VARCHAR(128) NOT NULL,
    "senderRole" VARCHAR(32) NOT NULL,
    "senderBadge" VARCHAR(64),
    message TEXT NOT NULL,
    "attachmentUrl" TEXT,
    "attachmentName" VARCHAR(256),
    "attachmentType" VARCHAR(64),
    "isOfficialNotice" BOOLEAN DEFAULT FALSE,
    timestamp VARCHAR(64),
    CONSTRAINT fk_case_messages_sender FOREIGN KEY ("senderId")
        REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS operational_directives (
    id VARCHAR(64) PRIMARY KEY,
    "directiveCode" VARCHAR(64) UNIQUE,
    "targetDistrict" VARCHAR(128) NOT NULL,
    "targetThana" VARCHAR(128) NOT NULL,
    "threatLevel" VARCHAR(32) DEFAULT 'HIGH' NOT NULL,
    "primaryRiskCrimeType" VARCHAR(64) NOT NULL,
    "timeWindow" VARCHAR(128),
    "patrolStrategy" TEXT NOT NULL,
    "recommendedUnits" INTEGER DEFAULT 2,
    status VARCHAR(32) DEFAULT 'ACTIVE',
    "acknowledgedBy" VARCHAR(128),
    "acknowledgedAt" VARCHAR(64),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    "radiusMeters" INTEGER DEFAULT 650,
    "issuedBy" VARCHAR(128) DEFAULT 'National Command HQ',
    "createdAt" VARCHAR(64)
);
