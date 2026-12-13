-- Reality Mirror: Live app analytics
-- Run this script once in Supabase Dashboard > SQL Editor > New query.

create table if not exists public.app_analytics_sessions (
    session_id uuid primary key,
    device_id text not null,
    created_at timestamptz not null default now(),
    last_seen timestamptz not null default now()
);

create index if not exists app_analytics_sessions_last_seen_idx
    on public.app_analytics_sessions (last_seen);

create index if not exists app_analytics_sessions_created_at_idx
    on public.app_analytics_sessions (created_at);

alter table public.app_analytics_sessions enable row level security;

-- Clients must use the RPC functions; they cannot read or write this table directly.
revoke all on table public.app_analytics_sessions from anon, authenticated;

create or replace function public.record_app_analytics_session(
    p_session_id uuid,
    p_device_id text
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if p_session_id is null
       or p_device_id is null
       or length(trim(p_device_id)) < 8
       or length(p_device_id) > 100 then
        raise exception 'Invalid analytics session';
    end if;

    insert into public.app_analytics_sessions (
        session_id, device_id, created_at, last_seen
    )
    values (
        p_session_id, p_device_id, now(), now()
    )
    on conflict (session_id)
    do update set
        last_seen = now(),
        device_id = excluded.device_id;
end;
$$;

grant execute on function public.record_app_analytics_session(uuid, text)
    to anon, authenticated;

create or replace function public.get_app_analytics()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    dhaka_midnight timestamptz;
    result jsonb;
begin
    if not public.is_reality_mirror_admin() then
        raise exception 'Admin access required';
    end if;

    dhaka_midnight :=
        (date_trunc('day', now() at time zone 'Asia/Dhaka')
         at time zone 'Asia/Dhaka');

    select jsonb_build_object(
        'active_users',
        (
            select count(distinct device_id)
            from public.app_analytics_sessions
            where last_seen >= now() - interval '5 minutes'
        ),
        'today_visits',
        (
            select count(*)
            from public.app_analytics_sessions
            where created_at >= dhaka_midnight
              and created_at < dhaka_midnight + interval '1 day'
        )
    )
    into result;

    return result;
end;
$$;

grant execute on function public.get_app_analytics()
    to authenticated;
