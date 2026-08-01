-- WanderMate PostgreSQL schema for the Agent safety model.
-- H2 localhost creates the same tables from JPA because ddl-auto=update.

create table if not exists conversation (
    id uuid primary key,
    user_id uuid not null,
    trip_id uuid not null,
    summary varchar(2000) not null,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);
create index if not exists idx_conversation_user_trip on conversation(user_id, trip_id);
create index if not exists idx_conversation_trip_updated on conversation(trip_id, updated_at);

create table if not exists agent_run (
    id uuid primary key,
    conversation_id uuid not null,
    trip_id uuid not null,
    base_trip_version bigint not null,
    task_type varchar(40) not null,
    status varchar(40) not null,
    current_stage varchar(40) not null,
    started_at timestamp with time zone not null,
    completed_at timestamp with time zone,
    error_code varchar(100),
    trace_id varchar(128) not null
);
create index if not exists idx_agent_run_conversation_started on agent_run(conversation_id, started_at);
create index if not exists idx_agent_run_trip_status on agent_run(trip_id, status);

create table if not exists change_proposal (
    id uuid primary key,
    agent_run_id uuid not null,
    trip_id uuid not null,
    base_trip_version bigint not null,
    status varchar(40) not null,
    summary varchar(2000) not null,
    budget_delta_minor bigint not null,
    route_delta_json varchar(16000) not null,
    constraint_report_json varchar(16000) not null,
    proposal_hash varchar(64) not null,
    created_at timestamp with time zone not null,
    decided_at timestamp with time zone,
    applied_at timestamp with time zone,
    version bigint not null default 0,
    constraint uk_change_proposal_agent_run unique (agent_run_id)
);
create index if not exists idx_change_proposal_trip_status on change_proposal(trip_id, status);
create index if not exists idx_change_proposal_created on change_proposal(created_at);

create table if not exists proposal_operation (
    id uuid primary key,
    proposal_id uuid not null,
    sort_order integer not null,
    operation_type varchar(40) not null,
    target_entity_type varchar(40) not null,
    target_entity_id uuid,
    before_json varchar(16000),
    after_json varchar(16000),
    constraint uk_proposal_operation_order unique (proposal_id, sort_order)
);
create index if not exists idx_proposal_operation_proposal on proposal_operation(proposal_id);

create table if not exists idempotency_record (
    idempotency_key varchar(128) primary key,
    user_id uuid not null,
    trip_id uuid not null,
    request_hash varchar(64) not null,
    status varchar(20) not null,
    response_snapshot varchar(16000),
    created_at timestamp with time zone not null,
    expires_at timestamp with time zone not null,
    version bigint not null default 0
);
create index if not exists idx_idempotency_trip_created on idempotency_record(trip_id, created_at);
create index if not exists idx_idempotency_expires on idempotency_record(expires_at);

create table if not exists audit_event (
    id uuid primary key,
    trip_id uuid not null,
    trip_version_before bigint not null,
    trip_version_after bigint not null,
    actor_type varchar(20) not null,
    actor_id varchar(128) not null,
    proposal_id uuid,
    event_type varchar(40) not null,
    summary varchar(2000) not null,
    created_at timestamp with time zone not null
);
create index if not exists idx_audit_event_trip_created on audit_event(trip_id, created_at);
create index if not exists idx_audit_event_proposal on audit_event(proposal_id);
