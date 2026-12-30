import math
from typing import AsyncGenerator
from sqlalchemy import text
from sqlalchemy.engine import make_url
from sqlalchemy.ext.asyncio import create_async_engine, AsyncSession, async_sessionmaker
from sqlalchemy.orm import declarative_base
from backend.app.core.config import settings


def _prepare_engine_url_and_args(raw_url: str):
    """
    Normalize hosted PostgreSQL URLs for asyncpg.

    Supabase and Render Postgres require TLS. asyncpg uses `ssl`, not `sslmode`,
    so convert `sslmode=...` and default to TLS when no ssl option is given.
    """
    if raw_url.startswith("postgres://"):
        raw_url = "postgresql://" + raw_url[len("postgres://"):]
    if raw_url.startswith("postgresql://"):
        raw_url = "postgresql+asyncpg://" + raw_url[len("postgresql://"):]

    url = make_url(raw_url)
    if url.get_backend_name() != "postgresql":
        return raw_url, {}

    query = dict(url.query)
    connect_args = {}
    sslmode = query.pop("sslmode", None)
    if sslmode and "ssl" not in query:
        query["ssl"] = sslmode
    if "ssl" not in query:
        connect_args["ssl"] = "require"

    # Transaction poolers (Supabase port 6543) do not support prepared statements.
    if url.port == 6543:
        connect_args["statement_cache_size"] = 0

    if query != dict(url.query):
        url = url.set(query=query)
    return url.render_as_string(hide_password=False), connect_args


_engine_url, _engine_connect_args = _prepare_engine_url_and_args(settings.DATABASE_URL)

engine = create_async_engine(
    _engine_url,
    echo=False,
    future=True,
    pool_pre_ping=True,
    connect_args=_engine_connect_args,
)

AsyncSessionLocal = async_sessionmaker(
    bind=engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autoflush=False,
    autocommit=False,
)

Base = declarative_base()


async def get_db() -> AsyncGenerator[AsyncSession, None]:
    async with AsyncSessionLocal() as session:
        try:
            yield session
        finally:
            await session.close()


def haversine_distance_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """
    Computes the great-circle distance between two points on Earth in kilometers.
    Used for distance calculations and radius filtering.
    """
    R = 6371.0  # Earth's radius in km
    dlat = math.radians(lat2 - lat1)
    dlon = math.radians(lon2 - lon1)
    a = (
        math.sin(dlat / 2.0) ** 2
        + math.cos(math.radians(lat1))
        * math.cos(math.radians(lat2))
        * math.sin(dlon / 2.0) ** 2
    )
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return R * c


def migrate_schema_if_needed(sync_conn) -> None:
    """
    Idempotent schema migration for existing SQLite databases so additive columns
    and nullable `donations.donor_org_id` upgrade safely without dropping user data.
    """
    if sync_conn.dialect.name != "sqlite":
        return

    donations_info = sync_conn.execute(text("PRAGMA table_info('donations')")).fetchall()
    if donations_info:
        cols = {row[1]: row for row in donations_info}
        donor_org_col = cols.get("donor_org_id")
        # Rebuild `donations` table if donor_org_id still has NOT NULL (row[3] == 1)
        if donor_org_col is not None and donor_org_col[3] == 1:
            sync_conn.execute(text("PRAGMA foreign_keys=OFF"))
            sync_conn.execute(text("""
                CREATE TABLE donations_new (
                    id VARCHAR(36) NOT NULL PRIMARY KEY,
                    donor_org_id VARCHAR(36) REFERENCES organizations(id),
                    created_by_user_id VARCHAR(36) NOT NULL REFERENCES users(id),
                    donor_type VARCHAR(30) NOT NULL DEFAULT 'DONOR',
                    donor_category VARCHAR(30) NOT NULL DEFAULT 'BUSINESS',
                    food_source_type VARCHAR(40) NOT NULL DEFAULT 'COMMERCIAL_PREPARED',
                    is_unopened_packaged BOOLEAN,
                    package_expiry_date DATETIME,
                    donor_display_label VARCHAR(150),
                    title VARCHAR(200) NOT NULL,
                    food_category VARCHAR(50) NOT NULL,
                    veg_non_veg VARCHAR(20) NOT NULL,
                    total_quantity FLOAT NOT NULL,
                    available_quantity FLOAT NOT NULL,
                    claimed_quantity FLOAT NOT NULL,
                    unit VARCHAR(20) NOT NULL,
                    estimated_portions INTEGER NOT NULL,
                    preparation_timestamp DATETIME NOT NULL,
                    consume_by_timestamp DATETIME NOT NULL,
                    pickup_start_timestamp DATETIME NOT NULL,
                    pickup_end_timestamp DATETIME NOT NULL,
                    storage_condition_declared VARCHAR(50) NOT NULL,
                    allergens_declared JSON,
                    pickup_address TEXT NOT NULL,
                    latitude FLOAT NOT NULL,
                    longitude FLOAT NOT NULL,
                    donor_dropoff_possible BOOLEAN,
                    allowed_pathways VARCHAR(20) NOT NULL DEFAULT 'BOTH',
                    is_simulated BOOLEAN NOT NULL DEFAULT 0,
                    state VARCHAR(30) NOT NULL,
                    rescue_round INTEGER,
                    safety_flag_count INTEGER,
                    human_listing_confirmed BOOLEAN,
                    additional_notes TEXT,
                    created_at DATETIME,
                    updated_at DATETIME,
                    CONSTRAINT chk_quantity_balance CHECK (claimed_quantity + available_quantity = total_quantity),
                    CONSTRAINT chk_available_non_negative CHECK (available_quantity >= 0),
                    CONSTRAINT chk_total_positive CHECK (total_quantity > 0)
                )
            """))
            donor_type_expr = "COALESCE(donor_type, 'DONOR')" if "donor_type" in cols else "'DONOR'"
            donor_cat_expr = "COALESCE(donor_category, 'BUSINESS')" if "donor_category" in cols else "'BUSINESS'"
            food_src_expr = "COALESCE(food_source_type, 'COMMERCIAL_PREPARED')" if "food_source_type" in cols else "'COMMERCIAL_PREPARED'"
            unopened_expr = "is_unopened_packaged" if "is_unopened_packaged" in cols else "NULL"
            pkg_exp_expr = "package_expiry_date" if "package_expiry_date" in cols else "NULL"
            label_expr = "donor_display_label" if "donor_display_label" in cols else "NULL"
            sync_conn.execute(text(f"""
                INSERT INTO donations_new (
                    id, donor_org_id, created_by_user_id, donor_type, donor_category, food_source_type,
                    is_unopened_packaged, package_expiry_date, donor_display_label,
                    title, food_category, veg_non_veg, total_quantity, available_quantity,
                    claimed_quantity, unit, estimated_portions, preparation_timestamp,
                    consume_by_timestamp, pickup_start_timestamp, pickup_end_timestamp,
                    storage_condition_declared, allergens_declared, pickup_address,
                    latitude, longitude, donor_dropoff_possible, state, rescue_round,
                    safety_flag_count, human_listing_confirmed, additional_notes,
                    created_at, updated_at
                )
                SELECT
                    id, donor_org_id, created_by_user_id, {donor_type_expr}, {donor_cat_expr}, {food_src_expr},
                    {unopened_expr}, {pkg_exp_expr}, {label_expr},
                    title, food_category, veg_non_veg, total_quantity, available_quantity,
                    claimed_quantity, unit, estimated_portions, preparation_timestamp,
                    consume_by_timestamp, pickup_start_timestamp, pickup_end_timestamp,
                    storage_condition_declared, allergens_declared, pickup_address,
                    latitude, longitude, donor_dropoff_possible, state, rescue_round,
                    safety_flag_count, human_listing_confirmed, additional_notes,
                    created_at, updated_at
                FROM donations
            """))
            sync_conn.execute(text("DROP TABLE donations"))
            sync_conn.execute(text("ALTER TABLE donations_new RENAME TO donations"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donations_donor_org_id ON donations (donor_org_id)"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donations_consume_by_timestamp ON donations (consume_by_timestamp)"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donations_state ON donations (state)"))
            sync_conn.execute(text("PRAGMA foreign_keys=ON"))
        else:
            additive_donation_cols = {
                "donor_type": "VARCHAR(30) NOT NULL DEFAULT 'DONOR'",
                "donor_category": "VARCHAR(30) NOT NULL DEFAULT 'BUSINESS'",
                "food_source_type": "VARCHAR(40) NOT NULL DEFAULT 'COMMERCIAL_PREPARED'",
                "is_unopened_packaged": "BOOLEAN",
                "package_expiry_date": "DATETIME",
                "donor_display_label": "VARCHAR(150)",
                "allowed_pathways": "VARCHAR(20) NOT NULL DEFAULT 'BOTH'",
                "is_simulated": "BOOLEAN NOT NULL DEFAULT 0",
            }
            for col_name, col_def in additive_donation_cols.items():
                if col_name not in cols:
                    sync_conn.execute(text(f"ALTER TABLE donations ADD COLUMN {col_name} {col_def}"))

    users_info = sync_conn.execute(text("PRAGMA table_info('users')")).fetchall()
    if users_info and "donor_category" not in {row[1] for row in users_info}:
        sync_conn.execute(text("ALTER TABLE users ADD COLUMN donor_category VARCHAR(30)"))

    orgs_info = sync_conn.execute(text("PRAGMA table_info('organizations')")).fetchall()
    if orgs_info and "donor_category" not in {row[1] for row in orgs_info}:
        sync_conn.execute(text("ALTER TABLE organizations ADD COLUMN donor_category VARCHAR(30)"))

    safety_info = sync_conn.execute(text("PRAGMA table_info('safety_flags')")).fetchall()
    if safety_info:
        sf_cols = {row[1] for row in safety_info}
        if "reported_by_user_id" not in sf_cols:
            sync_conn.execute(text("ALTER TABLE safety_flags ADD COLUMN reported_by_user_id VARCHAR(36)"))
        if "description" not in sf_cols:
            sync_conn.execute(text("ALTER TABLE safety_flags ADD COLUMN description TEXT"))

    vol_info = sync_conn.execute(text("PRAGMA table_info('volunteer_profiles')")).fetchall()
    if vol_info:
        vol_cols = {row[1] for row in vol_info}
        additive_vol_cols = {
            "verification_status": "VARCHAR(30) NOT NULL DEFAULT 'PENDING'",
            "id_document_type": "VARCHAR(50)",
            "id_document_url": "VARCHAR(500)",
            "service_radius_km": "FLOAT NOT NULL DEFAULT 12.0",
            "active_task_count": "INTEGER NOT NULL DEFAULT 0",
            "completed_distributions_count": "INTEGER NOT NULL DEFAULT 0",
            "reliability_score": "FLOAT NOT NULL DEFAULT 1.0",
            "reviewed_by_admin_id": "VARCHAR(36)",
            "reviewer_notes": "TEXT",
            "reviewed_at": "DATETIME",
        }
        for col_name, col_def in additive_vol_cols.items():
            if col_name not in vol_cols:
                sync_conn.execute(text(f"ALTER TABLE volunteer_profiles ADD COLUMN {col_name} {col_def}"))

    claims_info = sync_conn.execute(text("PRAGMA table_info('donation_claims')")).fetchall()
    if claims_info:
        c_cols = {row[1]: row for row in claims_info}
        rec_org_col = c_cols.get("recipient_org_id")
        if rec_org_col is not None and rec_org_col[3] == 1:
            sync_conn.execute(text("PRAGMA foreign_keys=OFF"))
            sync_conn.execute(text("""
                CREATE TABLE donation_claims_new (
                    id VARCHAR(36) NOT NULL PRIMARY KEY,
                    donation_id VARCHAR(36) NOT NULL REFERENCES donations(id),
                    recipient_org_id VARCHAR(36) REFERENCES organizations(id),
                    claimed_by_user_id VARCHAR(36) NOT NULL REFERENCES users(id),
                    channel_type VARCHAR(30) NOT NULL DEFAULT 'NGO_DISTRIBUTION',
                    volunteer_user_id VARCHAR(36) REFERENCES users(id),
                    claimed_quantity FLOAT NOT NULL,
                    claimed_portions INTEGER NOT NULL,
                    collected_quantity FLOAT NOT NULL DEFAULT 0.0,
                    delivered_quantity FLOAT NOT NULL DEFAULT 0.0,
                    confirmed_quantity FLOAT NOT NULL DEFAULT 0.0,
                    claim_status VARCHAR(30) NOT NULL DEFAULT 'CLAIMED',
                    transport_mode VARCHAR(30),
                    estimated_pickup_time DATETIME,
                    pickup_verified_at DATETIME,
                    handover_verified_at DATETIME,
                    handover_accepted BOOLEAN,
                    rejection_reason TEXT,
                    created_at DATETIME,
                    updated_at DATETIME,
                    CONSTRAINT chk_claim_qty_positive CHECK (claimed_quantity > 0)
                )
            """))
            ch_expr = "COALESCE(channel_type, 'NGO_DISTRIBUTION')" if "channel_type" in c_cols else "'NGO_DISTRIBUTION'"
            vol_u_expr = "volunteer_user_id" if "volunteer_user_id" in c_cols else "NULL"
            col_expr = "COALESCE(collected_quantity, 0.0)" if "collected_quantity" in c_cols else "0.0"
            del_expr = "COALESCE(delivered_quantity, 0.0)" if "delivered_quantity" in c_cols else "0.0"
            conf_expr = "COALESCE(confirmed_quantity, 0.0)" if "confirmed_quantity" in c_cols else "0.0"
            sync_conn.execute(text(f"""
                INSERT INTO donation_claims_new (
                    id, donation_id, recipient_org_id, claimed_by_user_id, channel_type, volunteer_user_id,
                    claimed_quantity, claimed_portions, collected_quantity, delivered_quantity, confirmed_quantity,
                    claim_status, transport_mode, estimated_pickup_time, pickup_verified_at,
                    handover_verified_at, handover_accepted, rejection_reason, created_at, updated_at
                )
                SELECT
                    id, donation_id, recipient_org_id, claimed_by_user_id, {ch_expr}, {vol_u_expr},
                    claimed_quantity, claimed_portions, {col_expr}, {del_expr}, {conf_expr},
                    claim_status, transport_mode, estimated_pickup_time, pickup_verified_at,
                    handover_verified_at, handover_accepted, rejection_reason, created_at, updated_at
                FROM donation_claims
            """))
            sync_conn.execute(text("DROP TABLE donation_claims"))
            sync_conn.execute(text("ALTER TABLE donation_claims_new RENAME TO donation_claims"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donation_claims_donation_id ON donation_claims (donation_id)"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donation_claims_recipient_org_id ON donation_claims (recipient_org_id)"))
            sync_conn.execute(text("CREATE INDEX IF NOT EXISTS ix_donation_claims_volunteer_user_id ON donation_claims (volunteer_user_id)"))
            sync_conn.execute(text("PRAGMA foreign_keys=ON"))
        else:
            additive_claim_cols = {
                "channel_type": "VARCHAR(30) NOT NULL DEFAULT 'NGO_DISTRIBUTION'",
                "recipient_pathway": "VARCHAR(20) NOT NULL DEFAULT 'ORGANIZATION'",
                "individual_recipient_user_id": "VARCHAR(36)",
                "volunteer_user_id": "VARCHAR(36)",
                "collected_quantity": "FLOAT NOT NULL DEFAULT 0.0",
                "delivered_quantity": "FLOAT NOT NULL DEFAULT 0.0",
                "confirmed_quantity": "FLOAT NOT NULL DEFAULT 0.0",
                "verifier_role": "VARCHAR(40)",
                "verified_by_name": "VARCHAR(120)",
                "is_simulated": "BOOLEAN NOT NULL DEFAULT 0",
            }
            for col_name, col_def in additive_claim_cols.items():
                if col_name not in c_cols:
                    sync_conn.execute(text(f"ALTER TABLE donation_claims ADD COLUMN {col_name} {col_def}"))

    tasks_info = sync_conn.execute(text("PRAGMA table_info('distribution_tasks')")).fetchall()
    if tasks_info:
        t_cols = {row[1] for row in tasks_info}
        additive_task_cols = {
            "failure_reason": "TEXT",
            "escalation_status": "VARCHAR(30)",
            "reassigned_count": "INTEGER NOT NULL DEFAULT 0",
        }
        for col_name, col_def in additive_task_cols.items():
            if col_name not in t_cols:
                sync_conn.execute(text(f"ALTER TABLE distribution_tasks ADD COLUMN {col_name} {col_def}"))
